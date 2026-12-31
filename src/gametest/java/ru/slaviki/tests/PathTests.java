package ru.slaviki.tests;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Act;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderInit;
import ru.slaviki.horror.intruder.path.Exposure;
import ru.slaviki.horror.intruder.path.Guide;
import ru.slaviki.horror.intruder.path.Route;
import ru.slaviki.horror.intruder.path.Search;
import ru.slaviki.horror.intruder.path.Terrain;

/** Проводник: дорога тенью, стены, лестницы, калитки, провалы и всё, на чём обычная навигация застревает */
public class PathTests implements FabricGameTest {
	/** Идёт к месту и больше ничего не делает */
	private static final class Walk extends Act {
		private final Vec3 to;
		private final Search.Style style;
		Guide.State state = Guide.State.THINKS;
		boolean leapt, climbed;

		Walk(ServerLevel level, ServerPlayer target, Vec3 to, Search.Style style) {
			super("walk", level, target);
			this.to = to;
			this.style = style;
		}

		@Override
		public Vec3 stage() {
			return to;
		}

		@Override
		protected boolean posing() {
			return true;
		}

		@Override
		protected void run() {
			if (state != Guide.State.THERE) {
				state = me.guide().toward(to, Intruder.WALK, .9, style);
			}
			climbed |= me.climbs();
			leapt |= me.leaps();
		}
	}

	private record Scene(GameTestHelper test, ServerPlayer target, Intruder body, Walk walk) {
		void end() {
			body.discard();
			test.getLevel().getServer().getPlayerList().remove(target);
		}
	}

	@SuppressWarnings("removal")
	private static Scene send(GameTestHelper test, BlockPos from, BlockPos to, Search.Style style) {
		ServerPlayer target = test.makeMockServerPlayerInLevel();
		target.setGameMode(GameType.SPECTATOR);       // на манекен не отвлекается
		Vec3 far = test.absoluteVec(new Vec3(4, 7, 4));
		target.moveTo(far.x, far.y, far.z);
		target.setGameMode(GameType.CREATIVE);
		target.getAbilities().flying = true;
		Intruder body = IntruderInit.TYPE.create(test.getLevel());
		Vec3 at = test.absoluteVec(Vec3.atBottomCenterOf(from));
		body.moveTo(at.x, at.y, at.z, 0, 0);
		Walk walk = new Walk(test.getLevel(), target, test.absoluteVec(Vec3.atBottomCenterOf(to)), style);
		walk.begin(body);
		test.getLevel().addFreshEntity(body);
		return new Scene(test, target, body, walk);
	}

	/** Дошёл за отведённое время, и условие при этом выполнено */
	private static void arrives(Scene scene, int ticks, java.util.function.BooleanSupplier also, String what) {
		GameTestHelper test = scene.test;
		boolean[] done = {false};
		test.onEachTick(() -> {
			if (!done[0] && scene.walk.state == Guide.State.THERE) {
				done[0] = true;
				boolean good = also.getAsBoolean();
				scene.end();
				test.assertTrue(good, what);
				test.succeed();
			}
		});
		test.runAfterDelay(ticks, () -> {
			if (!done[0]) {
				Vec3 at = scene.body.position();
				String state = scene.walk.state + ", дорога " + (scene.body.guide().route() == null ? "нет" : scene.body.guide().route().steps().size() + " " + scene.body.guide().route().steps().stream().map(s -> s.move().name().substring(0, 2)).toList());
				scene.end();
				test.fail("не дошёл: " + at + " до " + scene.walk.to + ", " + state);
			}
		});
	}

	private static void fill(GameTestHelper test, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
		for (BlockPos at : BlockPos.betweenClosed(x1, y1, z1, x2, y2, z2)) {
			test.setBlock(at.immutable(), block);
		}
	}

	/** Площадка в небе далеко от всех: там хватает места для настоящих обходов */
	private static BlockPos yard(ServerLevel level, int number, int size) {
		BlockPos at = new BlockPos(4000 + number * 200, 180, 4000);
		for (BlockPos pos : BlockPos.betweenClosed(at, at.offset(size, 12, size))) {
			level.setBlock(pos, pos.getY() == at.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
		}
		return at.above();
	}

	private static Route find(ServerLevel level, List<Exposure.Eye> eyes, Search.Style style, BlockPos from, BlockPos to) {
		Search search = new Search(level, new Terrain(level), new Exposure(level, eyes), style, from, to, .9);
		search.run(Long.MAX_VALUE);
		return search.route();
	}

	/** Между ним и целью поле, на которое смотрят из окна. Сбоку стена: идёт за ней, хотя так втрое дальше */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_path")
	public void shadowGoesRound(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos o = yard(level, 0, 48);
		// стена буквой П: за ней не видно от края до края
		for (int x = 4; x <= 44; x++) {
			for (int y = 0; y < 5; y++) {
				level.setBlock(o.offset(x, y, 34), Blocks.STONE.defaultBlockState(), 2);
			}
		}
		for (int z = 24; z <= 34; z++) {
			for (int y = 0; y < 5; y++) {
				level.setBlock(o.offset(7, y, z), Blocks.STONE.defaultBlockState(), 2);
				level.setBlock(o.offset(41, y, z), Blocks.STONE.defaultBlockState(), 2);
			}
		}
		Vec3 window = Vec3.atBottomCenterOf(o.offset(24, 0, 2)).add(0, 1.6, 0);
		List<Exposure.Eye> eyes = List.of(new Exposure.Eye(window, new Vec3(0, 0, 1)));
		BlockPos from = o.offset(3, 0, 28), to = o.offset(45, 0, 28);
		Route bold = find(level, eyes, Search.Style.RUSH, from, to), shy = find(level, eyes, Search.Style.SHADOW, from, to);
		test.assertTrue(bold.arrives() && shy.arrives(), "не нашёл дорогу");
		int straight = bold.open() + bold.watched(), hidden = shy.open() + shy.watched();
		test.assertTrue(hidden * 2 < straight, "тайная дорога видна не меньше прямой: " + hidden + " и " + straight);
		test.assertTrue(shy.steps().stream().anyMatch(s -> s.pos().getZ() > o.getZ() + 34), "не зашёл за стену");
		test.succeed();
	}

	/** Никто не смотрит - незачем петлять */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_path")
	public void straightWhenAlone(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos o = yard(level, 1, 40);
		Route route = find(level, List.of(), Search.Style.SHADOW, o.offset(2, 0, 2), o.offset(38, 0, 20));
		test.assertTrue(route.arrives() && route.steps().size() <= 39, "петляет: " + route.steps().size());
		test.succeed();
	}

	/** Цена: дорога на 90 блоков через лес столбов под взглядом. Предел - 1 мс на тик, значит целиком не дольше двух секунд игры */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_path", timeoutTicks = 200)
	public void searchIsCheap(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos o = yard(level, 2, 100);
		var random = net.minecraft.util.RandomSource.create(5);
		for (int i = 0; i < 900; i++) {
			BlockPos at = o.offset(random.nextInt(100), 0, random.nextInt(100));
			for (int y = 0; y < 5; y++) {
				level.setBlock(at.above(y), Blocks.OAK_LOG.defaultBlockState(), 2);
			}
		}
		List<Exposure.Eye> eyes = new java.util.ArrayList<>();
		for (int i = 0; i < 5; i++) {
			eyes.add(new Exposure.Eye(Vec3.atBottomCenterOf(o.offset(30 + i * 10, 0, 50)).add(0, 1.6, 0), new Vec3(0, 0, i % 2 == 0 ? 1 : -1)));
		}
		BlockPos from = o.offset(5, 0, 5), to = o.offset(95, 0, 95);
		for (BlockPos end : List.of(from, to)) {
			for (int y = 0; y < 5; y++) {
				level.setBlock(end.above(y), Blocks.AIR.defaultBlockState(), 2);
			}
		}
		for (int i = 0; i < 6; i++) {
			find(level, eyes, Search.Style.SHADOW, from, to);      // прогрев
		}
		Search search = new Search(level, new Terrain(level), new Exposure(level, eyes), Search.Style.SHADOW, from, to, .9);
		int ticks = 0;
		long worst = 0;
		while (!search.done()) {
			long since = System.nanoTime();
			search.run(since + 900_000);
			worst = Math.max(worst, System.nanoTime() - since);
			ticks++;
		}
		System.out.println("[Path] 90 блоков, 5 человек: тиков " + ticks + ", клеток " + search.opened() + ", худший кусок " + worst / 1000 + " мкс, дошёл " + search.route().arrives());
		test.assertTrue(search.route().arrives(), "не нашёл дорогу");
		test.assertTrue(ticks <= 40, "думает слишком долго, тиков " + ticks);
		test.succeed();
	}

	/** Обе дороги по земле заложены: идёт через крышу */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420, skyAccess = true)
	public void goesOverTheWall(GameTestHelper test) {
		fill(test, 0, 1, 0, 7, 1, 7, Blocks.STONE);
		fill(test, 3, 2, 0, 4, 4, 7, Blocks.STONE_BRICKS);
		Scene scene = send(test, new BlockPos(1, 2, 3), new BlockPos(6, 2, 3), Search.Style.RUSH);
		arrives(scene, 400, () -> scene.walk.climbed, "прошёл, не залезая");
	}

	/** Дорогу перекрыли, когда он уже шёл: находит другую */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420)
	public void findsAnotherWay(GameTestHelper test) {
		fill(test, 0, 1, 0, 7, 1, 7, Blocks.STONE);
		fill(test, 0, 2, 4, 7, 7, 4, Blocks.STONE);
		fill(test, 1, 2, 4, 1, 3, 4, Blocks.AIR);
		fill(test, 6, 2, 4, 6, 3, 4, Blocks.AIR);
		Scene scene = send(test, new BlockPos(2, 2, 1), new BlockPos(2, 2, 6), Search.Style.RUSH);
		test.runAfterDelay(12, () -> fill(test, 1, 2, 4, 1, 3, 4, Blocks.STONE));
		arrives(scene, 400, () -> true, "");
	}

	/** Калитку открывает, а не обходит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 260)
	public void opensGate(GameTestHelper test) {
		fill(test, 0, 1, 0, 7, 1, 7, Blocks.STONE);
		fill(test, 0, 2, 4, 7, 2, 4, Blocks.OAK_FENCE);
		fill(test, 0, 3, 4, 7, 7, 4, Blocks.BARRIER);
		fill(test, 3, 3, 4, 3, 3, 4, Blocks.AIR);
		test.setBlock(new BlockPos(3, 2, 4), Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.SOUTH));
		Scene scene = send(test, new BlockPos(3, 2, 1), new BlockPos(3, 2, 6), Search.Style.RUSH);
		arrives(scene, 240, () -> test.getBlockState(new BlockPos(3, 2, 4)).getValue(FenceGateBlock.OPEN), "прошёл сквозь закрытую калитку");
	}

	/** По лестнице вверх, головой открывает люк и сходит на площадку */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420)
	public void climbsThroughHatch(GameTestHelper test) {
		fill(test, 0, 1, 0, 7, 1, 7, Blocks.STONE);
		fill(test, 0, 5, 0, 7, 5, 7, Blocks.OAK_PLANKS);
		fill(test, 3, 2, 7, 3, 4, 7, Blocks.OAK_PLANKS);
		for (int y = 2; y < 5; y++) {
			test.setBlock(new BlockPos(3, y, 6), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
		}
		test.setBlock(new BlockPos(3, 5, 6), Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, Direction.NORTH).setValue(TrapDoorBlock.HALF, Half.TOP));
		Scene scene = send(test, new BlockPos(3, 2, 2), new BlockPos(3, 6, 2), Search.Style.RUSH);
		arrives(scene, 400, () -> test.getBlockState(new BlockPos(3, 5, 6)).getValue(TrapDoorBlock.OPEN), "люк остался закрыт");
	}

	/** Провал в три блока перепрыгивает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 260)
	public void leapsOverGap(GameTestHelper test) {
		fill(test, 0, 1, 0, 7, 1, 2, Blocks.STONE);
		fill(test, 0, 1, 5, 7, 1, 7, Blocks.STONE);
		Scene scene = send(test, new BlockPos(3, 2, 1), new BlockPos(3, 2, 6), Search.Style.RUSH);
		double bottom = test.absoluteVec(new Vec3(0, 1.4, 0)).y;
		boolean[] fell = {false};
		test.onEachTick(() -> fell[0] |= !scene.body.isRemoved() && scene.body.getY() < bottom);
		arrives(scene, 240, () -> !fell[0], "свалился в провал");
	}

	/** Коридор перегорожен лодкой: отпихивает её или перелезает, а не топчется */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420)
	public void boatIsNoWall(GameTestHelper test) {
		fill(test, 0, 1, 0, 7, 1, 7, Blocks.STONE);
		fill(test, 2, 2, 0, 2, 5, 7, Blocks.STONE);
		fill(test, 4, 2, 0, 4, 5, 7, Blocks.STONE);
		Scene scene = send(test, new BlockPos(3, 2, 1), new BlockPos(3, 2, 6), Search.Style.RUSH);
		var boat = EntityType.BOAT.create(test.getLevel());
		Vec3 at = test.absoluteVec(new Vec3(3.5, 2, 3.5));
		boat.moveTo(at.x, at.y, at.z, 90, 0);
		test.getLevel().addFreshEntity(boat);
		arrives(scene, 400, () -> !scene.body.isPassenger(), "сел в лодку");
	}

	/** Яма глубиной три: вылезает и идёт дальше */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420, skyAccess = true)
	public void leavesThePit(GameTestHelper test) {
		fill(test, 0, 1, 0, 7, 1, 7, Blocks.STONE);
		fill(test, 0, 2, 0, 7, 4, 7, Blocks.DIRT);
		fill(test, 3, 2, 3, 4, 4, 4, Blocks.AIR);
		Scene scene = send(test, new BlockPos(3, 2, 3), new BlockPos(6, 5, 6), Search.Style.SHADOW);
		arrives(scene, 400, () -> scene.walk.climbed || scene.walk.leapt, "как-то вышел, но не вылез");
	}
}
