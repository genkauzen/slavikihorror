package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.ClawBlock;
import ru.slaviki.horror.home.HomeInit;

/** 1.0: осмотр чужой вещи и борозды когтей */
public class InspectTests implements FabricGameTest {
	/** Сидит у костра на виду. Пока не смотрят - возится, посмотрели - замер, поднял голову и ушёл сам, костёр цел */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200, batch = "slaviki_inspect")
	public void studiesTheCampfire(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 13);
		yard.place(yard.target, 3, 8, 90);
		yard.place(yard.friend, 3, 10, 90);
		BlockPos fire = yard.o.offset(17, 1, 8);
		yard.level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState(), 2);
		// угол, из-за которого он выходит
		InspectAct[] act = {null};
		boolean[] studied = {false}, looked = {false}, met = {false};
		yard.each(() -> {
			Intruder me = yard.body();
			if (me == null || act[0] == null || me.act() != act[0]) {
				return;
			}
			studied[0] |= me.gesture() == Gesture.STUDY && me.position().distanceTo(fire.getCenter()) < 2.6;
			if (studied[0] && looked[0]) {
				yard.target.lookAt(Anchor.EYES, me.eyes());
				met[0] |= !act[0].leaves() && me.gesture() == Gesture.NONE;
			}
		});
		yard.later(60, () -> {
			act[0] = InspectAct.plan(Stage.of(yard.level, yard.target, null, true));
			yard.check(act[0] != null, "не нашёл, что осматривать");
			String problem = Director.of(yard.level.getServer()).enter(act[0], act[0].stage().add(3, 0, 5), true);
			yard.check(problem == null, problem);
		});
		yard.later(400, () -> {
			yard.check(studied[0] && !act[0].leaves(), "не сел к костру: " + act[0].state() + " " + act[0].why());
			looked[0] = true;
		});
		yard.later(620, () -> {
			yard.check(met[0] && act[0].leaves() && act[0].fear() > .3f, "не поднял голову или не ушёл: " + act[0].state() + ", страх " + act[0].fear());
			yard.check(yard.level.getBlockState(fire).is(Blocks.CAMPFIRE), "костёр пропал");
			yard.end();
			test.succeed();
		});
	}

	/** Борозды ложатся только на дерево и вплотную, пара стирается целиком, на открытой двери их не видно */
	@GameTest(template = EMPTY_STRUCTURE)
	public void clawsStayOnWood(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos wall = test.absolutePos(new BlockPos(3, 1, 3)), front = wall.north();
		level.setBlockAndUpdate(wall.below(), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
		test.assertTrue(!ClawBlock.carve(level, front, Direction.NORTH, 0, 400), "поцарапал камень");
		level.setBlockAndUpdate(wall, Blocks.SPRUCE_LOG.defaultBlockState());
		test.assertTrue(!ClawBlock.carve(level, front, Direction.NORTH, 0, 400), "половина отметины повисла на камне");
		level.setBlockAndUpdate(wall.above(), Blocks.SPRUCE_LOG.defaultBlockState());
		test.assertTrue(ClawBlock.carve(level, front, Direction.NORTH, 1, 3), "ствол не поцарапал");
		test.assertTrue(Claws.near(level, front, 3) == 1, "отметин " + Claws.near(level, front, 3));
		level.destroyBlock(front.above(), false);
		test.assertTrue(level.getBlockState(front).isAir(), "вторая половина осталась");
		test.assertTrue(level.getBlockState(wall).is(Blocks.SPRUCE_LOG), "ствол пострадал");
		// дверь ставят снаружи: створка вровень с наружной стороной
		level.setBlock(wall, Blocks.AIR.defaultBlockState(), 2);
		level.setBlock(wall.above(), Blocks.AIR.defaultBlockState(), 2);
		var door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
		level.setBlock(wall, door, 3);
		level.setBlock(wall.above(), door.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 3);
		test.assertTrue(ClawBlock.carve(level, front, Direction.NORTH, 2, 3), "дверь не поцарапал");
		((DoorBlock) Blocks.SPRUCE_DOOR).setOpen(null, level, level.getBlockState(wall), wall, true);
		test.assertTrue(level.getBlockState(front).is(HomeInit.CLAWS) && !level.getBlockState(front).getValue(ClawBlock.SHOWN), "на открытой двери борозды висят в воздухе: " + level.getBlockState(front));
		((DoorBlock) Blocks.SPRUCE_DOOR).setOpen(null, level, level.getBlockState(wall), wall, false);
		test.assertTrue(level.getBlockState(front.above()).getValue(ClawBlock.SHOWN), "дверь закрыли, а борозд нет");
		test.runAfterDelay(10, () -> {
			test.assertTrue(level.getBlockState(front).isAir() && level.getBlockState(front.above()).isAir(), "не затянулись");
			test.succeed();
		});
	}

	/** Больше двух отметин на доме сразу не бывает, и на глазах они не появляются */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_claws")
	public void sparesTheHouse(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 14);
		yard.place(yard.target, 4, 30, 90);
		yard.place(yard.friend, 6, 30, 90);
		for (int x = 10; x < 20; x += 2) {
			for (int y = 1; y < 5; y++) {
				yard.level.setBlock(yard.o.offset(x, y, 8), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
			}
		}
		yard.later(40, () -> {
			int made = 0;
			Vec3 seen = yard.at(18, 9);
			yard.target.lookAt(Anchor.EYES, seen.add(0, 2, 0));
			yard.check(!Claws.parting(yard.level, seen), "появились на глазах");
			yard.place(yard.target, 4, 30, 0);
			yard.target.setXRot(60);
			for (int x = 10; x < 20; x += 2) {
				made += Claws.parting(yard.level, yard.at(x, 9)) ? 1 : 0;
			}
			yard.check(made == 2, "отметин на стене: " + made);
			yard.end();
			test.succeed();
		});
	}

	/** Проверка, видят ли друг друга далёкие люди, не создаёт землю между ними */
	@GameTest(template = EMPTY_STRUCTURE)
	public void sightLoadsNothing(GameTestHelper test) {
		var level = test.getLevel();
		Vec3 here = Vec3.atCenterOf(test.absolutePos(new BlockPos(1, 90, 1)));
		for (double far : new double[]{190, 4000}) {
			Vec3 there = here.add(0, 0, -far);
			int before = level.getChunkSource().getLoadedChunksCount();
			test.assertTrue(!Sight.clear(level, here, there), "видит сквозь непрогруженное");
			test.assertTrue(level.getChunkSource().getLoadedChunksCount() == before, "взгляд загрузил землю");
		}
		test.succeed();
	}
}
