package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.yule.GiftBlock;
import ru.slaviki.horror.story.yule.SnowmanBlock;
import ru.slaviki.horror.story.yule.TreeBlock;
import ru.slaviki.horror.story.yule.Yule;

/** Облики: занесённая снегом фигура и гость у ёлки */
public class GuiseTests implements FabricGameTest {
	private static void enter(DoubleTests.Yard yard, Act act, Vec3 from) {
		String problem = Director.of(yard.level.getServer()).enter(act, from, true);
		yard.check(problem == null, "не вышел: " + problem);
	}

	private static boolean stands(DoubleTests.Yard yard, Intruder.Guise guise) {
		return yard.body() != null && yard.body().guise() == guise;
	}

	/** Метель стихла, никто не смотрит: на его месте горка снега */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_guise1")
	public void leavesAHeap(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos at = BlockPos.containing(yard.at(10, 34));
		yard.place(yard.target, 10, 16, 0);
		yard.later(10, () -> enter(yard, new SnowAct(Stage.of(yard.level, yard.target, null, true), Vec3.atBottomCenterOf(at)), Vec3.atBottomCenterOf(at)));
		yard.later(30, () -> {
			yard.check(stands(yard, Intruder.Guise.SNOW), "не в снегу");
			yard.place(yard.target, 10, 16, 180);
			yard.each(() -> {
				if (yard.level.getBlockState(at).is(Blocks.SNOW)) {
					yard.level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(460, () -> yard.check(false, "горки нет"));
	}

	/** Подошли вплотную: отряхнулся, шапки снега на нём больше нет, никого не ударил */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_guise2")
	public void shakesOffTheSnow(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		Vec3 at = yard.at(10, 34);
		float health = yard.target.getHealth();
		yard.place(yard.target, 10, 16, 0);
		yard.later(10, () -> enter(yard, new SnowAct(Stage.of(yard.level, yard.target, null, true), at), at));
		yard.later(30, () -> yard.place(yard.target, 10, 31.5, 0));
		yard.later(36, () -> yard.each(() -> {
			if (yard.body() == null || yard.body().guise() == Intruder.Guise.NONE) {
				yard.check(yard.target.getHealth() == health, "ударил");
				yard.end();
				test.succeed();
			}
		}));
		yard.later(460, () -> yard.check(false, "не отряхнулся"));
	}

	/** Гость у ёлки: только под Новый год, один раз, подошедшему оставляет свёрток */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700, batch = "slaviki_guise3")
	public void guestAtTheTree(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		Yule yule = Yule.of(yard.level.getServer());
		boolean met = yule.met();
		BlockPos tree = BlockPos.containing(yard.at(10, 30));
		yard.level.setBlock(tree, StoryInit.TREE.defaultBlockState(), 2);
		yard.level.setBlock(tree.above(), StoryInit.TREE.defaultBlockState().setValue(TreeBlock.HALF, DoubleBlockHalf.UPPER), 2);
		yule.meet(false);
		yard.place(yard.target, 10, 14, 180);
		yard.later(10, () -> {
			yard.check(SantaAct.weight(Stage.of(yard.level, yard.target, null, true)) == 0, "пришёл в первые дни");
			yard.level.setDayTime(24000L * 30 + 18000);
			Stage stage = Stage.of(yard.level, yard.target, null, true);
			yard.check(SantaAct.weight(stage) > 0, "не хочет к ёлке");
			SantaAct act = SantaAct.plan(stage);
			yard.check(act != null, "у ёлки нет места");
			enter(yard, act, act.entry());
		});
		yard.later(40, () -> {
			yard.check(stands(yard, Intruder.Guise.SANTA), "без шубы");
			yard.place(yard.target, 10, 20, 0);
		});
		yard.later(80, () -> {
			yard.check(yule.met(), "увидели, а не запомнилось");
			yard.check(SantaAct.weight(Stage.of(yard.level, yard.target, null, true)) == 0, "придёт второй раз");
			yard.place(yard.target, 10, 26.5, 0);
			yard.each(() -> {
				BlockPos gift = BlockPos.betweenClosedStream(tree.offset(-3, -1, -3), tree.offset(3, 1, 3)).filter(pos -> yard.level.getBlockState(pos).is(StoryInit.GIFT)).map(BlockPos::immutable).findFirst().orElse(null);
				if (gift != null) {
					yard.check(yard.level.getBlockState(gift).getValue(GiftBlock.WRAP) == GiftBlock.HIS, "свёрток не его");
					yule.meet(met);
					yard.level.setBlock(gift, Blocks.AIR.defaultBlockState(), 3);
					yard.level.setBlock(tree, Blocks.AIR.defaultBlockState(), 3);
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(660, () -> yard.check(false, "свёртка нет, тело " + (yard.body() == null ? "ушло" : yard.body().guise())));
	}

	/** Снеговик поворачивается к нему, только пока на снеговика никто не смотрит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_guise4")
	public void snowmanFeelsHim(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos at = BlockPos.containing(yard.at(10, 24));
		yard.level.setBlock(at, StoryInit.SNOWMAN.defaultBlockState(), 3);
		yard.place(yard.target, 10, 16, 0);
		// он южнее снеговика и смотреть тот должен на юг, а стоит лицом на север
		yard.later(10, () -> enter(yard, new SnowAct(Stage.of(yard.level, yard.target, null, true), yard.at(10, 40)), yard.at(10, 40)));
		yard.later(110, () -> {
			yard.check(yard.level.getBlockState(at).getValue(SnowmanBlock.TURN) == 0, "повернулся на глазах");
			yard.place(yard.target, 10, 16, 180);
		});
		yard.later(114, () -> {
			SnowmanBlock.look(yard.level, at, yard.level.getBlockState(at));
			yard.check(yard.level.getBlockState(at).getValue(SnowmanBlock.TURN) == 4, "не повернулся, тело " + (yard.body() == null ? "ушло" : "здесь"));
			yard.level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
			yard.end();
			test.succeed();
		});
	}

	private static void canopy(DoubleTests.Yard yard, boolean stands) {
		Vec3 middle = yard.at(10, 24);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(middle.add(-3, 6, -3)), BlockPos.containing(middle.add(3, 7, 3)))) {
			yard.level.setBlock(pos, stands ? Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true) : Blocks.AIR.defaultBlockState(), 2);
		}
	}

	/** Смотрит на снег перед собой: он спрыгивает за спину, туда, куда не смотрят, и вниз головой не висит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_guise_hang1")
	public void dropsBehind(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		canopy(yard, true);
		yard.place(yard.target, 10, 24, 0);
		Vec3 perch = yard.at(10, 25).add(0, 7, 0);
		yard.later(10, () -> enter(yard, new DropAct(yard.level, yard.target, perch, true), perch));
		yard.later(15, () -> yard.each(() -> {
			Intruder body = yard.body();
			if (body == null) {
				return;
			}
			yard.check(!body.hangs(), "висит вниз головой");
			if (body.onGround() && !body.leaps() && body.getY() < perch.y - 3) {
				Vec3 to = body.position().subtract(yard.target.position());
				yard.check(to.horizontalDistance() < 6, "упал далеко: " + to.horizontalDistance());
				canopy(yard, false);
				yard.end();
				test.succeed();
			}
		}));
		yard.later(380, () -> yard.check(false, "не спрыгнул"));
	}

	/** Прыгать некуда или незачем: просто падает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_guise_hang2")
	public void fallsWithoutBranches(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		canopy(yard, false);
		Vec3 middle = yard.at(10, 24);
		BlockPos only = BlockPos.containing(middle.add(0, 7, 0));
		yard.level.setBlock(only, Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 2);
		yard.place(yard.target, 10, 24, 0);
		Vec3 perch = yard.at(10, 24).add(0, 7, 0);
		yard.later(10, () -> enter(yard, new DropAct(yard.level, yard.target, perch, true), perch));
		yard.later(20, () -> yard.each(() -> {
			Intruder body = yard.body();
			yard.check(body == null || !body.hangs(), "повис в пустоте");
			if (body == null || body.onGround()) {
				yard.level.setBlock(only, Blocks.AIR.defaultBlockState(), 2);
				yard.end();
				test.succeed();
			}
		}));
		yard.later(380, () -> yard.check(false, "не упал"));
	}
}
