package ru.slaviki.horror.intruder;

import ru.slaviki.horror.auka.Aukas;
import java.util.Set;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import ru.slaviki.horror.home.Sleep;
import ru.slaviki.horror.intruder.path.Exposure;
import ru.slaviki.horror.intruder.path.Reach;
import ru.slaviki.horror.intruder.path.Search;
import ru.slaviki.horror.intruder.path.Terrain;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Winter;
import ru.slaviki.horror.story.Finale;
import ru.slaviki.horror.gear.GearState;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.Towers;

/**
 * Решает, когда, кого и чем пугать. Монстр один на всех, поэтому и сцена одновременно одна.
 * Режиссёр знает всё, но телу говорит только «иди туда»: дальше Intruder живёт своими глазами и ушами.
 */
public final class Director {
	private static final Logger LOG = LogUtils.getLogger();
	/** Столько тиков дом считается знакомым, потом осматривает заново */
	private static final int FRESH = 20 * 60 * 5;
	private static Director current;

	private final ServerLevel level;
	private final RandomSource random = RandomSource.create();

	/** Для прогонов: одинаковое зерно - одинаковые решения */
	void seed(long seed) {
		random.setSeed(seed);
	}

	private final Map<UUID, House> houses = new HashMap<>();
	private final Map<UUID, Long> tried = new HashMap<>();
	private UUID scanFor;
	private House.Scan scan;
	private boolean scanAway;
	private static final int VISIT = 20 * 20;
	private final Map<UUID, Long> visited = new HashMap<>();
	private Intruder body;
	private boolean forced;
	private Act running;
	private boolean strong;
	/** Для дневника: когда вышел и почему сидит тихо */
	private long cameAt, saidAt;
	private String said = "";
	final Tempo tempo = new Tempo();
	private final Omens omens = new Omens();
	private float reaction;
	private long nextAt;
	/** Когда кончился отдых после прошлой сцены: чем дольше с тех пор пусто, тем реже он решает подождать ещё */
	private long dueAt;
	private long wakeAt;
	/** К кому обещано прийти этой ночью */
	private UUID wanted;
	private long wantedUntil;
	/** Эфир назвал имя вслух: этот визит обязан случиться той же ночью. Сбывается первой же сценой */
	private UUID promised;
	/** С какого тика у людей разом нет ни связи, ни камер; -1 - что-то работает */
	private long strandedAt = -1;
	/** Было и пропало: связь и камеры. Последнее из двух он сам не отнимает */
	private boolean deaf, blind;
	/** Вечер, в который кульминация уже была: вторую за ночь не устраивает */
	private long peakedOn = -1;
	/** Столько у них есть, чтобы завести генератор или сойтись вместе */
	private static final int GRACE = 20 * 60 * 6;
	/** Кого ждала засада, пока он был занят другим */
	private UUID ambushed;
	/** Прежняя смена держит его */
	private long heldUntil;

	private Director(ServerLevel level) {
		this.level = level;
		dueAt = nextAt = level.getGameTime() + 20 * (90 + random.nextInt(150));
	}

	static void init() {
		ru.slaviki.horror.api.Hiding.onEnter(Memory::entered);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> current = new Director(server.overworld()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			current = null;
			Omens.Later.clear();
			Habits.clear();
			Veils.reset();
			Accusation.reset();
			ru.slaviki.horror.api.Hiding.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(Director::tick);
		ru.slaviki.horror.story.Shift.SIGN.register((level, sign, about) -> {
			if (current != null && current.level == level) {
				current.heard(sign, about);
			}
		});
		// тело уносит труп с вещами, а само в мир не сохраняется
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (current != null && current.body() != null) {
				current.body.ejectPassengers();
				current.running.undo();
			}
		});
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && current != null) {
				Memory.of(current.level).struck(current.level, player, true);      // после любой смерти счёт начинается заново
			}
		});
		Finale.BEGIN.register((level, tomb) -> {
			current.pause(20 * (25 + current.random.nextInt(35)));
			if (current.body() != null) {
				current.running.leave(Intruder.RUN);
			}
		});
		Finale.FAIL.register((level, tomb) -> current.pause(20 * 60 * 20));
		Finale.DAWN.register((level, tomb) -> {
			Memory.of(level).banish(level);
			current.dismiss();
		});
	}

	public static Director of(MinecraftServer server) {
		return current;
	}

	static Director current() {
		return current;
	}

	private static void tick(MinecraftServer server) {
		if (current != null && server.tickRateManager().runsNormally()) {
			long since = System.nanoTime();
			current.tick();
			Budget.spent(Budget.Part.DIRECTOR, server.getTickCount(), since);
		}
	}

	/** Эфир прежней смены: кого он обещал навестить, где ждёт и когда ему мешают */
	private void heard(ru.slaviki.horror.story.Shift.Sign sign, UUID about) {
		Memory memory = Memory.of(level);
		if (memory.gone(level)) {
			return;
		}
		switch (sign) {
			case CALM -> memory.provoke(level, Evening.QUIET);
			case HUNT -> memory.provoke(level, Evening.HUNT);
			case EXPOSED -> memory.provoke(level, Evening.WATCH);
			case VISIT -> {
				memory.provoke(level, memory.phase(level) > 2 && random.nextBoolean() ? Evening.HUNT : Evening.HOUSE);
				promised = wanted = about;
				wantedUntil = level.getGameTime() + 13000;
			}
			case AMBUSH -> {
				ServerPlayer player = level.getServer().getPlayerList().getPlayer(about);
				if (player == null) {
					return;
				}
				if (body() != null) {
					// занят другим: засада не пропадает, а начнётся, как только он освободится
					wanted = about;
					wantedUntil = level.getGameTime() + 20 * 60 * 3;
					ambushed = about;
					return;
				}
				// ранним дням - промелькнул рядом, поздним - охота
				List<String> tricks = memory.phase(level) > 2 && !memory.peaceful(level) ? List.of(HuntAct.ID, DropAct.ID, PeekAct.ID) : memory.phase(level) > 0 ? List.of(PeekAct.ID, DashAct.ID) : List.of(DashAct.ID);
				for (String trick : tricks) {
					if (play(trick, player, false) == null) {
						return;
					}
				}
			}
			case HELP -> {
				heldUntil = level.getGameTime() + 20 * 75;
				if (body() != null && !running.holding()) {
					running.leave(Intruder.RUN);
				}
			}
		}
	}

	/** Упряжка прошла через луну. Целая - ночь тихая, сломанная - придёт сам. */
	public void sleigh(boolean broken) {
		Memory memory = Memory.of(level);
		if (!memory.gone(level)) {
			memory.provoke(level, !broken ? Evening.QUIET : memory.phase(level) > 2 ? Evening.HUNT : Evening.HOUSE);
		}
	}

	/** Позвали сами: открыли его подарок. Сегодня придёт именно к этому человеку. */
	public void invited(ServerPlayer by) {
		heard(ru.slaviki.horror.story.Shift.Sign.VISIT, by.getUUID());
	}

	/** Слух из леса: рядом с этим человеком что-то шумело. Тело узнаёт место с ошибкой, а без тела он просто охотнее придёт к нему. */
	public void rumor(ServerPlayer about, Vec3 at, double error) {
		if (body() != null) {
			body.senses().rumor(about, at, error);
		} else if (wanted == null || level.getGameTime() >= wantedUntil) {
			wanted = about.getUUID();
			wantedUntil = level.getGameTime() + 20 * 60 * 3;
		}
	}

	/** Ночь, когда пускали ракету, и сколько их уже было */
	private long flareDay = -1;
	private int flares;

	/** Ракета над лесом. Первая за ночь гонит его прочь, каждая следующая говорит ему, где вы. */
	public void flare(Vec3 at, ServerPlayer by) {
		long day = Night.day(level.getDayTime() - 12000), now = level.getGameTime();      // ночь не делится полуночью
		flares = day == flareDay ? flares + 1 : 1;
		flareDay = day;
		if (flares > 1) {
			rumor(by, by.position(), 6);
			wanted = by.getUUID();
			wantedUntil = now + 20 * 60 * 5;
			nextAt = Math.min(nextAt, now + 20 * 30);
			return;
		}
		if (body() != null && body.position().distanceTo(at) < 60) {
			running.dazzled();
		}
		nextAt = Math.max(nextAt, now + 20 * 60 * 3);
	}

	/** Для тестов: идёт ли он за этим человеком, и забыть про ракеты */
	boolean wants(ServerPlayer who) {
		return who.getUUID().equals(wanted) && level.getGameTime() < wantedUntil;
	}

	void quench() {
		flares = 0;
		peakedOn = -1;
		promised = null;
		wanted = null;
	}

	public void pause(int ticks) {
		dueAt = nextAt = level.getGameTime() + ticks;
	}

	private void tick() {
		long now = level.getGameTime();
		Memory memory = Memory.of(level);
		memory.pardonExile(level);
		if (now % Memory.SAMPLE == 0) {
			Winter.update(level);
			memory.sample(level);
			memory.cool(Memory.SAMPLE);
		}
		Habits.tick(level, memory);
		Flicker.tick(level, body(), running);
		Omens.Later.tick(level);
		Blinks.tick(level, body(), running);
		if (now % 20 == 5) {
			watchDowns(now);
		}
		if (now % 20 == 11) {
			Recorder.of(level).tick(level, body());
		}
		Accusation.tick(level.getServer());
		Crossed.tick(level);
		if (now % 4 == 0 && Ways.awake()) {
			Roadbook.of(level).watch(level);
		}
		scanHouses(memory, now);
		if (body == null && now < memory.hushUntil && !Finale.active(level)) return;
		sleepers(memory, now);
		if (body != null) {
			// участок перестал жить вместе с ним: сам он уже ничего не решит
			if (!body.isRemoved() && !level.isPositionEntityTicking(body.blockPosition())) {
				body.ejectPassengers();
				body.discard();
			}
			if (now % 10 == 0) {
				watchReaction(memory);
			}
			if (body.isRemoved()) {
				finish(memory, now);
			} else if (body.act() == null) {
				goOn(memory, now);
			}
			return;
		}
		if (now % 10 == 0) {
			watchReaction(memory);
		}
		if (now % 20 == 0) {
			strands(now);
			if (ambushed != null) {
				UUID who = ambushed;
				ambushed = null;
				if (now < wantedUntil) {
					heard(ru.slaviki.horror.story.Shift.Sign.AMBUSH, who);
				}
			}
			if (owes(now) && nextAt > now + 20 * 120) {
				nextAt = now + 20 * (50 + random.nextInt(70));      // отдых длиннее ночи, а обещано на эту
			}
			if (again(now)) {
				return;
			}
			cry(memory);
			sign(memory, now);
			hosts(memory);
		}
		if (body == null && now % 20 == 0 && now >= nextAt && now >= heldUntil) {
			choose(memory, now);
		}
	}

	/** Обещанный визит ещё не случился, уже темно, и идти есть к кому */
	private boolean owes(long now) {
		ServerPlayer who = promised == null || now >= wantedUntil ? null : level.getServer().getPlayerList().getPlayer(promised);
		return who != null && who.level() == level && Party.plays(who) && Night.daylight(level.getDayTime()) < .4f;
	}

	/** Следит, не остались ли люди разом без связи и без камер. Кто их не заводил, тот ничего и не лишался */
	private void strands(long now) {
		boolean tall = false, link = false, eyes = false, films = false;
		Towers towers = Towers.of(level);
		for (ServerPlayer player : level.players()) {
			Towers.Tower tower = towers.near(player.blockPosition(), Towers.LINK);
			tall |= tower != null;
			link |= tower != null && tower.talks();
		}
		for (GearState.Tablet tablet : GearState.of(level.getServer()).tablets()) {
			for (GearState.Cam cam : tablet.cams) {
				eyes |= cam.pos.dimension() == level.dimension();
				films |= cam.pos.dimension() == level.dimension() && cam.works(now);
			}
		}
		deaf = tall && !link;
		blind = eyes && !films;
		strandedAt = !tall && !eyes || link || films ? -1 : strandedAt < 0 ? now : strandedAt;
	}

	/** Для тестов: с какого тика люди без связи и камер */
	void strand(long since) {
		strandedAt = since;
	}

	/** Нельзя ли ему сейчас нападать: ночь без нападений, или у людей только что пропали и связь, и камеры */
	private boolean spares(Memory memory, long now) {
		return memory.peaceful(level) || strandedAt >= 0 && now - strandedAt < GRACE;
	}

	/** Вышка, где он сегодня уже встречал гостей */
	private long hosted = -1;

	/** В его вышке захлопнулась дверь: он идёт домой, когда бы это ни было */
	private void hosts(Memory memory) {
		if (memory.gone(level) || Finale.active(level)) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			var place = player.isSpectator() || !player.isAlive() ? null : ru.slaviki.horror.story.HisTower.place(level, player.blockPosition());
			if (place == null || !place.inside(player.blockPosition()) || !ru.slaviki.horror.story.HisTower.sprung(level, place)) {
				continue;
			}
			long key = place.room().asLong() * 31 + Night.day(level.getDayTime());
			if (key != hosted) {
				hosted = key;
				String problem = play(HostAct.ID, player, false);
				LOG.info("Хозяин вышки для {}: {}", player.getScoreboardName(), problem == null ? "идёт" : problem);
				return;
			}
		}
	}

	/** Знак между сценами: его самого нет, но он тут был */
	private void sign(Memory memory, long now) {
		if (now >= nextAt || now < heldUntil || memory.gone(level) || Finale.active(level) || Night.daylight(level.getDayTime()) > .5f || !tempo.sign(now)) {
			return;
		}
		List<ServerPlayer> people = Party.active(level);
		if (people.isEmpty()) {
			return;
		}
		ServerPlayer target = people.get(random.nextInt(people.size()));
		Omens.Kind kind = omens.give(Stage.of(level, target, home(target), false), tempo.near());
		LOG.info("Знак: {} для {}, отдых {}", kind, target.getScoreboardName(), tempo.shape());
	}

	/** Легли спать - ночь не всегда проходит спокойно: что-то будит, и дальше она идёт как обычно */
	private void sleepers(Memory memory, long now) {
		if (!Sleep.asleep(level)) {
			wakeAt = 0;
			return;
		}
		if (wakeAt == 0) {
			wakeAt = memory.phase(level) > 0 && random.nextInt(5) < (memory.evening(level) == Evening.HUNT ? 5 : 2) ? now + 40 + random.nextInt(160) : Long.MAX_VALUE;
		} else if (now >= wakeAt) {
			wakeAt = Long.MAX_VALUE;
			Sleep.wake(level, Component.translatable("hud.slavikihorror.woke." + random.nextInt(3)));
			nextAt = now + 60;
		}
	}

	/** Дома осматривает заранее и понемногу */
	private void scanHouses(Memory memory, long now) {
		if (scan != null) {
			if (scan.tick(150)) {
				if (lived(scan.result())) {
					houses.put(scanFor, scan.result());
				} else if (!scanAway) {
					houses.remove(scanFor);
				}
				scan = null;
			}
			return;
		}
		if (now % 40 != 7) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			// ночует не у себя - у друга, на вышке: его дом там, где он сейчас
			if (away(player) && now - visited.getOrDefault(player.getUUID(), -(long) VISIT) >= VISIT) {
				visited.put(player.getUUID(), now);
				tried.remove(player.getUUID());      // вернётся - свой дом осмотрит заново
				scanFor = player.getUUID();
				scanAway = true;
				scan = new House.Scan(level, stands(player));
				return;
			}
			House known = houses.get(player.getUUID());
			boolean here = known != null && Stage.holds(known, player);
			BlockPos home = here ? stands(player) : away(player) ? null : memory.home(player);
			if (home != null && now - tried.getOrDefault(player.getUUID(), -(long) FRESH) >= FRESH && level.isPositionEntityTicking(home)) {
				tried.put(player.getUUID(), now);
				scanFor = player.getUUID();
				scanAway = false;
				scan = new House.Scan(level, home);
				return;
			}
		}
	}

	/** Откуда осматривать дом: из шкафа изнутри дома не видно, поэтому от места перед дверцами */
	private static BlockPos stands(ServerPlayer player) {
		var spot = ru.slaviki.horror.api.Hiding.of(player);
		return spot == null ? player.blockPosition() : BlockPos.containing(spot.front());
	}

	/** Под крышей, но не в шахте */
	private boolean indoors(ServerPlayer player) {
		int above = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()) - player.getBlockY();
		return player.isAlive() && !player.isSpectator() && above > 0 && above <= 12;
	}

	/** Под крышей, которую он ещё не знает */
	private boolean away(ServerPlayer player) {
		House known = houses.get(player.getUUID());
		return indoors(player) && (known == null || !Stage.holds(known, player));
	}

	/** Без окон и дверей это не дом, а навес или пещера */
	private static boolean lived(House house) {
		return house != null && !house.openings.isEmpty();
	}

	private void choose(Memory memory, long now) {
		nextAt = now + 20 * (15 + random.nextInt(20));     // не сложилось - скоро посмотрит ещё раз
		boolean owes = owes(now);
		if (memory.gone(level)) {
			silent("его прогнали", now);
			return;
		}
		if (Finale.active(level)) {
			siege(Story.of(level).tomb());
			return;
		}
		if (Roadbook.of(level).fed(level)) {
			silent("его угостили, до утра не трогает", now);
			return;
		}
		if (owes && !reaches(level.getServer().getPlayerList().getPlayer(promised), now)) {
			owes = false;      // обещал, а тот в шахте: сейчас займётся остальными, обещание останется
		}
		ServerPlayer target = owes ? level.getServer().getPlayerList().getPlayer(promised) : target(memory, now, Set.of());
		if (owes) {
			because = "обещал прийти к нему";
		}
		if (target == null) {
			silent("все ещё напуганы или никого нет", now);
			return;
		}
		Stage stage = Stage.of(level, target, home(target), false);
		// к этому сейчас не с чем идти: смотрит на остальных, а не ждёт полминуты, чтобы снова наткнуться на него же
		Set<UUID> skip = new java.util.HashSet<>();
		while (!owes && !memory.returning(level) && (!reaches(target, now) || weights(memory, target, stage, now).isEmpty())) {
			skip.add(target.getUUID());
			ServerPlayer other = target(memory, now, skip);
			if (other == null) {
				if (!reaches(target, now)) {
					// все внизу, и дороги к ним нет: пока вас нет, он наверху, у вашего дома и у входа
					if (!chores(target, now)) {
						silent("все в шахте, хода туда нет", now);
					}
					return;
				}
				break;
			}
			target = other;
			stage = Stage.of(level, target, home(target), false);
		}
		if (memory.returning(level)) {
			// Т83: один тихий стук. Пока для него нет места, он ждёт.
			if (stage.inside() && stage.night() && play(KnockAct.ID, target, false) == null) {
				memory.back();
				return;
			}
			if (memory.late(level) < 20 * 60 * 2) {
				return;
			}
			// на вышке, в шахте и в лесу стучать некуда: ждать дома вечно он не станет
			memory.back();
			LOG.info("Вернулся без стука");
		}
		scheme(memory, target, stage);
		story(memory, target, stage);
		Map<Trick, Float> weights = weights(memory, target, stage, now);
		float sum = (float) weights.values().stream().mapToDouble(w -> w).sum();
		// чем дольше пусто, тем реже он решает подождать ещё
		if (weights.isEmpty() || !owes && random.nextFloat() * 1.6f * Math.clamp(1 - (now - dueAt) / 4800f, .2f, 1f) >= sum) {
			// решил не трогать людей - занят своим, далеко от них
			if (!memory.returning(level) && random.nextInt(3) == 0 && chores(target, now)) {
				return;
			}
			silent(weights.isEmpty() ? "нет подходящих трюков для " + target.getScoreboardName() + around(stage) : "решил подождать", now);
			return;
		}
		List<Plan> plans = plans(weights, sum, target, stage);
		StringBuilder tried = new StringBuilder();
		for (Plan plan : plans) {
			String id = plan.act.id;
			// рядом обманка: охота достаётся ей
			String problem = id.equals(HuntAct.ID) && play(DecoyAct.ID, target, false) == null ? null : stagePlan(plan.act, false);
			if (problem == null) {
				LOG.info("Почему: {} к {}, потому что {}; хочет {}; планов {}: {}{}", id, target.getScoreboardName(), because, memory.story.report(), plans.size(),
						plans.stream().map(Plan::toString).collect(java.util.stream.Collectors.joining(", ")), tried.isEmpty() ? "" : "; сорвалось" + tried);
				return;
			}
			tried.append(' ').append(id).append(" (").append(problem).append(')');      // сразу следующий, без паузы на раздумья
		}
		silent(plans.isEmpty() ? "ни одному плану нет места, цель " + target.getScoreboardName() : "планы сорвались:" + tried, now);
	}

	/** Насколько охотно он сейчас взялся бы за каждый трюк с этим человеком. Чего нельзя, того здесь нет */
	Map<Trick, Float> weights(Memory memory, ServerPlayer target, Stage stage, long now) {
		boolean road = stage.person().onRoad(target.blockPosition());
		Evening tonight = memory.evening(level);
		int people = Party.size(level);
		boolean bored = people > 2 && level.players().stream().allMatch(p -> now - memory.person(p).lastScene > 14400L);
		boolean promised = target.getUUID().equals(this.promised) && now < wantedUntil, spares = spares(memory, now) || peakedOn == Night.day(level.getDayTime());
		boolean hides = ru.slaviki.horror.api.Hiding.of(target) != null;
		// глава два: только в парке и не чаще двух за ночь. Число на двери сошлось - мимо этого дома он сегодня проходит
		Roadbook book = Roadbook.of(level);
		boolean chapter = stage.force() || book.opens(level, target), passes = !stage.force() && book.passes(level, target);
		Map<Trick, Float> weights = new java.util.LinkedHashMap<>();
		for (Trick trick : Trick.ALL) {
			String id = trick.id();
			if (Trick.chapter(id) && !chapter || passes && (Evening.attacks(id) || Evening.HOUSE.has(id))) {
				continue;
			}
			if (trick.phase() > stage.phase() || spares && Evening.attacks(id) || peakedOn == Night.day(level.getDayTime()) && Guise.wears(id)
					|| blind && id.equals(PowerAct.ID) || deaf && id.equals(SmashAct.ID)
					|| !stage.force() && StairsAct.tower(stage) && groundHouse(id)) {
				continue;
			}
			double weight = trick.weight().applyAsDouble(stage);
			if (weight <= 0) {
				continue;
			}
			long ago = now - stage.person().shown.getOrDefault(id, now - 72000L);
			weight *= (memory.scheme.repeats(target.getUUID(), id) ? 1 : Math.min(1, .1 + ago / 72000.)) * stage.person().promise(id, random) * stage.person().nerve(id, now);
			weight *= tonight.taste(id) * memory.scheme.pull(target.getUUID(), id, road, promised);
			weight *= memory.story.pull(id) * Intent.suits(stage.person().boldness, id);
			if ((id.equals("scarecrow") || id.equals("snow")) && now - memory.dollAt < 144000L || weight <= 0) {
				continue;
			}
			if ((id.equals("double") || id.equals("lure") || id.equals("mimic")) && Aukas.of(level).near(target.position(), 40)) {
				weight *= 1.5;
			}
			if (Guise.wears(id)) {
				weight *= Guise.due(memory, now, people);
			}
			weight *= tempo.pull(id);
			if (Trick.chapter(id)) {
				weight *= book.pull(level, target, id);
			}
			if (hides && Evening.attacks(id)) {
				weight *= .3;      // затаился и молчит: прийти прямо к шкафу значило бы подглядывать
			}
			if (bored) {
				weight *= Evening.divides(id) ? 3 : id.equals("hunt") ? .3 : 1;
			}
			weights.put(trick, (float) weight);
		}
		return weights;
	}

	/** Продуманная сцена: worth - насколько хороша, exits - из скольких сторон можно уйти незамеченным, 0..8 */
	private record Plan(Act act, double worth, int exits, boolean open) {
		@Override
		public String toString() {
			return String.format(java.util.Locale.ROOT, "%s %.2f (уйти %d/8%s)", act.id, worth, exits, open ? ", на виду" : "");
		}
	}

	private static final int PLANS = 4;

	/** Перед выходом прикидывает несколько сцен: где его увидят, как уйдёт, что если дверь закроют. Лучшая первой, с долей случая */
	private List<Plan> plans(Map<Trick, Float> weights, float sum, ServerPlayer target, Stage stage) {
		Map<Trick, Float> left = new java.util.LinkedHashMap<>(weights);
		List<Plan> plans = new ArrayList<>();
		for (int i = 0; i < PLANS + 2 && plans.size() < PLANS && !left.isEmpty(); i++) {
			float roll = random.nextFloat() * sum;
			Trick picked = null;
			for (Map.Entry<Trick, Float> entry : left.entrySet()) {
				picked = entry.getKey();
				roll -= entry.getValue();
				if (roll < 0) {
					break;
				}
			}
			float weight = left.remove(picked);
			sum = Math.max(.0001f, sum - weight);
			Act act = picked.plan().apply(stage);
			if (act != null) {
				plans.add(judge(act, weight, stage));
			}
		}
		plans.sort(java.util.Comparator.comparingDouble(plan -> -plan.worth));
		return plans;
	}

	private Plan judge(Act act, float weight, Stage stage) {
		Vec3 at = act.stage();
		int exits = 0;
		for (int i = 0; i < 8; i++) {
			double angle = Math.PI * i / 4;
			BlockPos column = BlockPos.containing(at.x + Math.cos(angle) * 14, at.y, at.z + Math.sin(angle) * 14);
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			Vec3 way = Vec3.atBottomCenterOf(feet);
			// уйти можно туда, где с места любого из людей его уже не видно
			if (Math.abs(way.y - at.y) < 7 && Sight.standable(level, feet) && Sight.nearest(level, way) > 6
					&& level.players().stream().filter(p -> !p.isSpectator() && p.distanceToSqr(way) < 64 * 64).noneMatch(p -> Sight.figure(level, p.getEyePosition(), way))) {
				exits++;
			}
		}
		boolean open = Sight.anyoneSees(level, at);
		House house = stage.house();
		// внутри дома важно, чтобы выходов было больше одного: дверь за ним могут закрыть
		boolean trap = house != null && house.contains(BlockPos.containing(at)) && house.openings.size() < 2;
		double quality = (.45 + .55 * Math.min(1, exits / 3.)) * (open ? .55 : 1) * (trap ? .5 : 1);
		return new Plan(act, Math.sqrt(weight) * quality * (.8 + .4 * random.nextDouble()), exits, open);
	}

	/** Почему выбран этот человек: для дневника */
	private String because = "";

	/** Решает, чего хочет сегодня. До первой сцены вечера и только один раз */
	private void story(Memory memory, ServerPlayer target, Stage stage) {
		if (memory.phase(level) < 1 || Night.daylight(level.getDayTime()) > .55f) {
			return;
		}
		Evening tonight = memory.evening(level);
		java.util.Set<String> known = Trick.ALL.stream().filter(t -> t.phase() <= stage.phase()).map(Trick::id).collect(java.util.stream.Collectors.toSet());
		List<ServerPlayer> people = Party.active(level);
		double apart = people.stream().filter(p -> people.stream().noneMatch(o -> o != p && o.distanceToSqr(p) < 24 * 24)).count() / (double) Math.max(1, people.size());
		House house = stage.house();
		if (memory.story.begin(Night.day(level.getDayTime()), new Intent.View(people.size(), house != null, house != null && house.glow(level) > 0, Habits.known(level, target), stage.outside(),
				tonight == Evening.QUIET || memory.calm(level), apart, known), random::nextDouble)) {
			LOG.info("Вечер, день {}: хочет {}. Ночь {}", Night.day(level.getDayTime()), memory.story.intent.wish, tonight);
		}
		memory.setDirty();
	}

	/** Обстановка одной строкой: без неё по дневнику не понять, почему ему нечем пугать */
	private String around(Stage stage) {
		return String.format(java.util.Locale.ROOT, " (фаза %d, свет %.2f, %s%s%s, дом %s, глубина %d, рядом друзей %d%s; уместны: %s)", stage.phase(), stage.light(), stage.inside() ? "в доме" : stage.outside() ? "снаружи" : "под крышей",
				StairsAct.tower(stage) ? ", вышка" : "", ru.slaviki.horror.api.Hiding.of(stage.target()) != null ? ", в укрытии" : "", stage.house() == null ? "нет" : stage.house().openings.size() + " проёмов", stage.depth(), stage.friends(12).size(),
				Crossed.is(stage.target()) ? ", вычеркнут" : "", Trick.ALL.stream().filter(t -> t.weight().applyAsDouble(stage) > 0).map(t -> t.id() + (t.phase() > stage.phase() ? "(рано)" : "")).collect(java.util.stream.Collectors.joining(" ")));
	}

	/** Почему сейчас ничего не происходит. Одно и то же повторяет не чаще раза в пять минут. */
	private void silent(String why, long now) {
		if (!why.equals(said) || now - saidAt > 20 * 60 * 5) {
			said = why;
			saidAt = now;
			LOG.info("Тихо: {}", why);
		}
	}

	/** Где тело и чем занято, одной строкой. null - его нет. */
	public static String trace() {
		if (current == null || current.body() == null || current.running == null) {
			return null;
		}
		Intruder body = current.body;
		Act act = current.running;
		return String.format(java.util.Locale.ROOT, "%s%s в %s, до %s %.0f бл.%s%s%s", act.id, act.leaves() ? " уходит" : "", body.blockPosition().toShortString(), act.target().getScoreboardName(),
				act.target().level() == body.level() ? body.distanceTo(act.target()) : -1, Sight.anyoneSees(current.level, body.position()) ? ", его видно" : "", body.mimic() == null ? "" : ", в чужом облике",
				body.getDeltaMovement().horizontalDistanceSqr() < 1e-5 ? ", стоит" : "");
	}

	/** Что он думает об этом человеке */
	public static String about(ServerPlayer player) {
		if (current == null) {
			return "";
		}
		Memory.Person person = Memory.of(current.level).person(player);
		return String.format(java.util.Locale.ROOT, "напряжение %.2f, %s, дом %s", person.tension,
				person.lastScene < 0 ? "сцен ещё не было" : "последняя сцена " + Math.max(0, current.level.getGameTime() - person.lastScene) / 1200 + " мин назад",
				current.home(player) == null ? "не найден" : "найден");
	}

	/** Замысел: следит за сроками и, когда прежний кончился, придумывает новый */
	private void scheme(Memory memory, ServerPlayer target, Stage stage) {
		Plot.Scheme scheme = memory.scheme;
		long day = Night.day(level.getDayTime());
		scheme.day(day, scheme.target != null && level.getServer().getPlayerList().getPlayer(scheme.target) != null);
		if (scheme.plot != null || memory.phase(level) < 1) {
			return;
		}
		java.util.Set<String> known = Trick.ALL.stream().filter(t -> t.phase() <= stage.phase()).map(Trick::id).collect(java.util.stream.Collectors.toSet());
		Memory.Person person = stage.person();
		if (scheme.begin(target.getUUID(), new Plot.View(Party.size(level), stage.house() != null, stage.house() != null && stage.house().glow(level) > 0, Trick.voice(stage),
				Habits.known(level, target) && Party.size(level) > 1, person.road(), memory.calm(level) || person.tension > .4f, person.paranoia, person.boldness, person.company, known), day, random)) {
			memory.setDirty();
		}
	}

	/** Последняя ночь: приходит снова и снова, но только к тем, кто держит плиту */
	private void siege(BlockPos tomb) {
		if (tomb == null) {
			return;
		}
		List<ServerPlayer> near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && !p.isCreative()
				&& Story.of(level).finale().counts(p) && p.position().distanceTo(tomb.getCenter()) < Finale.ZONE).toList();
		if (near.isEmpty()) {
			return;
		}
		ServerPlayer target = near.get(random.nextInt(near.size()));
		String trick = random.nextInt(4) == 0 ? PeekAct.ID : HuntAct.ID;
		if (play(trick, target, false) != null && !trick.equals(HuntAct.ID)) {
			play(HuntAct.ID, target, false);
		}
	}

	/** Т73: вдалеке ночью кричит животное. Тела там нет, это просто знак. */
	private void cry(Memory memory) {
		if (memory.phase(level) < 1 || Night.daylight(level.getDayTime()) > .1f || random.nextInt(60 * 22) != 0) {
			return;
		}
		List<ServerPlayer> outside = level.players().stream().filter(p -> !p.isSpectator() && p.isAlive()).toList();
		if (outside.isEmpty()) {
			return;
		}
		ServerPlayer near = outside.get(random.nextInt(outside.size()));
		double angle = random.nextDouble() * Math.PI * 2;
		Vec3 at = near.position().add(Math.cos(angle) * 44, 4, Math.sin(angle) * 44);
		var cries = List.of(SoundEvents.PIG_DEATH, SoundEvents.COW_HURT, SoundEvents.SHEEP_AMBIENT, SoundEvents.FOX_SCREECH, SoundEvents.WOLF_WHINE);
		level.playSound(null, at.x, at.y, at.z, cries.get(random.nextInt(cries.size())), SoundSource.AMBIENT, 3.4f, .72f + random.nextFloat() * .1f);
	}

	/** Как человек ведёт себя, пока его пугают: бежит, крутится, прыгает. По этому режиссёр учится. */
	private void watchReaction(Memory memory) {
		for (ServerPlayer player : level.players()) {
			float turn = memory.person(player).glance(player);
			if (running != null && player == running.target() && running.fear() > 0) {
				if (body() != null && body.distanceToSqr(player) < 30 * 30 && Sight.looks(player, body.eyes(), 40)) {
					Vec3 moves = player.getKnownMovement().multiply(1, 0, 1);
					if (moves.lengthSqr() > .003) {
						boolean closer = moves.normalize().dot(body.position().subtract(player.position()).multiply(1, 0, 1).normalize()) > .4;
						person(memory, player, closer);
					}
				}
				reaction += (player.isSprinting() ? .02f : 0) + (turn > 100 ? .05f : 0) + (player.getHealth() < player.getMaxHealth() ? .002f : 0);
			}
		}
	}

	/** Идёт на него или от него: за одну встречу портрет заметно сдвигается */
	private static void person(Memory memory, ServerPlayer player, boolean closer) {
		Memory.Person person = memory.person(player);
		person.boldness += ((closer ? 1 : 0) - person.boldness) * .04f;
	}

	/** Кого давно не трогали, кто спокоен и кто отошёл от своих */
	private ServerPlayer target(Memory memory, long now, Set<UUID> skip) {
		ServerPlayer best = null;
		double score = 0;
		float limit = Party.limit(Party.size(level), memory.phase(level));
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.isCreative() || !player.isAlive() || skip.contains(player.getUUID())) {
				continue;
			}
			Memory.Person person = memory.person(player);
			if (person.tension > limit) {
				continue;       // пусть отдышится
			}
			double apart = -1;
			for (ServerPlayer other : level.players()) {
				if (other != player && Party.plays(other)) {
					apart = apart < 0 ? other.distanceTo(player) : Math.min(apart, other.distanceTo(player));
				}
			}
			int depth = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()) - player.getBlockY();
			Reasons.Choice choice = Reasons.weigh(new Reasons.Look(apart, depth > 10 && !Stage.aloft(level, player.blockPosition()), level.getMaxLocalRawBrightness(player.blockPosition()) < 5, (now - person.lastScene) / 1200., person.tension, person.boldness, person.company,
					memory.scheme.on(player.getUUID()), player.getUUID().equals(wanted) && now < wantedUntil, Crossed.is(player)), memory.phase(level));
			double value = choice.value() * (.75 + random.nextDouble() * .5);
			if (value > score) {
				score = value;
				best = player;
				because = choice.why();
			}
		}
		return best;
	}

	public House home(ServerPlayer player) {
		return houses.get(player.getUUID());
	}

	public Intruder body() {
		return body != null && !body.isRemoved() ? body : null;
	}

	/** Осмотреть дом сразу, для команды и тестов */
	public House look(ServerPlayer player) {
		BlockPos home = Memory.of(level).home(player);
		House here = indoors(player) || home == null ? scan(stands(player)) : null;
		House found = lived(here) ? here : home == null ? null : scan(home);
		if (found != null) {
			houses.put(player.getUUID(), found);
		}
		return found;
	}

	private House scan(BlockPos from) {
		House.Scan now = new House.Scan(level, from);
		while (!now.tick(1000)) {
			// до конца
		}
		return now.result();
	}

	ServerLevel level() {
		return level;
	}

	/** Не занят, не изгнан, и прежняя смена его не держит: сюжет может начать своё */
	public boolean free() {
		return body() == null && level.getGameTime() >= heldUntil && !Memory.of(level).gone(level) && !Finale.active(level);
	}

	/** Выйти с готовой сценой сюжета. null - вышел */
	String start(Act act) {
		return body() != null ? "он уже здесь: " + running.id : stagePlan(act, false);
	}

	/** Трюки у стен, окон и дверей обычного дома: на высокой вышке у них нет дороги с земли */
	private static boolean groundHouse(String id) {
		return id.equals(ProwlAct.ID) || id.equals(KnockAct.ID) || id.equals(StareAct.ID) || id.equals(BurstAct.ID)
				|| id.equals(GuestAct.ID) || id.equals(DoorAct.ID) || id.equals(RimeAct.ID) || id.equals(MirrorAct.ID)
				|| id.equals(TallyAct.ID) || id.equals(EchoAct.ID) || id.equals(GarlandAct.ID) || id.equals(CarolAct.ID) || id.equals(ChalkAct.ID) || id.equals(WarmAct.ID);
	}

	/** null - вышел на сцену, иначе почему нет */
	public String play(String trick, ServerPlayer target, boolean force) {
		if (body() != null) {
			return "он уже здесь: " + running.id;
		}
		if (!force && !Finale.active(level) && level.getGameTime() < Memory.of(level).hushUntil) return "после встречи тихо";
		Trick known = Trick.of(trick);
		if (known == null) {
			return "нет такого трюка";
		}
		if (!force && !Finale.active(level) && Roadbook.of(level).fed(level)) {
			return "его угостили, до утра не трогает";
		}
		Stage stage = Stage.of(level, target, force ? look(target) : home(target), force);
		if (!force && StairsAct.tower(stage) && groundHouse(trick)) {
			return "для этого здесь нет места";
		}
		Act act = known.plan().apply(stage);
		return act == null ? "для этого здесь нет места" : stagePlan(act, force);
	}

	/** Выйти с готовой сценой. null - вышел */
	private String stagePlan(Act act, boolean force) {
		List<Vec3> own = act.entries();
		String problem = "неоткуда выйти незаметно";
		if (!force && !act.upstairs() && buried(act.target())) {
			own = mouths(act.target());
			if (own.isEmpty() && called(act.target(), level.getGameTime())) {
				own = burrows(act.target());
				if (!own.isEmpty()) {
					descended = level.getGameTime();
				}
			}
			if (own.isEmpty()) {
				return "в шахту нет хода с поверхности";
			}
		}
		for (Vec3 door : own.isEmpty() ? entries(act.stage()) : own) {
			problem = enter(act, door, force);
			if (problem == null) {
				return null;
			}
		}
		return problem;
	}

	/** Человек в шахте или в пещере. Замок и склеп - его дом, там он под землёй хозяин */
	private boolean buried(ServerPlayer player) {
		BlockPos at = player.blockPosition();
		return !Finale.active(level) && Stage.under(level, at) && !Stage.aloft(level, at)
				&& !ru.slaviki.horror.story.Sites.inside(level, at, ru.slaviki.horror.story.Sites.CASTLE) && !ru.slaviki.horror.story.Sites.inside(level, at, ru.slaviki.horror.story.Sites.CRYPT);
	}

	/** Своими делами занимается не чаще: тело одно, и пока он копает в лесу, пугать некому */
	private static final int CHORES = 20 * 60 * 12;
	private long choredAt = Long.MIN_VALUE / 2;

	private boolean chores(ServerPlayer target, long now) {
		if (now - choredAt < CHORES) {
			return false;
		}
		for (String trick : random.nextInt(3) == 0 ? List.of(ClosetAct.ID, ChoreAct.ID) : List.of(ChoreAct.ID)) {
			Trick one = Trick.of(trick);
			if (one.weight().applyAsDouble(Stage.of(level, target, home(target), false)) > 0 && play(trick, target, false) == null) {
				choredAt = now;
				return true;
			}
		}
		return false;
	}

	/** С какого тика человек под землёй. Нет записи - он наверху */
	private final Map<UUID, Long> downs = new HashMap<>();
	/** Последний ответ, есть ли к нему дорога, и когда спрашивали: поиск по пещере недёшев */
	private final Map<UUID, Long> asked = new HashMap<>();
	private final Map<UUID, Boolean> open = new HashMap<>();
	private long descended = Long.MIN_VALUE / 2;
	/** Столько сидеть внизу, чтобы он пошёл искать сам; столько отдыхает шахта после его прихода; столько помнит крик */
	private static final int LONG = 20 * 60 * 12, RARE = 20 * 60 * 15, HEARD = 20 * 60 * 3;

	/** Раз в секунду: кто спустился и кто вышел. Вышедшего после долгой шахты он уже ждёт */
	private void watchDowns(long now) {
		for (ServerPlayer player : level.players()) {
			UUID id = player.getUUID();
			if (player.isAlive() && !player.isSpectator() && buried(player)) {
				downs.putIfAbsent(id, now);
				continue;
			}
			Long since = downs.remove(id);
			if (since != null && now - since > 20 * 60 * 3 && player.isAlive() && !player.isSpectator() && Night.daylight(level.getDayTime()) < .5f && nextAt - now < 20 * 60 * 8) {
				wanted = id;
				wantedUntil = now + 20 * 60 * 4;
				nextAt = Math.min(nextAt, now + 20 * (12 + random.nextInt(25)));
				LOG.info("Ждал у выхода: {} просидел внизу {} мин", player.getScoreboardName(), (now - since) / 1200);
			}
		}
	}

	/** Своя база под землёй: до дома недалеко. Всё остальное - просто шахта или пещера, и там он у себя */
	static boolean homely(ServerLevel level, ServerPlayer player) {
		BlockPos home = Memory.of(level).home(player);
		return home != null && Math.hypot(home.getX() - player.getX(), home.getZ() - player.getZ()) < 56;
	}

	/** В чужую шахту приходит сам, с перерывом. К базе под землёй - только если там кричали или сидят очень долго, и реже */
	boolean called(ServerPlayer player, long now) {
		if (!homely(level, player)) {
			return now - descended > RARE / 2;
		}
		return now - descended > RARE && (now - Memory.of(level).person(player).loudAt < HEARD || now - downs.getOrDefault(player.getUUID(), now) > LONG);
	}

	/** Может ли он сейчас добраться до этого человека */
	boolean reaches(ServerPlayer player, long now) {
		if (player == null || !buried(player) || called(player, now)) {
			return player != null;
		}
		if (now - asked.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) > 20 * 20) {
			asked.put(player.getUUID(), now);
			open.put(player.getUUID(), !mouths(player).isEmpty());
		}
		return open.get(player.getUUID());
	}

	/** Дальний тёмный конец выработок: туда он добрался сам, пока никто не смотрел. Рядом с людьми и на свету не возникает */
	List<Vec3> burrows(ServerPlayer target) {
		List<Reach.Spot> spots = new ArrayList<>(Reach.around(level, target.blockPosition(), 64));
		net.minecraft.Util.shuffle(spots, random);
		List<Vec3> good = new ArrayList<>();
		int looks = 0;
		for (Reach.Spot spot : spots) {
			BlockPos feet = BlockPos.containing(spot.at());
			if (good.size() >= 4 || looks >= 120) {
				break;
			}
			if (spot.steps() < 26 || level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, feet) > 3 || !level.isPositionEntityTicking(feet) || !Sight.standable(level, feet)
					|| good.stream().anyMatch(d -> d.distanceTo(spot.at()) < 4)) {
				continue;
			}
			looks++;
			if (Sight.nearest(level, spot.at()) > 18 && !Sight.anyoneSees(level, spot.at())) {
				good.add(spot.at());
			}
		}
		return good;
	}

	/** Сколько шагов от человека до неба он готов пройти под землёй */
	private static final int DESCENT = 72;

	/**
	 * Входы в шахту: места под открытым небом, от которых до человека правда можно дойти ногами. Из камня в глубине он не появляется:
	 * закрыли вход дверью, засыпали или ушли глубоко - не придёт.
	 */
	List<Vec3> mouths(ServerPlayer target) {
		List<Reach.Spot> spots = new ArrayList<>(Reach.around(level, target.blockPosition(), DESCENT));
		net.minecraft.Util.shuffle(spots, random);
		List<Vec3> good = new ArrayList<>();
		int looks = 0;
		for (Reach.Spot spot : spots) {
			BlockPos feet = BlockPos.containing(spot.at());
			if (good.size() >= 4 || looks >= 120) {
				break;
			}
			if (spot.steps() < 14 || !level.canSeeSky(feet) || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ()) > feet.getY() + 1 || !level.isPositionEntityTicking(feet) || good.stream().anyMatch(d -> d.distanceTo(spot.at()) < 4)) {
				continue;
			}
			looks++;
			if (Sight.nearest(level, spot.at()) > 12 && !Sight.anyoneSees(level, spot.at())) {
				good.add(spot.at());
			}
		}
		return good;
	}

	/** Поставить тело в точку и начать трюк */
	String enter(Act act, Vec3 at, boolean force) {
		Intruder next = IntruderInit.TYPE.create(level);
		next.getRandom().setSeed(random.nextLong());
		next.moveTo(at.x, at.y, at.z, random.nextFloat() * 360, 0);
		next.finalizeSpawn(level, level.getCurrentDifficultyAt(next.blockPosition()), MobSpawnType.EVENT, null);
		next.setOnGround(true);     // иначе до первого тика дорогу не ищет
		act.begin(next);
		if (!next.go(act.stage(), Intruder.WALK)) {
			Search search = new Search(level, new Terrain(level), new Exposure(level, List.of()), Search.Style.RUSH,
					BlockPos.containing(at.x, at.y + .1, at.z),
					BlockPos.containing(act.stage().x, act.stage().y + .1, act.stage().z),
					1.5);
			if (!search.finish(3000) || search.route() == null || !search.route().arrives()) {
				return String.format(java.util.Locale.ROOT, "туда нет дороги (stage Y=%.0f, door Y=%.0f)", act.stage().y, at.y);
			}
		}
		if (!level.addFreshEntity(next)) {
			return String.format(java.util.Locale.ROOT, "туда нет дороги (stage Y=%.0f, door Y=%.0f)", act.stage().y, at.y);
		}
		body = next;
		running = act;
		strong = false;
		reaction = 0;
		forced = force;
		cameAt = level.getGameTime();
		LOG.info("Intruder: {} для {}, выходит из {}", act.id, act.target().getScoreboardName(), next.blockPosition().toShortString());
		return null;
	}

	/** Место, откуда выйти: далеко от всех, никто не видит, чанк живой */
	List<Vec3> entries(Vec3 stage) {
		List<Vec3> good = new ArrayList<>();
		BlockPos origin = BlockPos.containing(stage);
		int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin.getX(), origin.getZ());
		// под вышкой тоже крыша над головой, но сбоку светит небо: это не пещера, иначе он выходил прямо в комнате наверху
		if (!level.canSeeSky(origin) && surface - stage.y > 14 && level.getBrightness(net.minecraft.world.level.LightLayer.SKY, origin) < 4) {
			List<Reach.Spot> spots = new ArrayList<>(Reach.around(level, origin, 52));
			net.minecraft.Util.shuffle(spots, random);
			int looks = 0;
			for (Reach.Spot spot : spots) {
				if (good.size() >= 4 || looks >= 160) {
					break;
				}
				double dist = spot.at().distanceTo(stage);
				BlockPos feet = BlockPos.containing(spot.at());
				if (dist < 16 || dist > 44 || spot.at().y - stage.y > 10 || !level.isPositionEntityTicking(feet) || !Sight.standable(level, feet)) {
					continue;
				}
				if (good.stream().anyMatch(d -> d.distanceTo(spot.at()) < 4)) {
					continue;
				}
				looks++;
				if (!Sight.anyoneSees(level, spot.at())) {
					good.add(spot.at());
				}
			}
			return good;
		}
		for (int i = 0; i < 90 && good.size() < 4; i++) {
			double angle = random.nextDouble() * Math.PI * 2;
			double distance = 30 + random.nextDouble() * 26;
			BlockPos column = BlockPos.containing(stage.x + Math.cos(angle) * distance, stage.y, stage.z + Math.sin(angle) * distance);
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			Vec3 at = Vec3.atBottomCenterOf(feet);
			if (Math.abs(at.y - stage.y) < 16 && Sight.standable(level, feet) && Sight.nearest(level, at) > 28 && !Sight.anyoneSees(level, at)) {
				good.add(at);
			}
		}
		return good;
	}

	/** Сцена продолжается другим трюком: заманил - и охотится */
	private void goOn(Memory memory, long now) {
		String next = running.followUp();
		running.undo();
		strong |= running.peaked() || running.fear() >= .7f;
		record(memory, running, now);
		ServerPlayer target = running.prey();
		Trick trick = next == null ? null : Trick.of(next);
		boolean hunt = next != null && Evening.attacks(next) && spares(memory, now) && !forced && !Finale.active(level);
		Stage stage = Stage.of(level, target, home(target), forced);
		Act act = trick == null || hunt || target.isRemoved() || !target.isAlive() || target.level() != level || target.isSpectator()
				|| !forced && StairsAct.tower(stage) && groundHouse(next) ? null : trick.plan().apply(stage);
		if (act == null) {
			act = new AwayAct(level, target);
		}
		LOG.info("Intruder: {} переходит в {}{}", running.id, act.id, (running.ending().isEmpty() ? "" : ", итог: " + running.ending()) + (running.failed() ? ", сорвалось: " + running.why() : ""));
		running = act;
		reaction = 0;
		act.begin(body);
	}

	private void record(Memory memory, Act act, long now) {
		if (!act.failed() && act.target().getUUID().equals(wanted)) {
			promised = wanted = null;      // пришёл, к кому собирался: дальше выбирает как обычно
		}
		if (act.attack() || act.killed()) {
			memory.attacked(level, act.killed());
		}
		if (!forced) {
			memory.scheme.played(act.target().getUUID(), act.id, !act.failed() && !act.foiled() && act.fear() > 0, Night.day(level.getDayTime()));
			if (!act.failed()) {
				tempo.played(act.id);
				memory.story.played(act.id, act.fear() > 0 && !act.foiled());
				// попутчик, стоявший второй и третий раз, - та же сцена
				if (Trick.chapter(act.id) && !(act instanceof HitchAct hitch && hitch.turn() > 1)) {
					Roadbook.of(level).played(level);
				}
			}
			if (act.id.equals(ScarecrowAct.ID) || act.id.equals(SnowAct.ID)) {
				memory.dollAt = now;
			}
			memory.setDirty();
		}
		if (!forced && !act.failed() && act.fear() > 0) {
			memory.shown(act.target(), act.id, act.fear(), now);
			if (act.foiled()) {
				// отпор видели все, кто рядом: так же пугать он не станет никого из них
				for (ServerPlayer player : level.players()) {
					if (player == act.target() || body != null && player.distanceTo(body) < 24) {
						memory.person(player).foiled.put(act.id, now);
					}
				}
				memory.person(act.target()).learn(act.id, 0);
				LOG.info("Отпор: {} с {} не вышло, {}", act.id, act.target().getScoreboardName(), act.ending());
			} else {
				memory.person(act.target()).learn(act.id, Math.min(1, act.fear() * .6f + reaction));
			}
		} else if (!forced && !act.failed()) {
			memory.ignored(act.target(), act.id, now);
			memory.person(act.target()).learn(act.id, Math.min(.5f, reaction));
		}
	}

	private void finish(Memory memory, long now) {
		Act act = running;
		act.undo();
		Veils.forget(level, body);
		record(memory, act, now);      // пока тело ещё есть: отпор запомнят те, кто был рядом
		body = null;
		running = null;
		if (act.encore() > 0 && !Finale.active(level)) {
			encore = new Encore(act.id, act.target().getUUID(), now + act.encore(), now + act.encore() + 20 * 60 * 3, forced);
		}
		if (Finale.active(level)) {
			nextAt = now + 20 * (act.killed() ? 90 : 35 + random.nextInt(45));
			over(act, now);
			return;
		}
		if (strong || act.peaked() || act.fear() >= .7f) {
			peakedOn = Night.day(level.getDayTime());
			memory.hushUntil = nextAt = tempo.hush(now, now + 4800 + random.nextInt(3601));
			memory.setDirty();
			over(act, now);
			return;
		}
		if (act.failed() || act.fear() == 0) {
			nextAt = now + 20 * (40 + random.nextInt(80));
			over(act, now);
			return;
		}
		// отдых без расписания: обычно 3-14 минут, но иногда он возвращается почти сразу
		double minutes = random.nextInt(7) == 0 ? 1 + random.nextDouble() * .7 : 3 + Math.min(11, -Math.log(1 - random.nextDouble()) * 4);
		nextAt = now + (long) (minutes * 60 * 20 * Party.pause(Party.size(level)) * (1.2 - .2 * Math.min(2, memory.phase(level))) * (memory.evening(level) == Evening.HUNT ? .55 : 1)
				/ ru.slaviki.horror.hide.Ties.scale(level));
		nextAt = tempo.rest(now, nextAt, random);
		over(act, now);
	}

	private void over(Act act, long now) {
		dueAt = nextAt;
		LOG.info("Intruder: {} закончен для {} за {} с, страх {}, отклик {}{}{}, следующий раз не раньше чем через {} с", act.id, act.target().getScoreboardName(), (now - cameAt) / 20,
				String.format(java.util.Locale.ROOT, "%.2f", act.fear()), String.format(java.util.Locale.ROOT, "%.2f", reaction), act.killed() ? ", убил" : "",
				(act.ending().isEmpty() ? "" : ", итог: " + act.ending()) + (act.failed() ? ", сорвалось: " + act.why() : ""), Math.max(0, nextAt - now) / 20);
	}

	/** Сцена, которая должна повториться: попутчик встаёт у дороги снова */
	private record Encore(String trick, UUID who, long at, long until, boolean force) {
	}

	private Encore encore;

	/** Пора ли ему объявиться ещё раз. true - вышел */
	private boolean again(long now) {
		if (encore == null || now < encore.at) {
			return false;
		}
		ServerPlayer who = level.getServer().getPlayerList().getPlayer(encore.who);
		if (now > encore.until || who == null || !who.isAlive() || who.level() != level || Memory.of(level).gone(level) || Finale.active(level) || now < heldUntil) {
			encore = null;
			return false;
		}
		if (Trick.of(encore.trick).weight().applyAsDouble(Stage.of(level, who, home(who), encore.force)) <= 0 || play(encore.trick, who, encore.force) != null) {
			return false;
		}
		LOG.info("Снова: {} для {}", encore.trick, who.getScoreboardName());
		encore = null;
		return true;
	}

	/** Для тестов: ждёт ли повтора и не ждать больше */
	boolean expects(String trick) {
		return encore != null && encore.trick.equals(trick);
	}

	void hurry() {
		encore = encore == null ? null : new Encore(encore.trick, encore.who, level.getGameTime(), encore.until, encore.force);
	}

	void settle() {
		encore = null;
	}

	/** Прогнать со сцены */
	public void dismiss() {
		if (body() != null) {
			body.discard();
		}
	}

	public String report(ServerPlayer player) {
		Memory memory = Memory.of(level);
		Memory.Person person = memory.person(player);
		House house = home(player);
		return Roadbook.of(level).report(level) + "; " + String.format("фаза %d, ночь %s, хочет: %s, замысел на дни: %s, знает %.1f дн., напряжение %.2f, озирается %.2f, любопытство %.2f, выучил %d трюков, дом %s, следующий взгляд через %d с, сейчас: %s",
				memory.phase(level), memory.evening(level), memory.story.report(), memory.scheme.report(), memory.knowledge(level), person.tension, person.paranoia, person.curiosity, person.learned.size(),
				house == null ? "не найден" : house.openings.size() + " окон и дверей",
				Math.max(0, (nextAt - level.getGameTime()) / 20),
				body() == null ? "нет" : running.id + (running.leaves() ? ", уходит" : "") + " " + body.blockPosition().toShortString());
	}
}
