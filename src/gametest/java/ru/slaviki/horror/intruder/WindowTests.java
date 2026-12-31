package ru.slaviki.horror.intruder;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Winter;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.yule.GarlandBlock;

/** Сцены за стеклом: подошёл, сыграл, ушёл, ничего за собой не оставил сломанным */
public class WindowTests implements FabricGameTest {
	/** Дом 8x8 с дверью на север и окном 2x1 на восток. lamp - светло ли внутри */
	private static BlockPos hut(DoubleTests.Yard yard, boolean lamp, boolean garland) {
		BlockPos o = BlockPos.containing(yard.at(5, 24));
		for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(7, 4, 7))) {
			BlockPos in = pos.subtract(o);
			boolean wall = in.getX() == 0 || in.getX() == 7 || in.getZ() == 0 || in.getZ() == 7 || in.getY() == 4;
			yard.level.setBlock(pos, (wall ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState(), 3);
		}
		var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
		yard.level.setBlock(o.offset(2, 0, 0), door, 2);
		yard.level.setBlock(o.offset(2, 1, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
		for (int z = 3; z < 5; z++) {
			yard.level.setBlock(o.offset(7, 1, z), Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.NORTH, true).setValue(IronBarsBlock.SOUTH, true), 2);
		}
		if (lamp) {
			yard.level.setBlock(o.offset(3, 3, 3), Blocks.GLOWSTONE.defaultBlockState(), 3);
		}
		for (int x = 1; garland && x < 7; x++) {
			yard.level.setBlock(o.offset(x, 2, 6), StoryInit.GARLAND.defaultBlockState().setValue(GarlandBlock.FACING, Direction.NORTH).setValue(CopperBulbBlock.LIT, true), 3);
		}
		yard.place(yard.target, 8, 28, -90);
		yard.place(yard.friend, 9, 26, -90);
		return o;
	}

	private static void plays(GameTestHelper test, String id, boolean lamp, boolean garland) {
		plays(test, id, lamp, garland, () -> { });
	}

	private static void plays(GameTestHelper test, String id, boolean lamp, boolean garland, Runnable after) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos o = hut(yard, lamp, garland);
		if (RimeAct.ID.equals(id)) {
			// иней бывает только зимой, а режиссёр по ходу сцены пересчитывает зиму по дню мира: одного Winter.set мало
			yard.level.setDayTime(24000L * 20 + 18000);
		}
		Act[] act = {null};
		int[] shown = {0};
		yard.later(30, () -> {
			House.Scan scan = new House.Scan(yard.level, o.offset(3, 0, 3));
			while (!scan.tick(1000)) {
				// до конца
			}
			House house = scan.result();
			yard.check(house != null, "дом не осмотрен");
			act[0] = Trick.of(id).plan().apply(Stage.of(yard.level, yard.target, house, true));
			yard.check(act[0] != null, id + ": нет места, проёмы " + house.openings);
			String problem = Director.of(yard.level.getServer()).enter(act[0], yard.at(20, 30), true);
			yard.check(problem == null, id + ": не вышел: " + problem);
			yard.each(() -> {
				Intruder body = yard.body();
				if (body != null && Sight.clear(yard.level, yard.target.getEyePosition(), body.eyes())) {
					shown[0]++;
				}
				if (act[0].leaves()) {
					yard.check(!act[0].failed(), id + " сорвалась: " + act[0].why());
					yard.check(!garland || lit(yard, o) == 6, "гирлянда не загорелась: " + lit(yard, o));
					yard.check(!id.equals(GuestAct.ID) || body == null || body.traceless, "гость оставил обратные следы");
					after.run();
					yard.check(id.equals(GuestAct.ID) || id.equals(RimeAct.ID) || garland || shown[0] > 10, id + ": его так и не увидели");
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(1750, () -> yard.check(false, id + " не кончилась, видели " + shown[0]));
	}

	private static int lit(DoubleTests.Yard yard, BlockPos o) {
		int lit = 0;
		for (int x = 1; x < 7; x++) {
			var state = yard.level.getBlockState(o.offset(x, 2, 6));
			lit += state.getBlock() instanceof GarlandBlock && state.getValue(CopperBulbBlock.LIT) ? 1 : 0;
		}
		return lit;
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1800, batch = "slaviki_window1")
	public void echoPlays(GameTestHelper test) {
		plays(test, EchoAct.ID, true, false);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1800, batch = "slaviki_window2")
	public void mirrorPlays(GameTestHelper test) {
		plays(test, MirrorAct.ID, true, false);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1800, batch = "slaviki_window3")
	public void tallyPlays(GameTestHelper test) {
		plays(test, TallyAct.ID, true, false);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1800, batch = "slaviki_window4")
	public void garlandComesBack(GameTestHelper test) {
		plays(test, GarlandAct.ID, false, true);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1800, batch = "slaviki_window5")
	public void guestLeavesNoTrackBack(GameTestHelper test) {
		plays(test, GuestAct.ID, true, false);
	}

	/** Сцену оборвали на половине: лампы, которые погасил он, загораются сами */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1800, batch = "slaviki_window7")
	public void cutGarlandIsLitAgain(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos o = hut(yard, false, true);
		boolean[] cut = {false};
		yard.later(30, () -> {
			House.Scan scan = new House.Scan(yard.level, o.offset(3, 0, 3));
			while (!scan.tick(1000)) {
				// до конца
			}
			Act act = Trick.of(GarlandAct.ID).plan().apply(Stage.of(yard.level, yard.target, scan.result(), true));
			yard.check(act != null, "гирлянде нет места");
			String problem = Director.of(yard.level.getServer()).enter(act, yard.at(20, 30), true);
			yard.check(problem == null, "не вышел: " + problem);
			yard.each(() -> {
				if (!cut[0] && lit(yard, o) < 5) {
					cut[0] = true;
					Director.of(yard.level.getServer()).dismiss();
				} else if (cut[0] && lit(yard, o) == 6) {
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(1700, () -> yard.check(false, "лампы так и не горят: " + lit(yard, o) + ", обрывали " + cut[0]));
	}

	/** Только зимой: летом инея нет и сцены тоже. Своя пачка, поэтому зима никому не мешает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1800, batch = "slaviki_window6")
	public void rimePlays(GameTestHelper test) {
		float was = Winter.now();
		Winter.set(1);
		plays(test, RimeAct.ID, false, false, () -> Winter.set(was));
	}

	/** Отражённый взгляд, пустое место в счёте */
	@GameTest(template = EMPTY_STRUCTURE)
	public void mirrorsAndCounts(GameTestHelper test) {
		Vec3 out = new Vec3(0, 0, -1), back = EchoAct.mirrored(new Vec3(.6, .1, -.8), out);
		test.assertTrue(back.distanceTo(new Vec3(.6, .1, .8)) < 1e-6, "зеркало врёт: " + back);
		double empty = TallyAct.empty(List.of(-.9, .1), -1.2, 1.3);
		test.assertTrue(empty > 1.2, "лишнего насчитал на занятом месте: " + empty);
		test.succeed();
	}
}
