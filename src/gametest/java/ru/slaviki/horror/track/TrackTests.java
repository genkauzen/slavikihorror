package ru.slaviki.horror.track;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Intruder;

/** Следы: длина шага, где ложатся, сколько живут, что помнит мир */
public class TrackTests implements FabricGameTest {
	private static final int LONG = 40;

	/** Упавшая проверка не должна оставить игрока в мире: он испортит сцены следующих тестов */
	private static void with(GameTestHelper test, java.util.function.Consumer<ServerPlayer> body) {
		@SuppressWarnings("removal") ServerPlayer player = test.makeMockServerPlayerInLevel();
		try {
			body.accept(player);
		} finally {
			test.getLevel().getServer().getPlayerList().remove(player);
		}
		test.succeed();
	}

	private static BlockPos field(ServerLevel level, int number, Block snow) {
		BlockPos o = new BlockPos(9000 + number * 100, 180, 9000);
		for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(8, 0, LONG))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			level.setBlock(pos.above(), snow.defaultBlockState(), 2);
		}
		return o.offset(4, 1, 1);
	}

	private static void keep(ServerLevel level, BlockPos at, boolean on) {
		if (!on) {
			return;       // соседу по пачке чанк ещё нужен, а после пачки движок отпустит всё сам
		}
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 3; z++) {
				level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
			}
		}
	}

	/** Проводит кого угодно по прямой и возвращает расстояния между его следами */
	private static List<Double> walk(ServerLevel level, Tracks tracks, net.minecraft.world.entity.LivingEntity who, BlockPos from, double pace) {
		tracks.clear();
		for (double z = 0; z < LONG - 4; z += pace) {
			who.setPos(from.getX() + .5, from.getY(), from.getZ() + z);
			who.setOnGround(true);
			tracks.tick(level);
		}
		var all = tracks.all(who instanceof Intruder);
		return java.util.stream.IntStream.range(1, all.size()).mapToObj(i -> Math.abs(all.get(i).at().z - all.get(i - 1).at().z)).toList();
	}

	private static void near(GameTestHelper test, List<Double> steps, double want, String who) {
		double mean = steps.stream().mapToDouble(d -> d).average().orElse(0);
		test.assertTrue(steps.size() > 5 && Math.abs(mean - want) < .06, who + ": шаг " + mean + " вместо " + want + ", следов " + steps.size());
	}

	/** Человек, двойник и он сам шагают по-разному, и бег этого не меняет */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_track1")
	public void strideTellsWho(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos from = field(level, 0, Blocks.SNOW);
		Tracks tracks = new Tracks();
		with(test, player -> {
			near(test, walk(level, tracks, player, from, .21), Tracks.HUMAN, "человек");
			near(test, walk(level, tracks, player, from, .28), Tracks.HUMAN, "бегущий");
			Intruder body = ru.slaviki.horror.intruder.IntruderInit.TYPE.create(level);
			near(test, strides(level, tracks, body, from), Tracks.HIS, "он");
			body.disguise(player);
			near(test, strides(level, tracks, body, from), Tracks.MASKED, "двойник");
			test.assertTrue(tracks.all(true).getFirst().shape() == Tracks.Shape.BOOT, "двойник оставил босую ступню");
		});
	}

	/** Своя цепочка посреди пути становится чужой: шаг длиннее и нога босая. На глазах и по свежему не меняется */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_track_turns")
	public void chainTurnsHis(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos from = field(level, 7, Blocks.SNOW);
		keep(level, from, true);
		Tracks tracks = new Tracks();
		@SuppressWarnings("removal") ServerPlayer player = test.makeMockServerPlayerInLevel();
		test.runAfterDelay(30, () -> {
			walk(level, tracks, player, from, .21);
			int before = tracks.all(false).size();
			int fresh = tracks.turns(level, player, at -> true);
			test.runAfterDelay(260, () -> {
				int watched = tracks.turns(level, player, at -> false), laid = tracks.turns(level, player, at -> true);
				var mine = tracks.all(false);
				var his = tracks.all(true);
				level.getServer().getPlayerList().remove(player);
				test.assertTrue(fresh == 0 && watched == 0, "подменил свежее " + fresh + " или на глазах " + watched);
				test.assertTrue(laid >= 4 && his.size() == laid && mine.size() >= 6 && mine.size() < before, "было " + before + ", осталось " + mine.size() + ", его " + laid);
				test.assertTrue(his.getFirst().shape() == Tracks.Shape.BARE && his.getFirst().at().z > mine.getLast().at().z && his.getLast().at().z > his.getFirst().at().z, "цепочка не продолжается");
				test.succeed();
			});
		});
	}

	/** Тело без режиссёра: шагает тот же счётчик, что и у живой сцены */
	private static List<Double> strides(ServerLevel level, Tracks tracks, Intruder body, BlockPos from) {
		tracks.clear();
		for (double z = 0; z < LONG - 4; z += .2) {
			body.setPos(from.getX() + .5, from.getY(), from.getZ() + z);
			body.setOnGround(true);
			tracks.step(level, body);
		}
		var all = tracks.all(true);
		return java.util.stream.IntStream.range(1, all.size()).mapToObj(i -> Math.abs(all.get(i).at().z - all.get(i - 1).at().z)).toList();
	}

	/** По камню и под крышей следов нет, на слое снега есть */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_track2")
	public void onlyOnOpenSnow(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos bare = field(level, 1, Blocks.AIR), white = field(level, 2, Blocks.SNOW);
		level.setBlock(white.above(4), Blocks.AIR.defaultBlockState(), 2);      // мир тестов живёт между прогонами
		keep(level, bare, true);
		keep(level, white, true);
		// небо над полем известно, только когда посчитан свет
		test.runAfterDelay(30, () -> {
			test.assertTrue(Double.isNaN(Tracks.top(level, Vec3.atBottomCenterOf(bare))), "след на камне");
			double top = Tracks.top(level, Vec3.atBottomCenterOf(white));
			test.assertTrue(Math.abs(top - white.getY() - .125) < .001, "след не на снегу: " + top + ", блок " + level.getBlockState(white) + ", небо " + level.getBrightness(net.minecraft.world.level.LightLayer.SKY, white.above()) + ", сверху " + level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, white));
			test.assertTrue(Tracks.readable(level, white.offset(0, 0, 12)) == (ru.slaviki.horror.night.Storm.force(level, 1) < .5f), "снежное поле не читается");
			test.assertTrue(!Tracks.readable(level, bare.offset(0, 0, 12)), "следы на голом камне");
			level.setBlock(white.above(4), Blocks.STONE.defaultBlockState(), 2);
		});
		test.runAfterDelay(60, () -> {
			keep(level, bare, false);
			keep(level, white, false);
			test.assertTrue(Double.isNaN(Tracks.top(level, Vec3.atBottomCenterOf(white))), "след под крышей");
			test.succeed();
		});
	}

	/** Заметает погода, а мир помнит последние */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_track3")
	public void fadesAndSurvivesRestart(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos from = field(level, 3, Blocks.SNOW);
		Tracks tracks = new Tracks();
		with(test, player -> {
			walk(level, tracks, player, from, .21);
			int count = tracks.all(false).size();
			Vec3 last = tracks.all(false).getLast().at();
			test.assertTrue(last.equals(tracks.trail(last.add(1, 0, -4), 6, player.getUUID(), -1)), "по следу не выйти к последнему");
			test.assertTrue(tracks.trail(last, 6, java.util.UUID.randomUUID(), -1) == null, "след чужого человека");
			Tracks again = Tracks.load(tracks.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
			test.assertTrue(again.all(false).size() == count && again.all(false).getLast().equals(tracks.all(false).getLast()), "после перезапуска следы другие: " + count + " и " + again.all(false).size() + ", " + tracks.all(false).getLast() + " и " + again.all(false).getLast());
			player.setPos(player.getX(), player.getY() + 30, player.getZ());
			player.setOnGround(false);
			int life = (int) Math.round(1 / Tracks.rate(level));
			for (int i = 0; i < life / 2; i++) {
				again.tick(level);
			}
			test.assertTrue(again.trail(last.add(0, 0, -2), 3, player.getUUID(), -1) != null, "замело слишком рано");
			for (int i = 0; i < life / 2 + 25; i++) {
				again.tick(level);
			}
			test.assertTrue(again.trail(last.add(0, 0, -2), 3, player.getUUID(), -1) == null, "след не замело");
		});
	}

	/** Пятится: носки смотрят назад, и он уходит к началу цепочки, а не к человеку */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_track4")
	public void walkingBackwardsFools(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos from = field(level, 4, Blocks.SNOW);
		Tracks tracks = new Tracks();
		with(test, player -> {
			player.setYRot(180);      // шёл на юг, смотрел на север
			walk(level, tracks, player, from, .21);
			var all = tracks.all(false);
			Vec3 first = all.getFirst().at(), last = all.getLast().at(), middle = all.get(all.size() / 2).at();
			Vec3 leads = tracks.trail(middle, 30, player.getUUID(), -1);
			test.assertTrue(leads != null && leads.distanceTo(first) < leads.distanceTo(last), "по следам пятившегося пришёл прямо к нему");
		});
	}
}
