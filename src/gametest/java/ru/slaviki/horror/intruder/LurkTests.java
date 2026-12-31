package ru.slaviki.horror.intruder;

import java.util.function.Consumer;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.tests.story.BuildChecks;

/** Засада на тёмной вышке */
public class LurkTests implements FabricGameTest {
	private static final int DECK = 24;

	/** Одна постановка: вышка ночью без света, человек в кабине. У каждого теста своя пачка: Intruder один */
	private static final class Scene {
		final GameTestHelper test;
		final ServerLevel level;
		final BlockPos o;
		ServerPlayer guest;
		LurkAct act;
		BlockPos hatch;
		/** Высшая точка глаз, пока показывается, и низшая его точка наверху */
		double eyes, low = 999;
		boolean waited, opened, held, window;
		LurkAct.Spot spot;
		Vec3 waits;
		private final long time, calm;
		private final Evening evening;
		private BlockPos torch;

		Scene(GameTestHelper test) {
			this.test = test;
			level = test.getLevel();
			o = BuildChecks.tower(level, 1, DECK).origin;
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) {
					level.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true);
				}
			}
			time = level.getDayTime();
			calm = Memory.of(level).calmUntil;
			level.setDayTime(18000);
			Memory.of(level).calmUntil = 0;
			evening = Memory.of(level).evening(level);
			Memory.of(level).provoke(level, Evening.HUNT);      // в тихую ночь он не хватает: это проверяет quietNight
		}

		void stand(double x, double z) {
			guest.moveTo(o.getX() + .5 + x, o.getY() + DECK + 1, o.getZ() + .5 + z);
		}

		void lid(boolean open) {
			for (BlockPos pos : BlockPos.betweenClosed(hatch.offset(0, 0, -3), hatch.offset(0, 0, 3))) {
				if (level.getBlockState(pos).getBlock() instanceof HatchBlock) {
					level.setBlock(pos, level.getBlockState(pos).setValue(TrapDoorBlock.OPEN, open).setValue(HatchBlock.AJAR, false), 3);
				}
			}
		}

		boolean lidOpen() {
			return level.getBlockState(hatch).getValue(TrapDoorBlock.OPEN);
		}

		void light() {
			torch = o.offset(-2, DECK + 1, -2);
			level.setBlock(torch, Blocks.TORCH.defaultBlockState(), 3);
		}

		Intruder body() {
			Intruder me = Director.of(level.getServer()).body();
			return me != null && act != null && me.act() == act ? me : null;
		}

		String state() {
			return (act == null ? "сцены нет" : act.state() + (act.failed() ? ", сорвалось: " + act.why() : "")) + ", низ " + (low - o.getY()) + ", глаза " + (eyes - o.getY());
		}

		void end() {
			Director.of(level.getServer()).dismiss();
			level.getServer().getPlayerList().remove(guest);
			if (torch != null) {
				level.setBlock(torch, Blocks.AIR.defaultBlockState(), 3);
			}
			Memory.of(level).provoke(level, evening);
			level.setDayTime(time);
			Memory.of(level).calmUntil = calm;
		}

		House house() {
			House.Scan scan = new House.Scan(level, o.above(DECK + 1));
			while (!scan.tick(1000)) {
				// до конца
			}
			return scan.result();
		}

		/** Ставит сцену и гоняет её до done или пока не уйдёт */
		void play(int phase, boolean open, Consumer<LurkAct> setup, Consumer<Intruder> each, java.util.function.BooleanSupplier done, Runnable check) {
			guest = test.makeMockServerPlayerInLevel();
			guest.setGameMode(GameType.SURVIVAL);
			stand(0, 0);
			test.runAfterDelay(40, () -> {
				Director.of(level.getServer()).dismiss();
				Stage stage = new Stage(level, guest, house(), phase, 0, false, Memory.of(level).person(guest));
				StairsAct stairs = StairsAct.plan(stage);
				hatch = stairs.hatch();
				lid(open);
				act = LurkAct.plan(stage);
				String problem = act == null ? "нет плана: свет " + stage.house().glow(level) : null;
				if (problem == null) {
					setup.accept(act);
					problem = Director.of(level.getServer()).enter(act, act.stage().add(act.stage().subtract(Vec3.atBottomCenterOf(o)).multiply(1, 0, 1).normalize().scale(4)), true);
				}
				if (problem != null) {
					end();
					test.fail(problem);
				}
			});
			boolean[] over = {false};
			test.onEachTick(() -> {
				if (over[0] || act == null) {
					return;
				}
				Intruder me = body();
				if (me != null) {
					LurkAct.Step step = act.now();
					window |= step == LurkAct.Step.WINDOW;
					held |= act.holding();
					if (step == LurkAct.Step.WAIT && !waited) {
						waited = true;
						spot = act.spot();
						waits = me.position();
					}
					if (step == LurkAct.Step.SHOW) {
						eyes = Math.max(eyes, me.eyes().y);
					}
					if (waited && step != LurkAct.Step.DOWN && step != LurkAct.Step.OVER && !act.leaves()) {
						low = Math.min(low, me.getY());
					}
					each.accept(me);
				}
				if (done.getAsBoolean() || act.leaves() || me == null) {
					over[0] = true;
					try {
						check.run();
					} finally {
						end();
					}
					test.succeed();
				}
			});
		}
	}

	/** Люк закрыт: посидел под крышкой и ушёл, крышку не открыл и даже щели не оставил */
	/** Крыша вышки - не порода: в кабине и на лестнице человек не под землёй, а под вышкой - под землёй */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lurk_aloft")
	public void cabinIsNotUnderground(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos o = BuildChecks.tower(level, 1, DECK).origin;
		// земля вокруг вышки должна быть загружена, как при живом игроке рядом
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				level.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true);
			}
		}
		test.runAfterDelay(5, () -> {
			test.assertTrue(Stage.aloft(level, o.offset(0, DECK + 1, 0)), "кабина посчитана подземельем");
			test.assertTrue(Stage.aloft(level, o.offset(0, DECK / 2, 0)), "лестница посчитана подземельем");
			test.assertTrue(Stage.aloft(level, o.offset(14, DECK + 1, 0)), "вылет лестницы/площадки радиуса 14 не покрыт");
			test.assertTrue(!Stage.aloft(level, o.offset(15, DECK + 1, 0)), "за радиусом 14 посчитано вышкой");
			test.assertTrue(!Stage.aloft(level, o.offset(0, -12, 0)), "шахта под вышкой посчитана вышкой");
			test.assertTrue(!Stage.aloft(level, o.offset(30, DECK + 1, 0)), "далеко от вышки - не вышка");
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					level.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, false);
				}
			}
			test.succeed();
		});
	}

	/** Под землёй Director.entries находит достижимые скрытые места в соседнем коридоре */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_lurk_under")
	public void undergroundBaseFindsHiddenEntries(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos o = new BlockPos(7400, 140, 7400);
		int x0 = (o.getX() >> 4) - 1, x1 = (o.getX() + 30 >> 4) + 1;
		int z0 = (o.getZ() >> 4) - 1, z1 = (o.getZ() + 24 >> 4) + 1;
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				level.setChunkForced(x, z, true);
			}
		}
		for (int x = x0 - 3; x <= x1 + 3; x++) {
			for (int z = z0 - 3; z <= z1 + 3; z++) {
				level.getChunk(x, z);
			}
		}
		for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(30, 0, 24))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
		}
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(0, 1, 0), o.offset(30, 4, 24))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
		}
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(0, 18, 0), o.offset(30, 18, 24))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
		}
		// Г-образный коридор: дальнее колено скрыто за углом на дистанции 22..28 блоков
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(2, 1, 2), o.offset(26, 3, 4))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
		}
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(24, 1, 5), o.offset(26, 3, 20))) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
		}
		@SuppressWarnings("removal")
		ServerPlayer watcher = test.makeMockServerPlayerInLevel();
		watcher.setGameMode(GameType.SURVIVAL);
		Vec3 stage = Vec3.atBottomCenterOf(o.offset(3, 1, 3));
		watcher.moveTo(stage.x, stage.y, stage.z, -90, 0);
		watcher.setYHeadRot(-90);
		test.runAfterDelay(40, () -> {
			try {
				java.util.List<Vec3> found = Director.of(level.getServer()).entries(stage);
				test.assertTrue(!found.isEmpty(), "подземные точки выхода не найдены");
				for (Vec3 p : found) {
					BlockPos feet = BlockPos.containing(p);
					double dist = p.distanceTo(stage);
					test.assertTrue(!level.canSeeSky(feet), "точка выхода видит небо: " + p);
					test.assertTrue(dist >= 16 && dist <= 44, "дистанция вне 16..44: " + dist);
					test.assertTrue(Sight.standable(level, feet), "на точке нельзя стоять: " + p);
					test.assertTrue(!Sight.anyoneSees(level, p), "точка на виду: " + p);
				}
			} finally {
				level.getServer().getPlayerList().remove(watcher);
				for (int x = x0; x <= x1; x++) {
					for (int z = z0; z <= z1; z++) {
						level.setChunkForced(x, z, false);
					}
				}
			}
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_1")
	public void waitsUnderClosedHatch(GameTestHelper test) {
		var scene = new Scene(test);
		boolean[] opened = {false};
		scene.play(1, false, act -> act.patience(200), me -> opened[0] |= scene.lidOpen(), () -> false, () -> {
			var lid = scene.level.getBlockState(scene.hatch);
			test.assertTrue(scene.waited && scene.spot == LurkAct.Spot.UNDER && scene.waits.y > scene.o.getY() + DECK - 3 && !opened[0]
					&& !lid.getValue(HatchBlock.AJAR) && scene.act.leaves() && !scene.held && scene.guest.getHealth() == scene.guest.getMaxHealth(), scene.state());
		});
	}

	/** Открыли люк над ним, фаза 1: голова над краем, и ушёл */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_2")
	public void peeksOverTheEdge(GameTestHelper test) {
		var scene = new Scene(test);
		scene.play(1, false, act -> {
		}, me -> {
			if (scene.act.now() == LurkAct.Step.WAIT && !scene.opened) {
				scene.opened = true;
				scene.lid(true);
			}
		}, () -> false, () -> test.assertTrue(scene.eyes > scene.o.getY() + DECK + 1 && scene.act.leaves() && !scene.held && scene.guest.isAlive()
				&& scene.guest.getHealth() == scene.guest.getMaxHealth(), scene.state()));
	}

	/** Захлопнули, пока показывается: он внизу и нигде не застрял */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_3")
	public void slammedHatch(GameTestHelper test) {
		var scene = new Scene(test);
		boolean[] slammed = {false, false};
		scene.play(3, false, act -> {
		}, me -> {
			if (scene.act.now() == LurkAct.Step.WAIT && !scene.opened) {
				scene.opened = true;
				scene.lid(true);
			}
			if (scene.act.now() == LurkAct.Step.SHOW && scene.eyes > scene.o.getY() + DECK + 1 && !slammed[0]) {
				slammed[0] = true;
				scene.lid(false);
			}
			slammed[1] |= slammed[0] && (me.getY() > scene.o.getY() + DECK - 1.5 || me.isInWall());
		}, () -> false, () -> test.assertTrue(slammed[0] && !slammed[1] && !scene.lidOpen() && scene.act.leaves() && !scene.held, scene.state() + ", застрял " + slammed[1]));
	}

	/** Фаза 3: вылезает из люка и доходит до человека на мостике */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_4")
	public void climbsOutAndCatches(GameTestHelper test) {
		var scene = new Scene(test);
		scene.play(3, false, act -> {
		}, me -> {
			if (scene.act.now() == LurkAct.Step.WAIT && !scene.opened) {
				scene.opened = true;
				scene.lid(true);
				scene.stand(-5, -4);
			}
		}, () -> scene.act.holding(), () -> test.assertTrue(scene.act.holding(), scene.state()));
	}

	/** Тихая ночь на третьей фазе: показался и ушёл, не тронув */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_10")
	public void quietNight(GameTestHelper test) {
		var scene = new Scene(test);
		Memory.of(scene.level).provoke(scene.level, Evening.QUIET);
		scene.play(3, true, act -> act.patience(60), me -> {
		}, () -> false, () -> test.assertTrue(scene.act.leaves() && !scene.held && scene.guest.getHealth() == scene.guest.getMaxHealth(), scene.state()));
	}

	/** Свет зажгли во время погони: не схватил и ушёл */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_5")
	public void lightStopsTheChase(GameTestHelper test) {
		var scene = new Scene(test);
		boolean[] chased = {false};
		scene.play(3, true, act -> act.patience(60), me -> {
			if (scene.act.now() == LurkAct.Step.SHOW) {
				scene.stand(5, 0);      // вышел на другую сторону мостика
			}
			if (scene.act.now() == LurkAct.Step.CHASE && !chased[0]) {
				chased[0] = true;
				scene.light();
			}
		}, () -> false, () -> test.assertTrue(chased[0] && scene.act.leaves() && !scene.held && scene.guest.getHealth() == scene.guest.getMaxHealth(), scene.state()));
	}

	/** Залез на крышу, дождался, спустился в проём и ушёл: с вышки не падал, люк за собой прикрыл */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_6")
	public void waitsOnTheRoof(GameTestHelper test) {
		var scene = new Scene(test);
		scene.play(1, true, act -> {
			act.choose(LurkAct.Spot.ROOF);
			act.patience(100);
		}, me -> {
		}, () -> false, () -> test.assertTrue(scene.spot == LurkAct.Spot.ROOF && scene.waits.y > scene.o.getY() + DECK + 4.5 && scene.low > scene.o.getY() + DECK - 3.5
				&& scene.eyes > scene.o.getY() + DECK + 1 && !scene.lidOpen() && scene.act.leaves() && !scene.held, scene.state() + ", ждал в " + scene.waits));
	}

	/** Встал за угол кабины */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_7")
	public void waitsAroundTheCorner(GameTestHelper test) {
		var scene = new Scene(test);
		scene.play(1, true, act -> {
			act.choose(LurkAct.Spot.CORNER);
			act.patience(100);
		}, me -> {
		}, () -> false, () -> test.assertTrue(scene.spot == LurkAct.Spot.CORNER && Math.abs(scene.waits.x - scene.o.getX() - .5) > 4.4 && Math.abs(scene.waits.z - scene.o.getZ() - .5) > 4.4
				&& Math.abs(scene.waits.y - scene.o.getY() - DECK - 1) < .5 && scene.low > scene.o.getY() + DECK - 3.5 && scene.act.leaves() && !scene.held, scene.state() + ", ждал в " + scene.waits));
	}

	/** Свет, пока он на крыше: слез, постоял у окна и ушёл по лестнице */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_8")
	public void looksIntoTheLitWindow(GameTestHelper test) {
		var scene = new Scene(test);
		scene.play(3, true, act -> act.choose(LurkAct.Spot.ROOF), me -> {
			if (scene.act.now() == LurkAct.Step.WAIT && !scene.opened) {
				scene.opened = true;
				scene.light();
			}
		}, () -> false, () -> test.assertTrue(scene.window && scene.low > scene.o.getY() + DECK - 3.5 && scene.act.leaves() && !scene.held, scene.state()));
	}

	/** Вышел на мостик, пока он на крыше: спрыгивает и идёт на человека */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 3000, batch = "slaviki_lurk_9")
	public void dropsFromTheRoof(GameTestHelper test) {
		var scene = new Scene(test);
		scene.play(3, true, act -> act.choose(LurkAct.Spot.ROOF), me -> {
			if (scene.act.now() == LurkAct.Step.WAIT && !scene.opened) {
				scene.opened = true;
				scene.stand(-5, -2);
			}
		}, () -> scene.act.holding(), () -> test.assertTrue(scene.spot == LurkAct.Spot.ROOF && scene.act.holding() && scene.low > scene.o.getY() + DECK - .5, scene.state()));
	}
}
