package ru.slaviki.horror.two.cases;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.frost.Frosts;
import ru.slaviki.horror.frost.News;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Chapter;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Дело 4, «Тепло».
 * «Вершина» передаёт: к ночи минус пятьдесят восемь, ехать некуда, топите Кедровку. Мороз назначает само дело, поэтому он придёт точно.
 * Котельная. Пять лопат угля через весь зал (с полной лопатой идёшь медленно, вдвоём выходит цепочка), потом разжечь.
 * Манометр и четыре вентиля. Давление растёт само. Вентиль поддаётся, только пока стрелка в зелёном; кто крутит, манометра не видит,
 * поэтому второй кричит «давай!» и «бросай!». Упустили - срывает клапан, и последняя улица гаснет. Сбросить лишнее можно гудком, но гудок слышат все.
 * За каждый вентиль улица загорается дом за домом, и Вера называет их по рации.
 * Ночь. Снаружи смерть, внутри тепло. Вентиль начинает свистеть. Кто-то ходит под окнами. В пять минут первого рация просит:
 * «Кедровка, откройте. Нас сорок один, мы замёрзли». Можно открыть, дать гудок или спросить, сколько их. «Сорок два».
 * Открыли - топка гаснет, посёлок тоже, и всё надо растапливать заново, но уже не одним.
 * Под утро огонь садится: две лопаты, и только. Рассвет: кочегар тогда ушёл на свисток и не вернулся. Дайте гудок за него.
 * Девять домов, девять дымов. С этого утра Кедровка тёплая навсегда: её двери для него заперты, пока держит котёл.
 */
public final class Heat extends Mission {
	private static final Place HOME = Place.KEDROVKA;
	private static final String HALL = "ked_heat";
	private static final int LOADS = 5, LOW = 50, HIGH = 80, BURST = 112;
	private static final int ENOUGH = 180;

	public Heat() {
		super("heat", 4, "warning", "stoke", "valves", "night", "dawn");
	}

	private static BlockPos mark(String name) {
		return Spots.mark(HOME, HALL, name);
	}

	/** Дома четырёх улиц: чем дальше от котельной, тем позже вентиль */
	private static List<BlockPos> street(int valve) {
		List<BlockPos> lamps = Spots.all(HOME, "lamp").stream().sorted(Comparator.comparingDouble(pos -> pos.distSqr(mark("furnace")))).toList();
		int from = lamps.size() * valve / 4, to = lamps.size() * (valve + 1) / 4;
		return lamps.subList(from, to);
	}

	private static void lights(Scene s, int valve, boolean on) {
		int at = 0;
		for (BlockPos lamp : street(valve)) {
			if (on) {
				s.chapter.light(s.level, lamp, s.now + (at += 16));
			} else {
				Chapter.set(s.level, lamp, false);
			}
		}
	}

	private static void fire(Scene s, boolean lit) {
		BlockPos pos = mark("furnace");
		var state = s.level.getBlockState(pos);
		if (state.hasProperty(BlockStateProperties.LIT)) {
			s.level.setBlock(pos, state.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_ALL);
		}
		s.sound(pos, lit ? SoundEvents.FIRECHARGE_USE : SoundEvents.FIRE_EXTINGUISH, 1, .7f);
	}

	/** Назначить смертельный мороз на ближайшую ночь, до которой успеть можно */
	private static void order(Scene s) {
		long night = s.clock() < 5500 ? s.day() : s.day() + 1;
		s.data().putLong("night", night);
		Frosts.order(s.level.getServer(), night);
	}

	/** Ночь дела: пока топка горит, весь зал греет, а дверь для него заперта */
	public static boolean holds(ServerLevel level, BlockPos pos) {
		Chapter chapter = Chapter.of(level.getServer());
		return (chapter.at("heat", "night") || chapter.at("heat", "dawn")) && !chapter.marked("heat", "out") && pos.closerThan(mark("furnace"), 17);
	}

	@Override
	protected void enter(Scene s, String step) {
		switch (step) {
			case "warning" -> {
				order(s);
				News.topic("two.news.heat");
				s.radio(20, "peak", "heat.warn1");
				s.radio(110, "peak", "heat.warn2");
				s.radio(210, "vera", "heat.warn3");
			}
			case "valves" -> s.here().putInt("open", 0);
			case "night" -> {
				// вентили докрутили под конец назначенной ночи или после неё: пересидеть уже не успеть, мороз придёт снова
				long night = s.data().getLong("night");
				if (s.day() > night || s.day() == night && s.clock() > 19000) {
					order(s);
				}
				s.radio(40, "vera", "heat.night");
			}
			case "dawn" -> {
				s.radio(20, "peak", "heat.dawn1");
				s.radio(120, "vera", "heat.dawn2");
			}
			default -> {
			}
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		if (!step.equals("night") && !step.equals("dawn") && s.every(100) && s.day() > s.data().getLong("night")) {
			order(s);      // ночь прошла мимо котельной: мороз придёт снова
		}
		switch (step) {
			case "warning" -> {
				if (s.every(20) && !s.near(mark("furnace"), 9).isEmpty()) {
					s.next();
				}
			}
			case "stoke" -> sign(s);
			case "valves" -> {
				if (s.every(10) && !s.near(mark("gauge"), 30).isEmpty()) {
					pressure(s);
				}
			}
			case "night" -> night(s);
			default -> {
			}
		}
	}

	/** Полная лопата дымится угольной пылью: видно, кто несёт */
	private static void sign(Scene s) {
		if (s.every(10)) {
			for (ServerPlayer player : s.near(mark("furnace"), 24)) {
				if (s.here().getBoolean("load." + player.getUUID())) {
					s.level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 1, player.getZ(), 3, .2, .1, .2, .01);
				}
			}
		}
	}

	// ---------- вентили ----------

	private static boolean opened(Scene s, int valve) {
		return (s.get("open") >> valve & 1) != 0;
	}

	private void pressure(Scene s) {
		int open = Integer.bitCount(s.get("open")), now = s.get("bar") + 4 - open / 2;
		if (now >= BURST) {
			now = 30;
			s.sound(mark("gauge"), TwoInit.STEAM, 2, .8f);
			s.level.sendParticles(ParticleTypes.CLOUD, mark("gauge").getX() + .5, mark("gauge").getY(), mark("gauge").getZ() + 1.5, 60, 1.6, .6, .6, .05);
			Noise.make(s.level, mark("gauge").getCenter(), null, 70);
			int last = s.get("last") - 1;
			if (last >= 0 && opened(s, last)) {
				s.here().putInt("open", s.get("open") & ~(1 << last));
				lights(s, last, false);
				s.near(mark("gauge"), 16).forEach(p -> s.tell(p, "heat.burst"));
			}
		}
		s.here().putInt("bar", now);
		if (now > HIGH && s.every(20)) {
			s.sound(mark("gauge"), TwoInit.STEAM, .4f, 1.5f);
		}
		for (ServerPlayer player : s.near(mark("gauge"), 8)) {
			boolean busy = false;
			for (int i = 0; i < 4; i++) {
				busy |= s.holding(player, id + "valve" + i);
			}
			if (!busy) {
				int bars = Math.min(24, now / 5);
				ChatFormatting color = now < LOW ? ChatFormatting.GRAY : now <= HIGH ? ChatFormatting.GREEN : ChatFormatting.RED;
				player.displayClientMessage(Component.translatable("two.see.heat.gauge", now / 10 + "," + now % 10).append(Component.literal("  " + "|".repeat(bars)).withStyle(color))
						.append(Component.literal("|".repeat(24 - bars)).withStyle(ChatFormatting.DARK_GRAY)), true);
			}
		}
	}

	private void turn(Scene s, ServerPlayer player, int valve, BlockPos pos) {
		int bar = s.get("bar");
		if (bar < LOW || bar > HIGH) {
			s.tap(player, id + "wait");
			s.tell(player, bar < LOW ? "heat.weak" : "heat.strong");
			return;
		}
		if (player.getServer().getTickCount() % 10 < 4) {
			s.sound(pos, TwoInit.VALVE, .8f, .9f + valve * .06f);
		}
		if (!s.hold(player, id + "valve" + valve, 44)) {
			return;
		}
		s.here().putInt("open", s.get("open") | 1 << valve);
		s.here().putInt("last", valve + 1);
		s.here().putInt("bar", bar - 38);
		s.sound(pos, TwoInit.STEAM, .8f, 1.2f);
		lights(s, valve, true);
		s.radio(50, "vera", "heat.street" + valve);
		if (s.get("open") == 15) {
			s.next();
		}
	}

	// ---------- ночь ----------

	private void night(Scene s) {
		long night = s.data().getLong("night");
		BlockPos hall = mark("furnace");
		if (s.day() > night || s.day() == night && s.clock() >= 23000) {
			if (s.get("stay") < ENOUGH) {
				s.near(hall, 2000).forEach(p -> s.tell(p, "heat.left"));
				for (int i = 0; i < 4; i++) {
					lights(s, i, false);
				}
				fire(s, false);
				s.go("warning");
			} else {
				s.next();
			}
			return;
		}
		if (s.day() < night || s.clock() < 13000 || !s.every(20)) {
			return;
		}
		List<ServerPlayer> inside = s.near(hall, 15);
		if (inside.isEmpty()) {
			return;
		}
		s.add("stay");
		ServerPlayer one = inside.get(s.level.random.nextInt(inside.size()));
		int clock = s.clock();
		if (clock > 14200 && s.once("leak")) {
			s.here().putInt("leak", 1 + s.level.random.nextInt(4));
			s.here().putLong("leaks", s.now);
			s.near(hall, 20).forEach(p -> s.tell(p, "heat.leak"));
		}
		int leak = s.get("leak") - 1;
		if (leak >= 0) {
			BlockPos valve = mark("valve" + leak);
			s.sound(valve, TwoInit.STEAM, .9f, 1.7f);
			s.level.sendParticles(ParticleTypes.CLOUD, valve.getX() + .5, valve.getY() + .5, valve.getZ() + .7, 6, .1, .1, .1, .04);
			if (s.now - s.here().getLong("leaks") > 20 * 45 && s.once("dark")) {
				lights(s, leak, false);
				s.radio(0, "vera", "heat.streetout");
			}
		}
		if (clock > 15500 && s.once("walks")) {
			s.haunt(one, true, "prowl", "knock", "stare");
		}
		if (clock > 17400 && s.once("asks")) {
			s.sound(mark("start"), StoryInit.KNOCK, 1.6f, .8f);
			s.radio(20, "stranger", "heat.beg1");
			s.radio(110, "stranger", "heat.beg2");
			s.later(170, scene -> {
				ServerPlayer first = scene.nearest(hall, 15);
				if (first != null) {
					scene.ask(first, "beg", 3, first.blockPosition());
				}
			});
		}
		if (clock > 19600 && s.once("low")) {
			s.here().putInt("need", s.get("need") + 2);
			s.near(hall, 20).forEach(p -> s.tell(p, "heat.low"));
		}
		if (clock > 21400 && s.once("again")) {
			s.haunt(one, true, "roof", "knock", "prowl");
		}
		sign(s);
	}

	private void cold(Scene s) {
		fire(s, false);
		s.here().putInt("need", s.get("need") + 3);
		s.here().putBoolean("out", true);
		for (int i = 0; i < 4; i++) {
			lights(s, i, false);
		}
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("night")) {
			return;
		}
		if (choice == 2) {
			s.radio(30, "stranger", "heat.beg3");
			s.later(110, scene -> scene.ask(player, "beg", 2, player.blockPosition()));
		} else if (choice == 1) {
			whistle(s);
			s.radio(50, "stranger", "heat.beg4");
		} else {
			s.gust(mark("furnace"), 24);
			s.sound(mark("start"), SoundEvents.WOODEN_DOOR_OPEN, 1.5f, .6f);
			s.tracks(s.ground(mark("start").getX() - 14, mark("start").getZ()), mark("start"), Shape.BARE, 0);
			cold(s);
			s.clue(mark("furnace"), "heat.opened");
			s.haunt(player, true, "stare", "knock", "prowl");
			s.debt(Shift.Sign.VISIT);
		}
	}

	private static void whistle(Scene s) {
		s.sound(mark("whistle"), TwoInit.WHISTLE, 6, 1);
		s.level.sendParticles(ParticleTypes.CLOUD, mark("whistle").getX() + .5, mark("whistle").getY() + 1, mark("whistle").getZ() + .5, 30, .2, .5, .2, .1);
		Noise.make(s.level, mark("whistle").getCenter(), null, 100);
	}

	// ---------- руки ----------

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		boolean coal = step.equals("stoke") || step.equals("night") && s.get("need") > 0;
		if (coal) {
			all.put("coal", mark("coal"));
			all.put("furnace", mark("furnace"));
		}
		if (step.equals("valves")) {
			for (int i = 0; i < 4; i++) {
				if (!opened(s, i)) {
					all.put("valve" + i, mark("valve" + i));
				}
			}
		}
		if (step.equals("night") && s.get("leak") > 0) {
			all.put("valve" + (s.get("leak") - 1), mark("valve" + (s.get("leak") - 1)));
		}
		if (step.equals("valves") || step.equals("dawn")) {
			all.put("whistle", mark("whistle"));
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		String load = "load." + player.getUUID();
		switch (spot) {
			case "coal" -> {
				if (s.here().getBoolean(load)) {
					s.tell(player, "heat.full");
				} else if (s.hold(player, id + spot, 20)) {
					s.here().putBoolean(load, true);
					s.sound(pos, TwoInit.SHOVEL, 1, 1);
					player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 20, 1, false, false));
					s.tell(player, "heat.full");
				}
			}
			case "furnace" -> furnace(s, step, player, load, pos);
			case "whistle" -> {
				if (s.hold(player, id + spot, step.equals("dawn") ? 30 : 8)) {
					whistle(s);
					if (step.equals("dawn")) {
						s.leaf(player, "heat2");
						s.next();
					} else {
						s.here().putInt("bar", Math.max(0, s.get("bar") - 40));
						if (s.dark() && s.once("heard")) {
							s.haunt(player, false, "prowl", "stare", "knock");
						}
					}
				}
			}
			default -> {
				if (!spot.startsWith("valve")) {
					return false;
				}
				int valve = spot.charAt(5) - '0';
				if (step.equals("valves")) {
					turn(s, player, valve, pos);
				} else if (s.hold(player, id + "leak", 60)) {
					s.here().putInt("leak", 0);
					s.sound(pos, TwoInit.VALVE, 1, .7f);
					lights(s, valve, true);
					s.tell(player, "heat.fixed");
				}
			}
		}
		return true;
	}

	private void furnace(Scene s, String step, ServerPlayer player, String load, BlockPos pos) {
		boolean carries = s.here().getBoolean(load);
		if (carries) {
			s.here().putBoolean(load, false);
			player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
			s.sound(pos, StoryInit.COAL, 1, .9f);
			s.level.sendParticles(ParticleTypes.LAVA, pos.getX() + .5, pos.getY() + .5, pos.getZ() + 1.1, step.equals("night") ? 6 : 1, .2, .2, .1, 0);
		}
		if (step.equals("night")) {
			if (carries) {
				s.here().putInt("need", s.get("need") - 1);
				if (s.get("need") <= 0) {
					if (s.here().getBoolean("out")) {
						s.here().putBoolean("out", false);
						for (int i = 0; i < 4; i++) {
							lights(s, i, true);
						}
					}
					fire(s, true);
					s.tell(player, "heat.holds");
				}
			} else {
				s.tell(player, "heat.empty");
			}
			return;
		}
		if (carries) {
			s.add("coal");
		} else if (s.get("coal") < LOADS) {
			s.tell(player, "heat.empty");
		} else if (s.hold(player, id + "furnace", 40)) {
			fire(s, true);
			s.clue(pos, "heat.lit");
			s.leaf(player, "heat1");
			s.next();
		}
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return switch (step) {
			case "stoke" -> reader != null && !s.here().getBoolean("load." + reader.getUUID()) && s.get("coal") < LOADS ? mark("coal") : mark("furnace");
			case "valves" -> mark("gauge");
			case "dawn" -> mark("whistle");
			default -> mark("furnace");
		};
	}

	@Override
	protected int[] count(Scene s, String step) {
		return switch (step) {
			case "stoke" -> new int[]{Math.min(LOADS, s.get("coal")), LOADS};
			case "valves" -> new int[]{Integer.bitCount(s.get("open")), 4};
			default -> null;
		};
	}

	@Override
	protected void reward(Scene s) {
		s.chapter.haven(HOME, true);
		s.chapter.gift("kedrovka");
		s.crew.forEach(p -> s.give(p, item("slaviki_wear", "warm_suit")));
		ru.slaviki.horror.ride.Unlocks.open(s.level.getServer(), "warm_suit");
		ru.slaviki.horror.ride.Unlocks.open(s.level.getServer(), "stove");
		s.crew.stream().findFirst().ifPresent(p -> s.give(p, item("slaviki_frost", "stove")));
		s.radio(60, "vera", "heat.end1");
		s.radio(160, "vera", "heat.end2");
	}

	private static ItemStack item(String space, String name) {
		return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(space, name)));
	}
}
