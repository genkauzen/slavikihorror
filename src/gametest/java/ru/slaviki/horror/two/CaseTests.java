package ru.slaviki.horror.two;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.ServerLevelData;
import ru.slaviki.horror.frost.Frosts;
import ru.slaviki.horror.park.Place;

/** Дела 5-9 руками одного человека: каждое нажатие, каждый ответ, верный и неверный. Время мира двигает сам тест и возвращает */
@SuppressWarnings("removal")
public class CaseTests implements FabricGameTest {
	private static final String BATCH = "slaviki_cases";

	/** Один человек и своя глава */
	private static final class Walk {
		final GameTestHelper test;
		final ServerLevel level;
		final Chapter chapter;
		final ServerPlayer player;
		Run run;

		Walk(GameTestHelper test, Chapter chapter, ServerPlayer player) {
			this.test = test;
			this.level = test.getLevel();
			this.chapter = chapter;
			this.player = player;
		}

		Walk start(String id) {
			run = chapter.start(level, Missions.get(id));
			return this;
		}

		Scene scene() {
			return new Scene(level, chapter, run);
		}

		void time(int ticks) {
			((ServerLevelData) level.getLevelData()).setGameTime(level.getGameTime() + ticks);
		}

		void clock(int tick) {
			level.setDayTime(Math.floorDiv(level.getDayTime(), 24000L) * 24000 + tick);
		}

		void tick(int count) {
			for (int i = 0; i < count; i++) {
				time(1);
				chapter.tick(level.getServer());
			}
		}

		/** Ждать, пока не сбудется, но не дольше */
		void until(int most, BooleanSupplier done, String why) {
			for (int i = 0; i < most && !done.getAsBoolean(); i++) {
				tick(1);
			}
			test.assertTrue(done.getAsBoolean(), why + ": " + chapter.status());
		}

		void stand(BlockPos pos) {
			player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
		}

		BlockPos spot(String name) {
			BlockPos pos = run.mission.spots(scene(), run.step()).get(name);
			test.assertTrue(pos != null, "Нет точки " + name + ": " + chapter.status());
			return pos;
		}

		/** Подойти и держать ПКМ столько тиков */
		void hold(String name, int ticks) {
			BlockPos pos = spot(name);
			stand(pos);
			time(20);
			for (int i = 0; i <= ticks; i += 4) {
				if (!run.mission.spots(scene(), run.step()).containsValue(pos)) {
					return;
				}
				chapter.use(player, pos, Chapter.REACH);
				time(4);
			}
		}

		void tap(String name) {
			hold(name, 0);
		}

		void answer(int choice) {
			chapter.act(player, TwoNet.ANSWER, choice, "");
		}

		void at(String step) {
			test.assertTrue(!chapter.closed(run.mission.id) && run.step().equals(step), "Ждали шаг " + step + ", а идёт " + chapter.status());
		}

		void closed() {
			test.assertTrue(chapter.closed(run.mission.id), "Дело не закрылось: " + chapter.status());
		}
	}

	private static void walk(GameTestHelper test, String id, Consumer<Walk> what) {
		ServerLevel level = test.getLevel();
		Chapter before = Chapter.of(level.getServer()), mine = new Chapter();
		long time = level.getGameTime(), day = level.getDayTime();
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		level.getDataStorage().set(TwoInit.ID, mine);
		try {
			what.accept(new Walk(test, mine, player).start(id));
		} finally {
			level.getDataStorage().set(TwoInit.ID, before);
			((ServerLevelData) level.getLevelData()).setGameTime(time);
			level.setDayTime(day);
			level.getServer().getPlayerList().remove(player);
			Frosts.cancel(level.getServer());
			Holds.clear();
			ru.slaviki.horror.story.yule.Yule.of(level.getServer()).hush();
			var director = ru.slaviki.horror.intruder.Director.of(level.getServer());
			if (director != null) {
				director.dismiss();
			}
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void rollIsCalledAlone(GameTestHelper test) {
		walk(test, "roll", w -> {
			w.clock(6000);
			w.stand(Spots.mark(Place.YOLOCHKA, "camp_flag", "start"));
			w.tick(200);
			w.at("line");
			w.clock(12500);
			w.until(400, () -> !w.run.step().equals("line"), "Рупор никого не посчитал");
			w.tap("list");
			w.at("roll");
			w.hold("bunk0", 40);
			test.assertTrue(w.run.step().equals("roll"), "Койку вскрыли без переклички");
			w.tap("console");
			w.answer(8);
			w.tick(60);
			// перезапуск посреди ленты
			CompoundTag saved = w.chapter.save(new CompoundTag(), w.level.registryAccess());
			test.assertTrue(saved.getCompound("Main").getCompound("Here").getLong("all") > 0, "Лента не сохранилась");
			w.until(1600, () -> w.run.here.getLong("all") == 0, "Лента не кончилась");
			int[] beds = w.run.data.getIntArray("beds");
			int his = beds[w.run.data.getInt("his")];
			w.hold("bunk" + (his + 1) % 8, 40);
			w.at("roll");
			test.assertTrue(!w.run.here.getBoolean("heard"), "После ошибки надо звать заново");
			w.tap("console");
			w.answer(2);
			w.tick(60);
			his = w.run.data.getIntArray("beds")[w.run.data.getInt("his")];
			w.hold("bunk" + his, 40);
			w.at("mug");
			int warm = w.run.here.getInt("warm");
			w.hold("mug" + (warm + 1) % 24, 40);
			w.at("mug");
			w.hold("mug" + w.run.here.getInt("warm"), 40);
			w.at("sleep");
			w.tap("console");
			w.answer(1);
			test.assertTrue(w.run.here.getLong("good") == 0, "Девятого вызвали, а отбой всё равно объявлен");
			w.tap("console");
			w.answer(0);
			w.until(600, () -> w.chapter.closed("roll"), "Отбой не кончился");
			test.assertTrue(w.chapter.has("lure_speaker") && ru.slaviki.horror.ride.Unlocks.has(w.level.getServer(), "lure_speaker"), "Приманку не дали");
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void trainLeavesWithFortyTwo(GameTestHelper test) {
		walk(test, "train", w -> {
			w.tap("phone");
			w.answer(0);
			w.at("scheme");
			w.tap("scheme");
			w.answer(0);
			w.at("points");
			w.tick(1);
			int route = new int[]{0b1010, 0b1001, 0b0110, 0b0101}[w.run.data.getInt("route")];
			test.assertTrue(w.run.here.getInt("levers") == (route ^ 15), "В начале все стрелки должны стоять неверно");
			w.hold("switch0", 20);
			test.assertTrue(w.run.here.getInt("ice") == 15, "Примёрзший рычаг пошёл сразу");
			w.hold("switch0", 190);
			test.assertTrue(w.run.here.getInt("ice") == 14, "Не отогрелся");
			w.hold("switch0", 28);
			test.assertTrue(((w.run.here.getInt("levers") ^ route) & 1) == 0, "Рычаг не перевёлся");
			// ушли с поста: он переводит обратно и морозит
			w.stand(w.spot("phone"));
			w.tick(760);
			test.assertTrue(((w.run.here.getInt("levers") ^ route) & 1) == 1 && w.run.here.getInt("ice") == 15, "Без присмотра стрелка осталась на месте: " + w.chapter.status());
			w.tap("phone");
			w.answer(1);
			w.tap("book");
			w.answer(1);
			test.assertTrue(w.run.here.getBoolean("signed"), "Подпись Воробьёва не принята");
			for (int i = 0; i < 4; i++) {
				w.hold("switch" + i, 190);
				w.hold("switch" + i, 28);
				if (i == 1) {
					w.stand(w.spot("phone"));
					w.tick(1500);
					test.assertTrue(Integer.bitCount(w.run.here.getInt("levers") ^ route) == 2, "Запертую стрелку всё равно перевели");
				}
			}
			w.until(80, () -> w.run.step().equals("depart"), "Маршрут собран, а семафоры молчат");
			w.tap("lamp");
			w.answer(0);
			w.hold("lamp", 60);
			w.at("depart");
			w.answer(1);
			w.player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH));
			w.hold("lamp", 60);
			w.at("train");
			w.until(700, () -> w.run.step().equals("tunnel"), "Поезд не прошёл");
			w.hold("cap", 30);
			w.closed();
			test.assertTrue(w.chapter.has("rover"), "Вездехода нет");
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void censusFindsTheLivingOne(GameTestHelper test) {
		walk(test, "census", w -> {
			w.tap("pass");
			w.answer(2);
			w.at("gate");
			w.tap("pass");
			w.answer(1);
			w.answer(3);
			w.at("gate");
			w.tap("pass");
			w.answer(1);
			w.answer(0);
			w.at("power");
			for (int i = 0; i < 4; i++) {
				w.hold("breaker" + i, 24);
			}
			test.assertTrue(w.run.here.getInt("on") == 0, "Четвёртый рубильник не вышиб остальные");
			for (int i : new int[]{0, 2, 3}) {
				w.hold("breaker" + i, 24);
			}
			w.until(400, () -> w.run.step().equals("flats"), "Контакты не прикипели");
			test.assertTrue(w.chapter.has("city.0") && w.chapter.has("city.2") && !w.chapter.has("city.1"), "Не те районы: " + w.chapter.status());
			var right = java.util.Map.of("pair", 2, "widow", 1, "watch", 3, "twins", 2, "cat", 1, "crib", 2, "shift", 3, "guest", 4, "even", 0, "vera", 0);
			var all = w.run.mission.spots(w.scene(), "flats").keySet().stream().filter(one -> one.startsWith("cups.")).map(one -> one.substring(5)).toList();
			test.assertTrue(all.size() == 6 && all.contains("even") && all.contains("vera"), "Обход не тот: " + all);
			for (String home : all) {
				w.tap("cups." + home);
				w.tap("brush." + home);
				test.assertTrue(!w.run.mission.spots(w.scene(), "flats").containsKey("door." + home), "Число пишут, не осмотревшись");
				w.tap("coats." + home);
				w.tap("door." + home);
				w.answer(home.equals("twins") ? 1 : right.get(home));
				w.tick(3);
			}
			test.assertTrue(w.run.data.getInt("wrong") == 1, "Ошибка должна быть одна: " + w.run.data);
			w.until(60, () -> w.run.step().equals("door"), "Обход не закончился");
			w.tap("live");
			w.answer(0);
			w.hold("live", 50);
			test.assertTrue(w.run.here.getInt("talk") == 2, "Он не поверил дыханию");
			w.tap("live");
			w.answer(0);
			w.tap("live");
			w.answer(1);
			w.hold("live", 40);
			w.until(1400, () -> w.run.step().equals("total"), "Разговор оборвался");
			w.tap("book");
			w.answer(2);
			w.closed();
			test.assertTrue(w.chapter.has("total.2") && !w.chapter.has("miscounted"), "Итог не записан");
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void voiceIsCaughtAndGiven(GameTestHelper test) {
		walk(test, "voice", w -> {
			w.hold("amp0", 20);
			w.time(400);
			w.hold("amp1", 20);
			test.assertTrue(!w.run.here.getBoolean("amps"), "Шкафы включились порознь");
			w.hold("amp0", 20);
			w.hold("console", 44);
			w.at("lines");
			w.until(60, () -> w.run.data.contains("lines"), "Строк нет");
			CompoundTag lines = w.run.data.getCompound("lines");
			for (int i = 0; i < 12; i++) {
				test.assertTrue(!lines.getString("o" + i).contains("two.words") && lines.getString("o" + i).split(" ").length <= 9, "Плохая строка: " + lines.getString("o" + i));
			}
			for (int round = 0; round < 3; round++) {
				w.tap("console");
				w.tick(260);
				lines = w.run.data.getCompound("lines");
				int line = lines.getInt("line" + round), word = lines.getInt("word" + round), changed = 0;
				for (int i = 0; i < 4; i++) {
					changed += lines.getString("o" + (round * 4 + i)).equals(lines.getString("a" + (round * 4 + i))) ? 0 : 1;
				}
				test.assertTrue(changed == 1, "Испорчено строк: " + changed);
				w.tap("mic");
				w.tap("tape");
				w.answer(0);
				test.assertTrue(!w.run.here.contains("line." + w.player.getUUID()), "Ленту приняли за ответ");
				if (round == 0) {
					w.tap("mic");
					w.answer((line + 1) % 4);
					w.answer(0);
					test.assertTrue(w.run.here.getInt("round") == 0, "Приняли неверную строку");
					w.tap("console");
					w.tick(260);
					lines = w.run.data.getCompound("lines");
					line = lines.getInt("line0");
					word = lines.getInt("word0");
				}
				w.tap("mic");
				w.answer(line);
				w.answer(word);
			}
			w.at("choice");
			w.tap("tape");
			w.answer(1);
			w.at("choice");
			w.tap("mic");
			w.answer(0);
			w.hold("mic", 200);
			w.tick(40);
			w.at("choice");
			w.hold("mic", 260);
			w.closed();
			test.assertTrue(w.chapter.has("voice.given") && Chapter.mute(w.level.getServer(), w.player.getUUID()) && !Chapter.copies(w.level.getServer(), w.player.getUUID()), "Голос не отдан");
		});
	}

	/** Вкрутить все гирлянды по кругу и зажечь звезду */
	private static void tree(Walk w) {
		w.until(300, () -> w.run.step().equals("garlands"), "Тридцать первое не наступило");
		int[] ring = ru.slaviki.horror.two.cases.Midnight.RING;
		w.hold("garland" + ring[0], 30);
		w.hold("garland" + ring[4], 40);
		w.test.assertTrue(w.run.data.getInt("lit") == 1 << ring[0], "Загорелась гирлянда без соседа");
		for (int i = 1; i < ring.length; i++) {
			BlockPos was = Spots.mark(Place.ZARYANSK, "city_square", "garland" + ring[i - 1]), now = w.spot("garland" + ring[i]);
			w.test.assertTrue(was.closerThan(now, 10), "Соседи по кругу висят далеко: " + ring[i - 1] + " и " + ring[i]);
			w.hold("garland" + ring[i], 30);
		}
		w.at("star");
		w.hold("star", 40);
		w.at("hold");
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void midnightIsLostAndWon(GameTestHelper test) {
		walk(test, "midnight", w -> {
			w.chapter.gift("voice.kept");
			w.clock(1000);
			tree(w);
			w.clock(12600);
			w.stand(Spots.mark(Place.ZARYANSK, "city_square", "garland0"));
			w.tick(720);
			test.assertTrue(Integer.bitCount(w.run.data.getInt("lit")) == 7, "Без голоса он гасит каждые полминуты: " + w.chapter.status());
			// рубильник упал, никто не поднял
			w.until(2400, () -> w.run.step().equals("wait"), "Темнота ничего не значит");
			long day = w.run.data.getLong("day");
			test.assertTrue(day == ru.slaviki.horror.night.Night.day(w.level.getDayTime()) + 3 && !w.chapter.closed("midnight"), "Переиграть можно через три дня: " + w.run.data);
			w.tick(300);
			w.at("wait");
			w.chapter.ungift("voice.kept");
			w.chapter.gift("voice.given");
			w.chapter.gift("mute." + w.player.getUUID());
			w.level.setDayTime(w.level.getDayTime() + 24000L * 3);
			w.clock(1000);
			tree(w);
			w.clock(12600);
			w.stand(Spots.mark(Place.ZARYANSK, "city_square", "breaker"));
			w.until(2400, () -> w.run.here.getBoolean("cut"), "Рубильник не упал");
			w.hold("breaker", 30);
			test.assertTrue(!w.run.here.getBoolean("cut"), "Рубильник не поднялся");
			w.tick(200);
			w.at("hold");
			w.clock(17900);
			w.tick(25);
			w.at("book");
			w.tap("book");
			w.answer(2);
			w.answer(1);
			w.at("book");
			w.tap("book");
			w.answer(1);
			w.at("end");
			w.until(1000, () -> w.chapter.closed("midnight"), "Конец не кончился");
			test.assertTrue(w.chapter.has("end.voice") && !Chapter.mute(w.level.getServer(), w.player.getUUID()) && !Chapter.copies(w.level.getServer(), w.player.getUUID()), "Голос не вернулся: " + w.chapter.status());
			test.assertTrue(Chapter.free(w.level), "Он должен уйти на неделю");
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void crossingOutTheLivingBringsItBack(GameTestHelper test) {
		walk(test, "midnight", w -> {
			w.run.step = w.run.mission.steps.indexOf("book");
			w.tick(1);
			w.tap("book");
			w.answer(1);
			w.at("book");       // катушки нет
			w.tap("book");
			w.answer(2);
			w.answer(0);
			w.until(800, () -> w.run.step().equals("wait"), "После черты год не начался сначала");
			test.assertTrue(w.chapter.has("end.cross") && !Chapter.free(w.level), "Он победил, а не ушёл");
			w.run.step = w.run.mission.steps.indexOf("book");
			w.run.entered = false;
			w.stand(Spots.mark(Place.ZARYANSK, "city_council", "book"));
			w.until(2400, () -> w.run.step().equals("wait"), "Двенадцатый удар ничего не решил");
			w.run.step = w.run.mission.steps.indexOf("book");
			w.tap("book");
			w.answer(0);
			w.until(1000, () -> w.chapter.closed("midnight"), "Сторож не заступил");
			test.assertTrue(w.chapter.has("end.keeper") && !w.chapter.has("end.cross") && Chapter.free(w.level), "Не тот конец: " + w.chapter.status());
			Chapter again = Chapter.load(w.chapter.save(new CompoundTag(), w.level.registryAccess()), w.level.registryAccess());
			test.assertTrue(again.has("end.keeper"), "Конец не сохранился");
		});
	}

	/** Три секунды записи, потом сигнал: играет один раз и остывает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
	public void lurePlaysOnceAndCools(GameTestHelper test) {
		BlockPos pos = new BlockPos(1, 2, 1);
		test.setBlock(pos.below(), net.minecraft.world.level.block.Blocks.STONE);
		test.setBlock(pos, LureSpeaker.BLOCK);
		var reel = (LureSpeaker.Reel) test.getBlockEntity(pos);
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		test.assertTrue(!reel.play(test.getLevel(), player), "Заиграла пустая плёнка");
		reel.record(player);
		test.runAfterDelay(LureSpeaker.RECORD + 5, () -> {
			test.assertTrue(reel.full(), "Не записалось");
			test.setBlock(pos.north(), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK);
			test.assertTrue(test.getBlockState(pos).getValue(LureSpeaker.LIT), "От сигнала не заиграл");
			test.assertTrue(!reel.play(test.getLevel(), null), "Играет без перерыва");
			test.getLevel().getServer().getPlayerList().remove(player);
			test.succeed();
		});
	}

	/** Выделенный сервер: все вышли посреди конца, время ушло дальше последней отметки - дело всё равно закрывается */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void finaleSurvivesSkippedTicks(GameTestHelper test) {
		walk(test, "midnight", w -> {
			w.chapter.move(w.scene(), w.run.mission.steps.indexOf("end"));
			w.run.data.putInt("end", 0);
			w.tick(1);
			w.time(3000);
			w.tick(1);
			w.closed();
		});
	}

	/** Вентили докрутили после назначенной ночи: мороз переносится, а не засчитывается провалом */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void heatReordersPassedNight(GameTestHelper test) {
		walk(test, "heat", w -> {
			w.clock(1000);
			w.chapter.move(w.scene(), w.run.mission.steps.indexOf("night"));
			w.run.data.putLong("night", w.scene().day() - 1);
			w.tick(2);
			test.assertTrue(w.run.data.getLong("night") >= w.scene().day(), "Ночь осталась в прошлом: " + w.chapter.status());
			w.at("night");
		});
	}

	/** Части костюма пропали вместе с вышедшим другом: находятся у сцены */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void costumeSpares(GameTestHelper test) {
		walk(test, "costume", w -> {
			w.chapter.move(w.scene(), w.run.mission.steps.indexOf("dress"));
			w.hold("stage", 24);
			for (String name : new String[]{"santa_hat", "santa_coat", "beard"}) {
				test.assertTrue(w.player.getInventory().contains(one -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(one.getItem()).getPath().equals(name)), "Нет запасного: " + name);
			}
		});
	}
}
