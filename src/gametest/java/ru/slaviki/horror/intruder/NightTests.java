package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.tests.story.BuildChecks;

/** 1.5.0: стоит у лестницы, гасит брошенный костёр, друг вдалеке при живом друге рядом, привычки */
public class NightTests implements FabricGameTest {
	/** Внизу у ступени: неподвижен, лицо к человеку наверху. Посмотрели и отвернулись - его нет, и наверх он не пошёл */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1600, batch = "slaviki_foot")
	public void waitsAtTheFoot(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		int deck = 24;
		BlockPos o = BuildChecks.tower(level, 1, deck).origin;
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				level.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true);
			}
		}
		long time = level.getDayTime();
		level.setDayTime(18000);
		ServerPlayer up = test.makeMockServerPlayerInLevel();
		up.setGameMode(GameType.SURVIVAL);
		up.setInvulnerable(true);
		up.moveTo(o.getX() + .5, o.getY() + deck + 1, o.getZ() + .5);
		FootAct[] act = {null};
		int[] stood = {0};
		Runnable end = () -> {
			Director.of(level.getServer()).dismiss();
			level.getServer().getPlayerList().remove(up);
			level.setDayTime(time);
		};
		test.runAfterDelay(40, () -> {
			House.Scan scan = new House.Scan(level, o.above(deck + 1));
			while (!scan.tick(1000)) {
				// до конца
			}
			Stage stage = new Stage(level, up, scan.result(), 1, 0, true, Memory.of(level).person(up));
			act[0] = FootAct.plan(stage);
			String problem = act[0] == null ? "не нашёл ступеней" : !act[0].shows(stage) ? "встал там, где его с мостика не видно" : FootAct.weight(stage) <= 0 ? "вес ноль ночью на вышке"
					: Director.of(level.getServer()).enter(act[0], act[0].stage().add(act[0].stage().subtract(Vec3.atBottomCenterOf(o)).multiply(1, 0, 1).normalize().scale(6)), true);
			if (problem != null) {
				end.run();
				test.fail(problem);
			}
		});
		boolean[] over = {false};
		test.onEachTick(() -> {
			if (act[0] == null || over[0]) {
				return;
			}
			Intruder me = Director.of(level.getServer()).body();
			if (me != null && act[0].stands()) {
				stood[0]++;
				if (me.position().distanceTo(act[0].stage()) > 1.6) {
					over[0] = true;
					end.run();
					test.fail("сошёл с места: " + me.position().subtract(act[0].stage()));
				} else if (stood[0] == 60) {
					// вышел на край мостика и посмотрел вниз
					Vec3 out = act[0].stage().subtract(Vec3.atBottomCenterOf(o)).multiply(1, 0, 1).normalize();
					up.moveTo(o.getX() + .5 + out.x * 11, o.getY() + deck + 1, o.getZ() + .5 + out.z * 11);
				}
				if (stood[0] > 60) {
					boolean look = stood[0] < 90;
					up.setNoGravity(true);
					Vec3 to = me.position().add(0, 2, 0).subtract(up.getEyePosition());
					up.setXRot(look ? (float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())) : -89);
					up.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)) + (look ? 0 : 180));
					up.setYHeadRot(up.getYRot());
				}
			} else if (me == null || act[0].leaves()) {
				over[0] = true;
				String how = "стоял " + stood[0] + ", " + (me == null ? "исчез" : "уходит: " + act[0].why()) + ", " + act[0].ending();
				end.run();
				test.assertTrue(me == null && stood[0] > 90 && stood[0] < 140 && act[0].ending().equals("отвернулись"), how);
				test.succeed();
			}
		});
	}

	/** Костёр без присмотра гаснет, и он ждёт рядом. У костра сидят - не трогает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200, batch = "slaviki_snuff")
	public void snuffsLeftFire(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		BlockPos fire = BlockPos.containing(yard.at(10, 30));
		yard.level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState(), 3);
		yard.place(yard.friend, 9, 26, 0);
		yard.place(yard.target, 10, 10, 180);
		yard.later(20, () -> {
			yard.check(SnuffAct.plan(Stage.of(yard.level, yard.target, null, true)) == null, "гасит костёр, у которого сидят");
			yard.place(yard.friend, 12, 10, 180);
			SnuffAct act = SnuffAct.plan(Stage.of(yard.level, yard.target, null, true));
			yard.check(act != null, "не заметил брошенный костёр");
			String problem = Director.of(yard.level.getServer()).enter(act, yard.at(10, 46), true);
			yard.check(problem == null, "не вышел: " + problem);
			boolean[] out = {false};
			yard.each(() -> {
				if (!out[0] && !CampfireBlock.isLitCampfire(yard.level.getBlockState(fire))) {
					out[0] = true;
					yard.check(yard.level.getBlockState(fire).is(Blocks.CAMPFIRE), "костёр пропал");
					yard.check(yard.body() != null && yard.body().position().distanceTo(Vec3.atBottomCenterOf(fire)) < 3, "погас сам");
					yard.later(5, () -> {
						yard.level.setBlock(fire, Blocks.AIR.defaultBlockState(), 3);
						yard.end();
						test.succeed();
					});
				}
			});
			yard.later(1100, () -> yard.check(out[0], "так и не погасил"));
		});
	}

	/** Друг рядом, и он же вдалеке. Разглядели, отвернулись - вдалеке никого. Пошли к нему - близко не подпустил */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700, batch = "slaviki_fourth")
	public void friendFarAway(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		// открытая площадка без стены посередине
		for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(22, 1, 0), yard.o.offset(22, 5, 34))) {
			yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
		}
		yard.place(yard.target, 6, 16, 90);
		yard.place(yard.friend, 6, 19, 90);
		yard.later(20, () -> {
			Stage stage = Stage.of(yard.level, yard.target, null, true);
			FourthAct act = null;
			for (int i = 0; i < 20 && act == null; i++) {
				act = FourthAct.plan(stage);
			}
			yard.check(act != null, "вдалеке нет места");
			FourthAct scene = act;
			yard.check(scene.stage().distanceTo(yard.target.position()) > 10, "слишком близко");
			String problem = Director.of(yard.level.getServer()).enter(scene, scene.entry(), true);
			yard.check(problem == null, "не вышел: " + problem);
			yard.later(20, () -> {
				Intruder me = yard.body();
				yard.check(me != null && yard.friend.getUUID().equals(me.mimic()), "не похож на друга");
				Vec3 to = me.position().subtract(yard.target.position());
				yard.place(yard.target, 6, 16, (float) Math.toDegrees(Math.atan2(-to.x, to.z)));
			});
			yard.later(75, () -> {
				yard.check(scene.seen() > 26, "его не видно: " + scene.seen());
				yard.place(yard.target, 6, 16, yard.target.getYRot() + 180);
			});
			yard.later(110, () -> {
				yard.check(yard.body() == null, "отвернулись, а он всё стоит");
				yard.end();
				test.succeed();
			});
		});
	}

	/** Знакомую дверцу помнит, час выхода тоже, и всё это переживает перезаход, а со временем тускнеет */
	@GameTest(template = EMPTY_STRUCTURE)
	public void learnsHabits(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Memory memory = new Memory(1);
		java.util.UUID who = java.util.UUID.randomUUID();
		Memory.Person person = memory.person(who);
		BlockPos bed = new BlockPos(100, 80, 100), wardrobe = new BlockPos(103, 80, 101);
		person.hid(wardrobe);
		person.hid(wardrobe.above());
		test.assertTrue(person.hides(wardrobe) == 2 && person.hides(bed) == 0, "место не запомнил");
		for (int night = 0; night < 3; night++) {
			test.assertTrue(person.due(18500) == 0, "гадает по двум ночам");
			person.steps(bed, bed, 18100);
			person.steps(bed, bed.offset(0, -20, 0), 18200);      // вниз с вышки
			person.steps(bed, bed.offset(30, -20, 0), 18300);     // уже снаружи: не считается
		}
		test.assertTrue(person.due(18500) == 1 && person.due(17500) == 1 && person.due(14000) == 0 && person.due(3000) == 0,
				"час выхода: " + person.due(18500) + " " + person.due(17500) + " " + person.due(14000));
		Memory again = Memory.load(memory.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess());
		test.assertTrue(again.person(who).hides(wardrobe) == 2 && again.person(who).due(18500) == 1, "забыл после перезахода");
		again.fade(10);
		again.fade(24);
		test.assertTrue(again.person(who).hides(wardrobe) == 0 && again.person(who).due(18500) == 0, "помнит вечно");
		test.succeed();
	}
}
