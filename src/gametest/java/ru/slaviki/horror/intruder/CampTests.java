package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/** Третий у костра и дверь, которую держат изнутри */
public class CampTests implements FabricGameTest {
	private static void enter(DoubleTests.Yard yard, Act act, Vec3 from) {
		String problem = Director.of(yard.level.getServer()).enter(act, from, true);
		yard.check(problem == null, "не вышел: " + problem);
	}

	/** Садится к огню на свободное место, замечен - встаёт и уходит, никого не тронув */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_camp1")
	public void thirdAtFire(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos fire = BlockPos.containing(yard.at(10, 16));
		yard.level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState(), 3);
		yard.place(yard.target, 7.7, 16, -90);
		yard.place(yard.friend, 10, 18.4, 180);
		boolean[] sat = {false}, rose = {false};
		float health = yard.target.getHealth() + yard.friend.getHealth();
		yard.later(10, () -> {
			CampAct act = CampAct.plan(Stage.of(yard.level, yard.target, null, true));
			yard.check(act != null, "у огня нет места");
			enter(yard, act, yard.at(10, 40));
			yard.each(() -> {
				if (act.sits() && yard.body() != null) {
					sat[0] = true;
					double far = yard.body().position().distanceTo(Vec3.atBottomCenterOf(fire));
					yard.check(far > 1.4 && far < 3.2, "сидит не у огня: " + far);
				}
				rose[0] |= act.rises();
				if (rose[0] && (act.leaves() || yard.body() == null)) {
					yard.check(sat[0], "встал, не сидев");
					yard.check(yard.target.getHealth() + yard.friend.getHealth() == health, "кого-то ударил");
					yard.level.setBlock(fire, Blocks.AIR.defaultBlockState(), 3);
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(860, () -> yard.check(false, "сидел " + sat[0] + ", встал " + rose[0]));
	}

	/** Дом семь на семь с окном и открытой дверью. Возвращает его угол */
	private static BlockPos hut(DoubleTests.Yard yard) {
		BlockPos o = BlockPos.containing(yard.at(5, 24));
		for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(7, 4, 7))) {
			BlockPos in = pos.subtract(o);
			boolean wall = in.getX() == 0 || in.getX() == 7 || in.getZ() == 0 || in.getZ() == 7 || in.getY() == 4;
			yard.level.setBlock(pos, (wall ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState(), 3);
		}
		BlockPos door = o.offset(3, 0, 0);
		var state = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.OPEN, true);
		yard.level.setBlock(door, state, 2);
		yard.level.setBlock(door.above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
		yard.level.setBlock(o.offset(5, 1, 3), Blocks.GLASS.defaultBlockState(), 2);
		return o;
	}

	private static House look(DoubleTests.Yard yard, BlockPos o) {
		House.Scan scan = new House.Scan(yard.level, o.offset(3, 0, 3));
		while (!scan.tick(1000)) {
			// до конца
		}
		yard.check(scan.result() != null, "дом не осмотрен");
		return scan.result();
	}

	/** Хозяева далеко и не идут: подержал дверь полминуты и ушёл, а не простоял за ней вечер. И на крышу без дороги не собирается вовсе */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1400, batch = "slaviki_door_bored")
	public void leavesAnEmptyDoor(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos o = hut(yard);
		yard.place(yard.target, 44, 4, 180);
		yard.place(yard.friend, 46, 6, -90);
		BlockPos roof = yard.o.offset(30, 14, 30);
		BlockPos.betweenClosed(roof, roof.offset(5, 0, 5)).forEach(pos -> yard.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2));
		boolean ground = Stage.afoot(yard.level, yard.at(16, 14)), high = Stage.afoot(yard.level, Vec3.atBottomCenterOf(roof.offset(2, 1, 2)));
		BlockPos.betweenClosed(roof, roof.offset(5, 0, 5)).forEach(pos -> yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2));
		yard.check(ground, "по ровной земле не дойти");
		yard.check(!high, "собрался на крышу, куда нет дороги");
		int[] waited = {0};
		yard.later(10, () -> {
			DoorAct act = DoorAct.plan(Stage.of(yard.level, yard.target, look(yard, o), true));
			yard.check(act != null, "дверь не нашлась");
			enter(yard, act, yard.at(16, 14));
			yard.each(() -> {
				waited[0] += act.waits() && !act.leaves() ? 1 : 0;
				if (act.leaves()) {
					yard.check(waited[0] > 400 && waited[0] < 620, "держал дверь тиков: " + waited[0]);
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(1300, () -> yard.check(false, "всё ещё держит дверь: " + waited[0]));
	}

	/** Закрывает оставленную дверь, захлопывает её при хозяине и в конце стоит за порогом */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200, batch = "slaviki_camp2")
	public void holdsTheDoor(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos o = hut(yard);
		yard.place(yard.target, 8, 4, 180);
		yard.place(yard.friend, 36, 6, -90);
		int[] slams = {0};
		boolean[] shut = {false}, opened = {false};
		yard.later(10, () -> {
			House house = look(yard, o);
			DoorAct act = DoorAct.plan(Stage.of(yard.level, yard.target, house, true));
			yard.check(act != null, "дверь не нашлась: " + house.openings);
			enter(yard, act, yard.at(16, 14));
			int[] wait = {0};
			yard.each(() -> {
				boolean open = yard.level.getBlockState(act.where()).getValue(DoorBlock.OPEN);
				if (act.waits() && !open && !shut[0]) {
					shut[0] = true;
					yard.place(yard.target, 8, 22, 0);
				}
				if (shut[0] && act.waits() && ++wait[0] % 25 == 0 && !open) {
					var now = yard.level.getBlockState(act.where());
					((DoorBlock) now.getBlock()).setOpen(yard.target, yard.level, now, act.where(), true);
					opened[0] = true;
				} else if (opened[0] && !open) {
					slams[0]++;
					opened[0] = false;
				}
				if (act.faces()) {
					yard.check(slams[0] >= 1 && slams[0] <= 2, "захлопнул " + slams[0]);
					yard.check(yard.body().distanceTo(yard.target) < 7, "за порогом никого");
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(1150, () -> yard.check(false, "закрыл " + shut[0] + ", захлопнул " + slams[0] + ", тело " + (yard.body() == null ? "нет" : yard.body().position())));
	}
}
