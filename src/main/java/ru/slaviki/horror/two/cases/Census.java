package ru.slaviki.horror.two.cases;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.park.Stops;
import ru.slaviki.horror.signal.Signals;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.two.Chapter;
import ru.slaviki.horror.two.Links;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Props;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Дело 7. Перепись.
 * КПП Зарянска-6. Голос из будки спрашивает цель. «Домой» - и шлагбаум сам уходит вверх, слишком охотно.
 * На подстанции пять рубильников, тока хватает на три. Осветить площадь - останется два района с квартирами, зато будет чем зажечь ёлку.
 * Вера диктует адреса. В квартире смотрят не на хозяев, а на вещи: кружки, пальто, щётки, постель. Вещи спорят между собой: кружек пять,
 * а щёток четыре, вторая кружка перевёрнута, у мужского пальто зашиты карманы. Сколько людей жило на самом деле, решаете вы.
 * В одной квартире всего по четыре, новое, одного размера. Там не жил никто. Дверь за вами закроется, откроется и закроется ещё раз.
 * В другой одна кружка в чернилах, и на гвозде висит зимнее пальто. Это квартира Веры. Она спросит, на месте ли пальто.
 * Потом она скажет: в районе без тока горит окно. За забитой дверью мужчина лет шестидесяти. Он боится вас так же, как вы его:
 * «Дыхните в скважину». Потом ваша очередь спрашивать, и ответ есть на двенадцатой кассете. Это Женя Коль. Он слушает себя шестнадцатилетнего.
 * Мальчик в рации был не он: его голос забрали целиком сорок лет назад, поэтому он жив и поэтому молчит. А Вера Павловна умерла в девяносто первом.
 */
public final class Census extends Mission {
	private static final Place CITY = Place.ZARYANSK;
	private static final int MOST = 3, SETTLE = 300, LIVE = 2, LINE = 90;
	/** Середины районов: центр, северный, южный, школьный, заводской */
	private static final int[][] AREAS = {{0, 0}, {-65, -72}, {-50, 76}, {45, -76}, {45, 77}};

	/** Квартира: сколько людей, кружек, щёток; пальто: m - взрослое, k - детское, n - новое. any - годится и на одного меньше */
	private record Home(String id, int people, int cups, int brushes, String coats, boolean any) {
	}

	/** По две обычные на район, с первого по четвёртый, потом две особые */
	private static final List<Home> HOMES = List.of(new Home("pair", 2, 3, 2, "mm", false), new Home("widow", 1, 2, 1, "mm", false),
			new Home("watch", 3, 4, 3, "mkk", false), new Home("twins", 2, 2, 2, "m", false),
			new Home("cat", 1, 2, 1, "m", false), new Home("crib", 2, 2, 2, "mmk", false),
			new Home("shift", 3, 3, 3, "mmm", false), new Home("guest", 4, 5, 4, "mmkk", false),
			new Home("even", 0, 4, 4, "nnnn", false), new Home("vera", 1, 1, 1, "m", true));
	private static final int EVEN = 8, VERA = 9;
	private static final List<String> THINGS = List.of("cups", "coats", "brush", "bed");

	/** Разговор через дверь после кассеты: кто и что, реплика раз в LINE тиков */
	private static final List<String> TALK = List.of("tape1", "tape2", "live.voice1", "live.voice2", "vera1", "live.grave", "hush", "vera2", "vera3", "live.ask");

	public Census() {
		super("census", 7, "gate", "power", "flats", "door", "total");
	}

	// ---------- места ----------

	private static BlockPos power(String mark) {
		return Spots.mark(CITY, "city_power", mark);
	}

	private static BlockPos pass() {
		return Spots.mark(CITY, "city_gate", "pass");
	}

	private static BlockPos book() {
		return Spots.mark(CITY, "city_council", "book");
	}

	private static boolean panel(int area) {
		return area < 3;
	}

	/** Дом района: в нём и живут все, кого надо посчитать */
	private static Stops.Stop house(int area) {
		return switch (area) {
			case 1 -> Spots.stop(CITY, "city_panel", -78, -76);
			case 2 -> Spots.stop(CITY, "city_panel", -33, 75);
			case 3 -> Spots.stop(CITY, "city_house", 7, -75);
			default -> Spots.stop(CITY, "city_house", 9, 79);
		};
	}

	/** area - район, number - номер квартиры в доме, home - кто там жил */
	private record Flat(int area, int number, int home) {
		/** dx считается от лестницы наружу, поэтому одинаково для левой и правой квартиры */
		BlockPos at(int dx, int dy, int z) {
			int side = number % 2 == 0 ? -1 : 1;
			return Spots.local(house(area), side * dx, number / 2 * 4 + dy, z);
		}

		private int wide() {
			return panel(area) ? 16 : 12;
		}

		BlockPos door() {
			return at(3, 1, 4);
		}

		BlockPos thing(String name) {
			return switch (name) {
				case "cups" -> at(wide() - 2, 2, 4);
				case "coats" -> at(3, 2, 2);
				case "brush" -> at(wide() - 2, 1, 1);
				default -> at(wide() - 2, 1, -6);
			};
		}

		String key() {
			return HOMES.get(home).id;
		}
	}

	private static boolean on(Scene s, int area) {
		return (s.data().getInt("on") >> area & 1) != 0;
	}

	/** Обход: по две квартиры в каждом освещённом доме, слишком ровная в первом из них, Верина во втором */
	private static List<Flat> flats(Scene s) {
		List<Flat> all = new ArrayList<>();
		int lit = 0;
		for (int area = 1; area < 5; area++) {
			if (!on(s, area)) {
				continue;
			}
			all.add(new Flat(area, 0, area * 2 - 2));
			all.add(new Flat(area, panel(area) ? 3 : 1, area * 2 - 1));
			if (lit < 2) {
				all.add(new Flat(area, panel(area) ? 5 : 3, lit == 0 ? EVEN : VERA));
			}
			lit++;
		}
		return all;
	}

	/** Живой сидит там, где тока нет: в первом неосвещённом доме, за забитой дверью */
	private static Flat alive(Scene s) {
		for (int area = 1; area < 5; area++) {
			if (!on(s, area)) {
				return new Flat(area, LIVE, 0);
			}
		}
		return new Flat(4, LIVE, 0);
	}

	private static List<Flat> left(Scene s) {
		return flats(s).stream().filter(flat -> !s.here().contains("n." + flat.key())).toList();
	}

	// ---------- ход ----------

	@Override
	protected void enter(Scene s, String step) {
		switch (step) {
			case "gate" -> {
				s.radio(40, "vera", "census.call1");
				s.radio(150, "vera", "census.call2");
			}
			case "power" -> {
				s.radio(40, "vera", "census.power1");
				s.radio(150, "vera", "census.power2");
			}
			case "flats" -> {
				s.radio(40, "vera", "census.flats1");
				s.radio(150, "vera", "census.flats2");
			}
			case "door" -> {
				s.radio(60, "vera", "census.window1");
				s.radio(170, "vera", "census.window2");
			}
			case "total" -> s.radio(60, "vera", "census.total");
			default -> {
			}
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		switch (step) {
			case "power" -> {
				if (Integer.bitCount(s.get("on")) == MOST && s.now - s.here().getLong("set") > SETTLE) {
					s.data().putInt("on", s.get("on"));
					for (int i = 0; i < 5; i++) {
						if (on(s, i)) {
							s.chapter.gift("city." + i);
						}
					}
					s.next();
				}
			}
			case "flats" -> {
				if (s.every(40)) {
					flats(s).stream().filter(flat -> !s.near(flat.door(), 34).isEmpty()).forEach(flat -> dress(s, flat));
				}
				if (left(s).isEmpty() && s.every(20) && s.spent() > 60) {
					s.next();
				}
			}
			case "door" -> window(s);
			default -> {
			}
		}
	}

	/** Расставить вещи так, как их оставили. Блоки остаются, висящее пропадает вместе с загрузкой, поэтому проверяем каждый раз */
	private static void dress(Scene s, Flat flat) {
		BlockPos cups = flat.thing("cups"), basin = flat.thing("brush");
		if (!s.loaded(cups) || !s.loaded(flat.door())) {
			return;
		}
		String kind = "home." + flat.key();
		if (!Props.all(s.level, kind, basin, 20).isEmpty()) {
			return;
		}
		Home home = HOMES.get(flat.home);
		s.level.setBlock(cups, MugsBlock.of(home.cups, 0), Block.UPDATE_CLIENTS);
		BlockPos second = flat.at(flat.wide() - 4, 2, -6);
		if (s.level.getBlockState(second).getBlock() instanceof MugsBlock) {
			s.level.setBlock(second, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		Vec3 in = Vec3.atLowerCornerOf(flat.at(4, 0, 0).subtract(flat.at(3, 0, 0))), back = Vec3.atLowerCornerOf(flat.at(3, 0, 1).subtract(flat.at(3, 0, 0)));
		float out = Direction.getNearest(in.x, 0, in.z).toYRot();
		for (int i = 0; i < home.brushes; i++) {
			Vec3 at = basin.getBottomCenter().add(0, 1.18, 0).add(back.scale(-.28 + i * .18)).add(in.scale(i % 2 * .12));
			Props.item(s.level, kind, new ItemStack(TwoInit.BRUSH), at, out + 30 * i, .45f);
		}
		for (int i = 0; i < home.coats.length(); i++) {
			char coat = home.coats.charAt(i);
			Item item = coat == 'k' ? TwoInit.COAT_CHILD : coat == 'n' ? TwoInit.COAT_NEW : TwoInit.COAT;
			Vec3 at = flat.at(3, 1, 2).getBottomCenter().add(0, coat == 'k' ? .95 : 1.1, 0).add(in.scale(.56)).add(back.scale(-.75 + i * .55));
			Props.item(s.level, kind, new ItemStack(item), at, out, coat == 'k' ? .75f : 1.1f);
		}
	}

	private void window(Scene s) {
		Flat flat = alive(s);
		BlockPos glass = flat.at(8, 2, 10);
		if (s.every(6)) {
			for (ServerPlayer player : s.near(CITY, 60)) {
				s.level.sendParticles(player, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, glass.getX() + .5, glass.getY() + 1.4, glass.getZ() + .5, 1, .1, .1, .1, .008);
			}
		}
		if (s.every(40) && s.loaded(glass) && s.level.getBlockState(glass).isAir()) {
			s.level.setBlock(glass, Blocks.LIGHT.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		int line = s.get("line");
		if (line > 0 && s.now >= s.here().getLong("next") && !s.near(flat.door(), 14).isEmpty()) {
			if (line > TALK.size()) {
				s.next();
				return;
			}
			speak(s, flat.door(), TALK.get(line - 1));
			s.add("line");
			s.here().putLong("next", s.now + LINE);
		}
	}

	private static void speak(Scene s, BlockPos door, String line) {
		if (line.startsWith("live.")) {
			voice(s, door, line.substring(5));
		} else if (line.startsWith("vera")) {
			s.radio(0, "vera", "census.live." + line);
		} else if (line.startsWith("tape")) {
			s.sound(door, TwoInit.CHILD, .8f, .8f);
			s.hear(door, 14, "census.live." + line);
		} else {
			s.hear(door, 14, "census.live." + line);
			s.sound(door, StoryInit.STATIC, .5f, .8f);
		}
	}

	/** Говорит из-за двери: не рация, слышно только рядом */
	private static void voice(Scene s, BlockPos door, String line) {
		s.sound(door, SoundEvents.ARMOR_EQUIP_LEATHER.value(), .5f, .6f);
		s.hear(door, 14, "census.behind", Component.translatable("two.see.census.live." + line));
	}

	// ---------- рубильники ----------

	/** Лампы района: каждая принадлежит ближайшей середине. Щит подстанции светит сам по себе */
	private static List<BlockPos> lamps(int area) {
		BlockPos shield = power("breaker2");
		return Spots.all(CITY, "lamp").stream().filter(pos -> !pos.closerThan(shield, 16)).filter(pos -> {
			int best = 0;
			for (int i = 1; i < AREAS.length; i++) {
				if (far(pos, i) < far(pos, best)) {
					best = i;
				}
			}
			return best == area;
		}).sorted(Comparator.comparingDouble(pos -> pos.distSqr(shield))).toList();
	}

	private static double far(BlockPos pos, int area) {
		return Math.hypot(pos.getX() - CITY.x - AREAS[area][0], pos.getZ() - CITY.z - AREAS[area][1]);
	}

	/** Осветить или погасить район. Зовёт и финал */
	static void light(Scene s, int area, boolean lit) {
		int delay = 10;
		for (BlockPos pos : lamps(area)) {
			if (lit) {
				s.chapter.light(s.level, pos, s.now + (delay += 9));
			} else {
				Chapter.set(s.level, pos, false);
			}
		}
	}

	private static void handle(Scene s, int i, boolean down) {
		BlockPos pos = power("breaker" + i);
		if (ru.slaviki.horror.park.Atlas.live(s.level, pos)) {
			BlockState state = s.level.getBlockState(pos);
			if (state.getBlock() instanceof LeverBlock) {
				s.level.setBlock(pos, state.setValue(LeverBlock.POWERED, down), Block.UPDATE_CLIENTS);
			}
			Chapter.set(s.level, power("lamp" + i), down);
		}
	}

	private void breaker(Scene s, ServerPlayer player, int i, BlockPos pos) {
		if (!s.hold(player, id + "breaker" + i, 20)) {
			return;
		}
		int on = s.get("on") ^ 1 << i;
		if (Integer.bitCount(on) > MOST) {
			s.here().putInt("on", 0);
			s.sound(pos, StoryInit.BLOWN, 2, .8f);
			s.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, 50, 1.5, .8, .4, .2);
			for (int k = 0; k < 5; k++) {
				handle(s, k, false);
				light(s, k, false);
			}
			s.near(pos, 30).forEach(p -> s.tell(p, "census.blown"));
			if (s.dark() && s.once("dark")) {
				s.haunt(player, false, "stare", "follow", "peek");
			}
			return;
		}
		boolean lit = (on >> i & 1) != 0;
		s.here().putInt("on", on);
		s.here().putLong("set", s.now);
		s.sound(pos, TwoInit.LEVER, 1.2f, lit ? .9f : .7f);
		handle(s, i, lit);
		light(s, i, lit);
		s.hear(pos, 30, "census.area" + i + (lit ? "" : ".off"));
		if (Integer.bitCount(on) == MOST) {
			s.hear(pos, 30, "census.three");
		}
	}

	// ---------- руки ----------

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "gate" -> all.put("pass", pass());
			case "power" -> {
				for (int i = 0; i < 5; i++) {
					all.put("breaker" + i, power("breaker" + i));
				}
			}
			case "flats" -> {
				for (Flat flat : left(s)) {
					if (seen(s, flat) > 2) {
						all.put("door." + flat.key(), flat.door());
					}
					for (String thing : THINGS) {
						if (!s.here().getBoolean(thing + "." + flat.key())) {
							all.put(thing + "." + flat.key(), flat.thing(thing));
						}
					}
				}
			}
			case "door" -> {
				if (s.get("line") == 0) {
					all.put("live", alive(s).door());
				}
			}
			case "total" -> all.put("book", book());
			default -> {
			}
		}
		return all;
	}

	private static int seen(Scene s, Flat flat) {
		return (int) THINGS.stream().filter(thing -> s.here().getBoolean(thing + "." + flat.key())).count();
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (spot.startsWith("breaker")) {
			breaker(s, player, spot.charAt(7) - '0', pos);
			return true;
		}
		if (spot.equals("live")) {
			live(s, player, pos);
			return true;
		}
		if (!s.tap(player, id + spot)) {
			return true;
		}
		if (spot.equals("pass")) {
			s.sound(pos, StoryInit.SWITCH, 1, .8f);
			// закрыли бумагу с вопросом про людей - спросят то же самое, а не первое
			boolean heads = s.here().getBoolean("checks");
			s.ask(player, heads ? "heads" : "gate", heads ? 6 : 3, pos);
			return true;
		}
		if (spot.equals("book")) {
			s.sound(player, StoryInit.PAPER, 1, .8f);
			s.ask(player, "total", 4, pos, s.near(CITY, 40).size());
			return true;
		}
		int dot = spot.indexOf('.');
		String what = spot.substring(0, dot), key = spot.substring(dot + 1);
		if (what.equals("door")) {
			s.here().putString("asked." + player.getUUID(), key);
			s.ask(player, "count", 6, pos);
			return true;
		}
		s.here().putBoolean(spot, true);
		s.sound(pos, what.equals("cups") ? TwoInit.GLASSES : what.equals("brush") ? TwoInit.ICE : SoundEvents.ARMOR_EQUIP_LEATHER.value(), .7f, 1);
		s.clue(pos, "census." + key + "." + what);
		if (key.equals("vera") && what.equals("coats")) {
			s.radio(70, "vera", "census.coat1");
			s.radio(190, "vera", "census.coat2");
		}
		return true;
	}

	private void live(Scene s, ServerPlayer player, BlockPos pos) {
		switch (s.get("talk")) {
			case 0 -> {
				if (s.tap(player, id + "live")) {
					s.sound(pos, StoryInit.KNOCK, 1, 1);
					voice(s, pos, "none");
					s.ask(player, "live0", 3, pos);
				}
			}
			case 1 -> {
				if (s.hold(player, id + "live", 44)) {
					s.here().putInt("talk", 2);
					s.sound(pos, TwoInit.ICE, 1, 1.3f);
					s.level.sendParticles(ParticleTypes.CLOUD, pos.getX() + .5, pos.getY() + .9, pos.getZ() + .5, 8, .1, .1, .1, .01);
					voice(s, pos, "breathes");
				}
			}
			case 2 -> {
				if (s.tap(player, id + "live")) {
					s.ask(player, "live1", 4, pos);
				}
			}
			default -> {
				if (s.hold(player, id + "live", 30)) {
					s.sound(pos, StoryInit.TAPE, 1, 1);
					s.tell(player, "census.live.give");
					s.here().putInt("line", 1);
					s.here().putLong("next", s.now + 60);
				}
			}
		}
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		switch (step) {
			case "gate" -> gate(s, player, choice);
			case "flats" -> write(s, player, choice);
			case "door" -> {
				BlockPos door = alive(s).door();
				if (s.get("talk") == 0) {
					voice(s, door, "who" + choice);
					s.here().putInt("talk", 1);
				} else if (s.get("talk") == 2) {
					voice(s, door, "test" + choice);
					if (choice == 1) {
						s.here().putInt("talk", 3);
					}
				}
			}
			case "total" -> {
				s.sound(player, TwoInit.PENCIL, 1, 1);
				s.chapter.gift("total." + choice);
				s.radio(30, "vera", "census.total" + choice);
				if (choice == 0) {
					s.sound(book(), TwoInit.CROWD, 2, 1);
					s.clue(book(), "census.agreed");
				}
				s.leaf(player, "kol7");
				s.next();
			}
			default -> {
			}
		}
	}

	private static void gate(Scene s, ServerPlayer player, int choice) {
		if (!s.here().getBoolean("checks")) {
			s.hear(pass(), 24, "census.guard", Component.translatable("two.see.census.guard" + choice, player.getDisplayName()));
			if (choice == 0) {
				s.debt(Shift.Sign.VISIT);
				lift(s);
				s.next();
			} else if (choice == 1) {
				s.here().putBoolean("checks", true);
				s.ask(player, "heads", 6, pass());
			}
			return;
		}
		int people = s.near(pass(), 30).size(), said = choice + 1;
		s.hear(pass(), 24, "census.guard", Component.translatable("two.see.census." + (said == people ? "heads.right" : said == people + 1 ? "heads.more" : "heads.wrong")));
		s.here().putBoolean("checks", false);
		if (said == people + 1) {
			s.debt(Shift.Sign.VISIT);
		}
		if (said == people || said == people + 1) {
			lift(s);
			s.next();
		}
	}

	private static void lift(Scene s) {
		for (int z = -4; z <= 5; z++) {
			BlockPos pos = Spots.local(CITY, "city_gate", -3, 1, z);
			if (ru.slaviki.horror.park.Atlas.live(s.level, pos) && (s.level.getBlockState(pos).is(Blocks.RED_CONCRETE) || s.level.getBlockState(pos).is(Blocks.WHITE_CONCRETE))) {
				s.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		s.sound(Spots.mark(CITY, "city_gate", "barrier"), SoundEvents.CHAIN_PLACE, 2, .6f);
	}

	private void write(Scene s, ServerPlayer player, int number) {
		String key = s.here().getString("asked." + player.getUUID());
		Flat flat = left(s).stream().filter(one -> one.key().equals(key)).findFirst().orElse(null);
		if (flat == null || seen(s, flat) < 3) {
			return;
		}
		Home home = HOMES.get(flat.home);
		boolean right = number == home.people || home.any && number == home.people - 1;
		s.here().putInt("n." + key, number);
		s.sound(player, TwoInit.PENCIL, 1, 1);
		BlockPos door = flat.door();
		if (flat.home == VERA) {
			s.radio(40, "vera", right ? "census.vera" + number : "census.veramany");
		} else {
			s.radio(40, "vera", right ? "census.ok." + key : "census.no", number);
		}
		if (!right) {
			s.data().putInt("wrong", s.data().getInt("wrong") + 1);
			if (s.data().getInt("wrong") == 1) {
				s.debt(Shift.Sign.VISIT);
			}
		}
		if (flat.home == EVEN) {
			// до щелчка, ещё раз открыть и ещё раз закрыть
			s.later(60, scene -> scene.sound(door, SoundEvents.WOODEN_DOOR_CLOSE, 1.6f, .8f));
			s.later(90, scene -> scene.sound(door, SoundEvents.WOODEN_DOOR_OPEN, 1.6f, .8f));
			s.later(112, scene -> {
				scene.sound(door, SoundEvents.WOODEN_DOOR_CLOSE, 1.6f, .8f);
				scene.hear(door, 30, right ? "census.click" : "census.thanks");
			});
			if (!right) {
				s.debt(Shift.Sign.HUNT);
			}
		}
		int done = flats(s).size() - left(s).size();
		if (done == 3 || done == 6) {
			s.haunt(player, s.dark(), "windows", "knock", "closet", "prowl", "stare");
		}
	}

	// ---------- цель ----------

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return switch (step) {
			case "gate" -> pass();
			case "power" -> power("breaker2");
			case "flats" -> left(s).stream().map(Flat::door).min(Comparator.comparingDouble(pos -> reader == null ? 0 : pos.distSqr(reader.blockPosition()))).orElse(book());
			case "door" -> {
				// сначала только город: окно в темноте ищут глазами
				BlockPos door = alive(s).door();
				yield s.spent() > 20 * 120 || reader != null && Scene.flat(reader, door) < 40 ? door : new BlockPos(CITY.x, 64, CITY.z);
			}
			default -> book();
		};
	}

	@Override
	protected int[] count(Scene s, String step) {
		return switch (step) {
			case "power" -> new int[]{Integer.bitCount(s.get("on")), MOST};
			case "flats" -> new int[]{flats(s).size() - left(s).size(), flats(s).size()};
			default -> null;
		};
	}

	@Override
	protected void clean(Scene s) {
		for (Flat flat : flats(s)) {
			if (ru.slaviki.horror.park.Atlas.live(s.level, flat.door())) {
				Props.remove(s.level, "home." + flat.key(), flat.thing("brush"), 20);
			}
		}
		BlockPos glass = alive(s).at(8, 2, 10);
		if (ru.slaviki.horror.park.Atlas.live(s.level, glass) && s.level.getBlockState(glass).is(Blocks.LIGHT)) {
			s.level.removeBlock(glass, false);
		}
	}

	@Override
	protected void reward(Scene s) {
		s.chapter.gift("census");
		if (s.data().getInt("wrong") > 1) {
			s.chapter.gift("miscounted");
		}
		// перемотали командой: пусть хоть площадь светится
		if (s.data().getInt("on") == 0) {
			s.chapter.gift("city.0");
		}
		Links.unlock(s.level.getServer(), "taiga");
		BlockPos garage = Spots.mark(CITY, "city_garages", "start");
		Entity car = s.car("taiga", "taiga", garage, 180, false, 25);
		s.crew.forEach(p -> {
			s.give(p, Links.item("canister"));
			s.give(p, new ItemStack(Signals.FLARE, 3));
		});
		if (car != null) {
			s.crew.stream().findFirst().ifPresent(p -> s.give(p, Links.key(car)));
		}
		s.radio(120, "vera", "census.end1");
		s.radio(240, "vera", car == null ? "census.end3" : "census.end2");
	}
}
