package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Шаги из боковой ветки: штрек, которым пришёл человек, и глухой ход вбок с поворотом */
public class BranchTests implements FabricGameTest {
	private static void hall(DoubleTests.Yard yard, int x0, int z0, int x1, int z1) {
		for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(x0, 1, z0), yard.o.offset(x1, 3, z1))) {
			yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
		}
	}

	private static void rock(DoubleTests.Yard yard, boolean on) {
		for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(0, 1, 0), yard.o.offset(48, 9, 48))) {
			yard.level.setBlock(pos, (on ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
		}
	}

	/** Место в ветке, а не на обратном пути; идёт, пока идут; лишний шаг ровно один на остановку */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1100, batch = "slaviki_branch")
	public void lagsOneStepBehind(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 8);
		rock(yard, true);
		hall(yard, 2, 15, 26, 17);        // штрек
		hall(yard, 22, 18, 24, 32);       // ветка
		hall(yard, 25, 30, 40, 32);       // за поворотом
		yard.place(yard.friend, 3, 16, -90);
		yard.place(yard.target, 4, 16, -90);
		int[] walked = {0};
		boolean[] walks = {true};
		yard.each(() -> {
			if (yard.body() == null && walked[0] < 70) {
				walked[0]++;
				yard.place(yard.target, 4 + walked[0] * .2, 16, -90);      // пришёл по штреку
			} else if (yard.body() != null && walks[0]) {
				yard.target.setKnownMovement(new Vec3(.05, 0, 0));
				yard.sounds(yard.target);
			}
		});
		MineAct[] act = {null};
		Runnable[] begin = {null};
		int[] tries = {0};
		begin[0] = () -> {
			MineAct one = MineAct.beside(Stage.of(yard.level, yard.target, null, true));
			if (one != null && one.extra() == 0) {
				for (Vec3 door : one.entries()) {
					if (act[0] == null && Director.of(yard.level.getServer()).enter(one, door, true) == null) {
						act[0] = one;
					}
				}
			}
			if (act[0] == null) {
				yard.check(++tries[0] < 8, "из ветки выйти не смог");
				yard.later(20, begin[0]);
				return;
			}
			Vec3 at = act[0].stage();
			yard.check(at.z > yard.o.getZ() + 18, "встал не в ветке: " + at.subtract(yard.at(0, 0)));
			yard.check(Habits.way(yard.target).stream().allMatch(w -> w.distanceTo(at) > 4.9), "стоит на обратном пути");
			yard.later(360, () -> {
				yard.check(!act[0].leaves(), "ушёл, пока люди идут");
				yard.check(act[0].extra() == 0, "лишний шаг на ходу");
				walks[0] = false;
			});
			yard.later(460, () -> {
				int extra = act[0].extra();
				walks[0] = true;
				yard.check(extra == 1, "лишних шагов на остановку: " + extra + ", " + act[0].state());
				yard.end();
				rock(yard, false);
				test.succeed();
			});
		};
		yard.later(110, begin[0]);
	}
}
