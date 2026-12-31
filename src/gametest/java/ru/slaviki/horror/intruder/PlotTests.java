package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;

/** Замыслы: прогон многих ночей без мира. Те же правила, что у режиссёра. */
public class PlotTests implements FabricGameTest {
	private static final UUID A = new UUID(1, 1), B = new UUID(2, 2);

	private static Set<String> known(int phase) {
		return Trick.ALL.stream().filter(t -> t.phase() <= phase).map(Trick::id).collect(Collectors.toSet());
	}

	private static Plot.View view(int people, int phase, boolean house, RandomSource random) {
		return new Plot.View(people, house, house, people > 1, people > 1, true, random.nextInt(4) == 0, random.nextFloat(), random.nextFloat(), random.nextFloat(), known(phase));
	}

	/** Не повёлся на уловку - она всё равно надоедает, но более свежей памяти не стирает */
	@GameTest(template = EMPTY_STRUCTURE)
	public void ignoredTrickFades(GameTestHelper test) {
		var level = test.getLevel();
		@SuppressWarnings("removal") var player = test.makeMockServerPlayerInLevel();
		Memory memory = new Memory(1);
		long now = 200000;
		memory.ignored(player, LureAct.ID, now);
		test.assertTrue(memory.person(player).shown.get(LureAct.ID) == now - 36000, "уловка не запомнилась");
		memory.person(player).shown.put(PeekAct.ID, now - 100);
		memory.ignored(player, PeekAct.ID, now);
		test.assertTrue(memory.person(player).shown.get(PeekAct.ID) == now - 100, "забыл, что показывался только что");
		level.getServer().getPlayerList().remove(player);
		test.succeed();
	}

	/** Двенадцать ночей на сотне посевов: замысел сменился хотя бы трижды и ни разу не повторился подряд */
	@GameTest(template = EMPTY_STRUCTURE)
	public void twelveNights(GameTestHelper test) {
		Map<Plot, Integer> ever = new HashMap<>();
		for (int seed = 0; seed < 200; seed++) {
			RandomSource random = RandomSource.create(seed);
			int people = 1 + seed % 5;
			Plot.Scheme scheme = new Plot.Scheme();
			List<Plot> line = new ArrayList<>();
			for (int day = 4; day < 16; day++) {
				int phase = day < 6 ? 1 : day < 10 ? 2 : 3;
				for (int scene = 0; scene < 6; scene++) {
					scheme.day(day, true);
					if (scheme.plot == null && scheme.begin(A, view(people, phase, seed % 3 > 0, random), day, random)) {
						line.add(scheme.plot);
						ever.merge(scheme.plot, 1, Integer::sum);
						test.assertTrue(people > 1 || scheme.plot != Plot.SPLIT && scheme.plot != Plot.SWAP, "один, а его разводят");
					}
					String trick = pick(scheme, known(phase), random);
					if (trick != null) {
						scheme.played(A, trick, random.nextInt(10) < 7, day);
					}
				}
			}
			test.assertTrue(line.size() >= 3, "посев " + seed + ": замыслов всего " + line);
			for (int i = 1; i < line.size(); i++) {
				test.assertTrue(line.get(i) != line.get(i - 1), "посев " + seed + ": дважды подряд " + line);
			}
		}
		test.assertTrue(ever.size() == Plot.values().length, "не все замыслы встречаются: " + ever);
		test.succeed();
	}

	private static String pick(Plot.Scheme scheme, Set<String> known, RandomSource random) {
		double sum = 0;
		Map<String, Double> weights = new HashMap<>();
		for (String trick : known) {
			double w = scheme.pull(A, trick, true);
			weights.put(trick, w);
			sum += w;
		}
		double roll = random.nextDouble() * sum;
		for (var e : weights.entrySet()) {
			roll -= e.getValue();
			if (roll < 0) {
				return e.getKey();
			}
		}
		return null;
	}

	/** Замысел вечера стоит только на настоящих трюках и переживает перезапуск */
	@GameTest(template = EMPTY_STRUCTURE)
	public void intentsAreReal(GameTestHelper test) {
		for (Intent intent : Intent.values()) {
			for (Set<String> beat : intent.beats) {
				beat.forEach(id -> test.assertTrue(Trick.of(id) != null, intent + ": нет трюка " + id));
			}
		}
		Intent.Story story = new Intent.Story();
		test.assertTrue(story.begin(6, new Intent.View(3, true, true, true, true, false, .5, known(3)), () -> .3), "ничего не захотел");
		story.played(story.intent.beats.getFirst().iterator().next(), true);
		Intent.Story again = new Intent.Story();
		again.load(story.save());
		test.assertTrue(again.report().equals(story.report()), again.report() + " вместо " + story.report());
		Memory memory = Memory.of(test.getLevel());
		var tag = memory.save(new net.minecraft.nbt.CompoundTag(), test.getLevel().registryAccess());
		test.assertTrue(tag.contains("story") && tag.contains("dollAt") && tag.contains("decoys"), "память не хранит замысел");
		test.succeed();
	}

	/** Сорван дважды подряд - запрещён этому человеку на шесть дней, но не другому. Всё переживает перезапуск. */
	@GameTest(template = EMPTY_STRUCTURE)
	public void foiledIsBanned(GameTestHelper test) {
		RandomSource random = RandomSource.create(5);
		Plot.View only = new Plot.View(1, true, false, false, false, false, false, 1, 0, 0, known(3));
		Plot.Scheme scheme = new Plot.Scheme();
		while (scheme.plot != Plot.WINDOW) {
			scheme = new Plot.Scheme();
			scheme.begin(A, only, 10, random);
		}
		scheme.played(A, KnockAct.ID, true, 10);
		scheme.played(B, KnockAct.ID, true, 10);
		scheme.played(A, HuntAct.ID, false, 10);
		test.assertTrue(scheme.step == 0 && scheme.done == 1 && scheme.missed == 0, "посчитан чужой трюк: " + scheme.report());
		Plot.Scheme again = new Plot.Scheme();
		scheme.spot = new net.minecraft.core.BlockPos(3, 70, -9);
		again.load(scheme.save());
		test.assertTrue(again.report().equals(scheme.report()), again.report() + " вместо " + scheme.report());
		again.played(A, KnockAct.ID, true, 11);
		test.assertTrue(again.step == 1 && again.pull(A, BurstAct.ID, false) > 1 && again.pull(A, KnockAct.ID, false) == 1, "ступень не сменилась");
		again.played(A, BurstAct.ID, false, 11);
		again.played(A, BurstAct.ID, false, 12);
		test.assertTrue(again.plot == null, "дважды сорванный живёт");
		Plot.Scheme later = new Plot.Scheme();
		later.load(again.save());
		Set<Plot> soon = new HashSet<>();
		for (int i = 0; i < 200; i++) {
			Plot.Scheme one = new Plot.Scheme();
			one.load(later.save());
			one.begin(A, only, 15, random);
			soon.add(one.plot);
		}
		test.assertTrue(!soon.contains(Plot.WINDOW), "запрещённый вернулся: " + soon);
		test.succeed();
	}

	/** Цели нет два дня - брошен; ночь тишины не даёт ни одного трюка и кончается сама */
	@GameTest(template = EMPTY_STRUCTURE)
	public void sleepsAndHushes(GameTestHelper test) {
		RandomSource random = RandomSource.create(9);
		Plot.Scheme scheme = new Plot.Scheme();
		Plot.View calm = new Plot.View(1, false, false, false, false, false, true, 0, 0, 0, known(1));
		scheme.begin(A, calm, 5, random);
		test.assertTrue(scheme.plot == Plot.HUSH && scheme.pull(A, PeekAct.ID, true) == 0 && scheme.pull(B, PeekAct.ID, true) == 1, "тишина не тиха");
		scheme.day(5, true);
		test.assertTrue(scheme.plot != null, "тишина кончилась в ту же ночь");
		scheme.day(6, true);
		test.assertTrue(scheme.plot == null, "тишина тянется");
		scheme.begin(A, new Plot.View(1, true, true, false, false, false, false, 1, 0, 0, known(3)), 7, random);
		scheme.day(8, false);
		test.assertTrue(scheme.plot != null, "брошен через день без цели");
		scheme.day(9, false);
		test.assertTrue(scheme.plot == null, "не брошен без цели");
		test.succeed();
	}

	/** Человек один на улице глухой ночью, фаза последняя: удобнее для охоты не бывает */
	private static Stage lonely(net.minecraft.server.level.ServerLevel level, net.minecraft.server.level.ServerPlayer player) {
		return new Stage(level, player, null, 4, 0, false, Memory.of(level).person(player));
	}

	private static net.minecraft.server.level.ServerPlayer walker(GameTestHelper test) {
		@SuppressWarnings("removal") var player = test.makeMockServerPlayerInLevel();
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		var at = test.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1));
		var top = test.getLevel().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		player.moveTo(top.getX() + .5, top.getY(), top.getZ() + .5);
		return player;
	}

	/** Двести тихих ночей в самой злой фазе: ни одного нападения, ни первым делом, ни продолжением. В ночь охоты они есть */
	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true, batch = "slaviki_plot_quiet")
	public void quietNightsAreQuiet(GameTestHelper test) {
		var level = test.getLevel();
		var director = Director.of(level.getServer());
		Memory memory = Memory.of(level);
		Evening before = memory.evening(level);
		var player = walker(test);
		director.quench();
		int attacks = 0, hunts = 0;
		for (int seed = 0; seed < 200; seed++) {
			director.seed(seed);
			memory.provoke(level, seed % 2 == 0 ? Evening.QUIET : Evening.WATCH);
			attacks += director.weights(memory, player, lonely(level, player), level.getGameTime()).keySet().stream().anyMatch(t -> Evening.attacks(t.id())) ? 1 : 0;
			memory.provoke(level, Evening.HUNT);
			hunts += director.weights(memory, player, lonely(level, player), level.getGameTime()).keySet().stream().anyMatch(t -> Evening.attacks(t.id())) ? 1 : 0;
		}
		// без связи и без камер разом: сначала даёт время, потом ждать перестаёт
		long now = level.getGameTime();
		director.strand(now - 20);
		boolean given = director.weights(memory, player, lonely(level, player), now).keySet().stream().noneMatch(t -> Evening.attacks(t.id()));
		director.strand(now - 20 * 60 * 7);
		boolean over = director.weights(memory, player, lonely(level, player), now).keySet().stream().anyMatch(t -> Evening.attacks(t.id()));
		director.strand(-1);
		memory.provoke(level, before);
		level.getServer().getPlayerList().remove(player);
		test.assertTrue(attacks == 0, "нападал в тихие ночи: " + attacks + " из 200");
		test.assertTrue(hunts == 200, "и в ночь охоты не нападает: " + hunts);
		test.assertTrue(given, "нападает сразу, как пропали и связь, и камеры");
		test.assertTrue(over, "без генератора и камер он не придёт никогда");
		test.succeed();
	}

	/** Эфир назвал имя, а замысел на эти дни - тишина против того же человека: визит важнее */
	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true, batch = "slaviki_plot_promise")
	public void promisedVisitBeatsHush(GameTestHelper test) {
		var level = test.getLevel();
		var director = Director.of(level.getServer());
		Memory memory = Memory.of(level);
		Evening before = memory.evening(level);
		var player = walker(test);
		director.quench();
		Plot plot = memory.scheme.plot;
		UUID target = memory.scheme.target;
		memory.scheme.plot = Plot.HUSH;
		memory.scheme.target = player.getUUID();
		boolean hushed = director.weights(memory, player, lonely(level, player), level.getGameTime()).isEmpty();
		director.invited(player);
		boolean comes = !director.weights(memory, player, lonely(level, player), level.getGameTime()).isEmpty();
		memory.scheme.plot = plot;
		memory.scheme.target = target;
		director.quench();
		memory.provoke(level, before);
		level.getServer().getPlayerList().remove(player);
		test.assertTrue(hushed, "ночь тишины не тиха");
		test.assertTrue(comes, "обещал прийти, а прийти не с чем");
		test.succeed();
	}

	/** После отпора трюк на этом человеке слабеет, к третьему дню возвращается, на другого это не действует, и всё это переживает запись */
	@GameTest(template = EMPTY_STRUCTURE)
	public void rebuffTeaches(GameTestHelper test) {
		Memory memory = new Memory(1);
		long now = 500000;
		memory.person(A).foiled.put(KnockAct.ID, now);
		var registries = test.getLevel().registryAccess();
		Memory back = Memory.load(memory.save(new net.minecraft.nbt.CompoundTag(), registries), registries);
		Memory.Person person = back.person(A);
		test.assertTrue(person.nerve(KnockAct.ID, now + 20) < .2f, "отпор ничему не научил");
		test.assertTrue(person.nerve(KnockAct.ID, now + 36000) > .5f && person.nerve(KnockAct.ID, now + 36000) < .7f, "не отходит понемногу");
		test.assertTrue(person.nerve(KnockAct.ID, now + 72000) == 1, "через три дня всё ещё боится");
		test.assertTrue(person.nerve(PeekAct.ID, now) == 1 && back.person(B).nerve(KnockAct.ID, now) == 1, "отвадили и от того, чему не учили");
		test.succeed();
	}

	/** Дорога, которой перестали ходить, за несколько дней стирается, и шкафы тоже. Раз в день, а не на каждый взгляд */
	@GameTest(template = EMPTY_STRUCTURE)
	public void habitsFade(GameTestHelper test) {
		Memory memory = new Memory(1);
		Memory.Person person = memory.person(A);
		for (int i = 0; i < 4; i++) {
			var next = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
			next.put(100L + i, 6);
			person.paths.put((long) i, next);
		}
		person.nooks = 4;
		memory.decoys = 2;
		memory.fade(10);
		test.assertTrue(person.road() && person.nooks == 4, "забыл в первый же день");
		memory.fade(11);
		memory.fade(11);
		test.assertTrue(person.road() && person.nooks >= 3, "забывает не раз в день");
		memory.fade(20);
		test.assertTrue(!person.road() && person.paths.isEmpty(), "дорогой не ходят девять дней, а он всё ждёт на ней");
		test.assertTrue(person.nooks == 0 && memory.decoys < 2, "шкафы и чучело помнит вечно");
		test.succeed();
	}
}
