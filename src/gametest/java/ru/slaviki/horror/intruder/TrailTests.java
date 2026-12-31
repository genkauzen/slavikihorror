package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.trail.Haunt;
import ru.slaviki.horror.story.trail.TrailPiece;
import ru.slaviki.horror.story.trail.Trails;
import ru.slaviki.horror.story.trail.WaymarkBlock;

/** Тропа: как она ложится, что делает рука и кто по ней ходит */
public class TrailTests implements FabricGameTest {
	/** Шаг от столбика до столбика ровный, оба конца у своих вышек, озеро обходится */
	@GameTest(template = EMPTY_STRUCTURE)
	public void trailReachesTheOtherTower(GameTestHelper test) {
		for (int seed = 0; seed < 60; seed++) {
			int s = seed;
			java.util.function.IntBinaryOperator hills = (x, z) -> (int) (75 + 5 * Math.sin((x + s * 40) * .05) + 4 * Math.cos((z - s * 13) * .07));
			BlockPos a = new BlockPos(0, hills.applyAsInt(0, 0), 0), b = new BlockPos(100, hills.applyAsInt(100, 90), 90);
			for (BlockPos to : new BlockPos[]{b, null}) {
				List<TrailPiece> trail = TrailPiece.lead(hills, 62, a, to, RandomSource.create(seed));
				long posts = trail.stream().filter(TrailPiece::post).count();
				test.assertTrue(posts >= 6 && posts <= 14, "столбиков " + posts);
				test.assertTrue(trail.stream().filter(TrailPiece::board).count() == 2, "щитов не два");
				BlockPos last = null;
				for (TrailPiece piece : trail) {
					if (piece.post() && last != null) {
						double gap = Math.hypot(piece.end().getX() - last.getX(), piece.end().getZ() - last.getZ());
						test.assertTrue(gap > 10 && gap < Trails.GAP - 4, "между столбиками " + gap);
					}
					last = piece.post() ? piece.end() : last;
				}
				if (to != null) {
					double left = Math.hypot(last.getX() - to.getX(), last.getZ() - to.getZ());
					test.assertTrue(left > 8 && left < 26, "до второй вышки осталось " + left);
				}
			}
		}
		test.succeed();
	}

	/** Метки на щите процарапаны редко, одинаково для всех щитов и не в первые дни */
	@GameTest(template = EMPTY_STRUCTURE)
	public void scratchesAreRare(GameTestHelper test) {
		int all = 0, bad = 0;
		for (int day = 0; day < 40; day++) {
			for (int i = 0; i < 100; i++) {
				boolean today = Haunt.today(99, day, i * 311, i * -97);
				test.assertTrue(today == Haunt.today(99, day, i * 311, i * -97), "карты спорят");
				test.assertTrue(day > 2 || !today, "процарапано в первые дни");
				all++;
				bad += today ? 1 : 0;
			}
		}
		float share = bad / (float) all;
		test.assertTrue(share > .08f && share < .16f, "процарапано " + share);
		test.succeed();
	}

	/** Гасит от дальнего к ближнему, никого не трогает; рука возвращает столбику свет */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1400, batch = "slaviki_trail1")
	public void postsGoOutOneByOne(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		List<BlockPos> posts = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			BlockPos post = BlockPos.containing(yard.at(10, 8 + i * 13));
			yard.level.setBlock(post, StoryInit.WAYMARK.defaultBlockState(), 3);
			posts.add(post);
		}
		// ельник за последним столбиком: выйти на глазах он не может
		BlockPos.betweenClosed(BlockPos.containing(yard.at(6, 37)), BlockPos.containing(yard.at(14, 37)).above(3)).forEach(pos -> yard.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2));
		yard.place(yard.target, 11, 5, 0);
		yard.place(yard.friend, 34, 3, 90);
		float health = yard.target.getHealth();
		List<BlockPos> order = new ArrayList<>();
		yard.later(20, () -> {
			TrailAct act = TrailAct.plan(Stage.of(yard.level, yard.target, null, true));
			yard.check(act != null, "тропа не нашлась: " + Trails.near(yard.level, yard.target.position(), 60).size());
			String problem = Director.of(yard.level.getServer()).enter(act, yard.at(10, 40), true);
			yard.check(problem == null, "не вышел: " + problem);
			yard.each(() -> {
				for (BlockPos post : posts) {
					if (yard.level.getBlockState(post).getValue(WaymarkBlock.DARK) && !order.contains(post)) {
						order.add(post);
					}
				}
				if (order.size() == 3) {
					yard.check(order.equals(posts.reversed()), "гаснут не по порядку");
					yard.check(yard.target.getHealth() == health, "ударил");
					BlockPos near = posts.getFirst();
					yard.level.getBlockState(near).useWithoutItem(yard.level, yard.target, new BlockHitResult(near.getCenter(), net.minecraft.core.Direction.UP, near, false));
					yard.check(!yard.level.getBlockState(near).getValue(WaymarkBlock.DARK), "рука не протёрла");
					posts.forEach(post -> yard.level.setBlock(post, Blocks.AIR.defaultBlockState(), 3));
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(1360, () -> yard.check(false, "погасло " + order.size() + ", тело " + (yard.body() == null ? "нет" : yard.body().position().subtract(yard.at(0, 0)))));
	}

	/** Фотоловушка: не больше кадра за ночь, честный кадр с игроком, карта памяти переживает сохранение */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_trap")
	public void trapTakesOneShotANight(GameTestHelper test) {
		var level = test.getLevel();
		long was = level.getDayTime();
		BlockPos pos = test.absolutePos(new BlockPos(2, 1, 2));
		level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
		level.setBlock(pos, StoryInit.TRAP.defaultBlockState().setValue(ru.slaviki.horror.story.PropBlock.FACING, net.minecraft.core.Direction.SOUTH), 3);
		level.setDayTime(24000 * 8 + 6000);
		var card = (ru.slaviki.horror.story.trail.TrapBlock.Card) level.getBlockEntity(pos);
		var player = test.makeMockServerPlayerInLevel();
		try {
			player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
			player.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + 5.5);
			var first = IntruderTestAccess.photos(card, level);
			test.assertTrue(first.size() == 1 && IntruderTestAccess.photos(card, level).equals(first), "снимков " + first);
			// ночь целиком: кто стоит перед объективом, тот и в кадре
			for (long t = 24000 * 8 + 12000; t < 24000 * 9 - 600; t += 40) {
				level.setDayTime(t);
				IntruderTestAccess.watch(card, level);
			}
			var second = IntruderTestAccess.photos(card, level);
			test.assertTrue(second.size() == 2 && second.getFirst().what() == ru.slaviki.horror.story.trail.TrapBlock.Shot.PERSON, "в кадре " + second);
			test.assertTrue(second.getFirst().time() >= 15000 && second.getFirst().time() < 23000 && second.getFirst().night() == 8, "время " + second.getFirst());
			var copy = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, level.getBlockState(pos), card.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
			test.assertTrue(IntruderTestAccess.photos((ru.slaviki.horror.story.trail.TrapBlock.Card) copy, level).equals(second), "кадры не сохранились");
			// участок спал неделю: досчитано немного, без повторов, свежие первыми
			level.setDayTime(24000 * 16 + 6000);
			var many = IntruderTestAccess.photos(card, level);
			test.assertTrue(many.size() == 4 && many.get(0).night() == 15 && many.get(1).night() == 14 && many.get(2).night() == 13, "после отлучки " + many);
			// он в кадре не врёт: поза та, что задумано на ближайшую ночь
			for (var frame : many) {
				if (frame.what().ordinal() > ru.slaviki.horror.story.trail.TrapBlock.Shot.SLEIGH.ordinal()) {
					test.assertTrue(frame.what().name().equals(Forecast.next(level)), "снимок врёт");
				}
			}
		} finally {
			level.getServer().getPlayerList().remove(player);
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
			level.setDayTime(was);
		}
		test.succeed();
	}
}
