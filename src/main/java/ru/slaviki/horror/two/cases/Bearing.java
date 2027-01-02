package ru.slaviki.horror.two.cases;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Дело 2, «Пеленг».
 * По дороге на Радиополе рация ловит кассету: Женя Коль, 16 лет, болтает сам с собой и задаёт вопросы. Ответишь в чат - кассета отвечает.
 * «Ты кто? Понял. Записал». Молчишь - «Правильно, с незнакомыми нельзя».
 * Дизельную заводят рукоятью: держать, не отпускать. Вдвоём вдвое быстрее. Поле загорается лампа за лампой.
 * Чаши. У подножия рукоять: ПКМ - вправо, с приседом - влево, на экране только угол. В аппаратной наушники: слышно только эфир, угла не видно.
 * Поэтому один крутит, другой кричит «правее, ещё, стой!». В эфире два сигнала. Громкий и чистый голос читает ваши фамилии.
 * Слабый - мерный стук, будто дворники по мокрому стеклу. Нужен слабый. Поймал - опустить рычаг пульта.
 * На второй чаше кто-то крутит рукоять обратно, стоит её отпустить. Возле неё никого.
 * Карта в журнале: две линии сходятся крестом на трассе. Есть и третья, её никто не ловил. Она упирается в того, кто смотрит на карту.
 * Ошибка (поймали голос): крест встаёт в пустом поле. Там столб с громкоговорителем, он дочитывает список и просит обернуться.
 * Конец: лента в аппаратной. Женя докладывает, что в колонне сорок один, потом пересчитывает, потом перестаёт.
 */
public final class Bearing extends Mission {
	private static final Place FIELD = Place.RADAR;
	private static final String[] DISHES = {"site_west", "site_east"}, CRANKS = {"crank0", "crank1"};
	/** Насколько голос в стороне от настоящего сигнала, градусы */
	private static final int[] LURE = {17, -14};
	private static final BlockPos WRONG = new BlockPos(1010, 64, 620);
	private static final double EXACT = 3;

	public Bearing() {
		super("bearing", 2, "tape", "diesel", "west", "east", "map", "field", "listen");
	}

	private static BlockPos crank(int n) {
		return Spots.mark(FIELD, DISHES[n], CRANKS[n]);
	}

	private static BlockPos console() {
		return Spots.mark(FIELD, "site_radio", "console");
	}

	private static BlockPos reel() {
		return Spots.mark(FIELD, "site_radio", "tape");
	}

	private static BlockPos diesel() {
		return Spots.local(FIELD, "site_diesel", -2, 2, 0);
	}

	/** Азимут на Колонну: первая чаша стоит здесь, вторая слушает через приёмник Вершины, поэтому линии сходятся */
	private static int truth(int n) {
		Place from = n == 0 ? FIELD : Place.VERSHINA;
		return (int) Math.round(Math.toDegrees(Math.atan2(Place.KONVOY.x - from.x, from.z - Place.KONVOY.z)) + 360) % 360;
	}

	private static double off(int angle, int want) {
		return Math.abs(Mth.wrapDegrees((float) (angle - want)));
	}

	@Override
	protected void enter(Scene s, String step) {
		if (step.equals("west") || step.equals("east")) {
			int n = step.equals("west") ? 0 : 1;
			s.here().putInt("angle", Math.floorMod(truth(n) + (n == 0 ? 74 : -61), 360));
			s.radio(20, "kolya", n == 0 ? "bearing.west" : "bearing.east");
		} else if (step.equals("listen")) {
			s.radio(30, "kolya", "bearing.reel");
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		switch (step) {
			case "tape" -> tape(s);
			case "west" -> ether(s, 0);
			case "east" -> ether(s, 1);
			case "field" -> field(s);
			case "listen" -> {
				if (s.here().getLong("end") > 0 && s.now > s.here().getLong("end")) {
					if (s.dark()) {
						s.haunt(s.nearest(reel(), 16), true, "stare", "prowl", "follow");
					}
					s.next();
				}
			}
			default -> {
			}
		}
	}

	private void tape(Scene s) {
		if (!s.every(20)) {
			return;
		}
		if (s.spent() > 100 && s.once("hello")) {
			s.radio(0, "kolya", "bearing.hello");
			s.radio(90, "kolya", "bearing.hello2");
		}
		if (!s.near(FIELD, 900).isEmpty() && s.once("who")) {
			s.radio(0, "kolya", "bearing.who");
			s.here().putLong("asks", s.now);
			s.later(20 * 18, scene -> {
				if (scene.step().equals("tape") && !scene.here().getBoolean("answered")) {
					scene.radio(0, "kolya", "bearing.silent");
				}
			});
		}
		if (!s.near(FIELD, 450).isEmpty() && s.once("mother")) {
			s.radio(0, "kolya", "bearing.mother");
			s.radio(110, "kolya", "bearing.mother2");
		}
		if (!s.near(diesel(), 12).isEmpty()) {
			s.next();
		}
	}

	@Override
	protected void chat(Scene s, String step, ServerPlayer player, String text) {
		long asks = s.here().getLong("asks");
		if (step.equals("tape") && asks > 0 && s.now - asks < 20 * 18 && s.once("answer")) {
			s.here().putBoolean("answered", true);
			String said = text.length() > 24 ? text.substring(0, 24) + "..." : text;
			s.radio(50, "kolya", "bearing.answer", said);
			s.radio(130, "kolya", "bearing.answer2");
		}
	}

	/** Крутят, слушают. Угол видит только тот, кто у рукояти, эфир - только тот, кто у пульта; одиночке сигнал приходит в рацию */
	private void ether(Scene s, int n) {
		if (!s.every(5)) {
			return;
		}
		int angle = s.get("angle"), want = truth(n), lure = want + LURE[n];
		if (n == 1 && s.every(20) && s.now - s.here().getLong("turned") > 30 && off(angle, lure) > 1 && s.near(FIELD, 0).size() > 1) {
			// одному стопор вместо вторых рук: от рукояти до пульта полсотни блоков
			// рукоять сама ползёт туда, где голос
			angle = Math.floorMod(angle + (Mth.wrapDegrees((float) (lure - angle)) > 0 ? 1 : -1), 360);
			s.here().putInt("angle", angle);
			s.sound(crank(n), TwoInit.DISH, .7f, .6f);
			if (s.once("itself")) {
				s.near(crank(n), 20).forEach(p -> s.tell(p, "bearing.itself"));
			}
		}
		if (!s.every(10)) {
			return;
		}
		boolean alone = s.alone(console(), 70);
		double knock = Math.max(0, 1 - off(angle, want) / 20), voice = Math.max(0, 1 - off(angle, lure) / 11);
		for (ServerPlayer player : s.near(console(), alone ? 70 : 4)) {
			if (Math.abs(player.getY() - console().getY()) > 20) {
				continue;
			}
			int bars = (int) Math.round(Math.max(knock, voice) * 12);
			Component noise = Component.translatable(voice > knock && voice > .3 ? "two.see.bearing.voice" : knock > .3 ? "two.see.bearing.knock" : "two.see.bearing.noise");
			if (!alone || !s.holding(player, id + CRANKS[n])) {
				player.displayClientMessage(Component.literal("|".repeat(bars) + ".".repeat(12 - bars) + " ").append(noise), true);
			}
			if (s.every(20)) {
				s.sound(player, StoryInit.HISS, (float) (.5 * (1 - Math.max(knock, voice)) + .06), 1);
			}
			if (knock > .15 && knock >= voice && s.every(knock > .8 ? 20 : 30)) {
				s.sound(player, TwoInit.WIPERS, (float) knock * .8f, 1);
			} else if (voice > .3 && s.every(40)) {
				s.sound(player, StoryInit.SHIFT, (float) voice, .8f);
				s.ownVoice(player);
			}
		}
	}

	private void catching(Scene s, int n, ServerPlayer player) {
		int angle = s.get("angle"), want = truth(n);
		boolean right = off(angle, want) <= EXACT, wrong = !right && off(angle, want + LURE[n]) <= 5;
		if (!right && !wrong) {
			s.tell(player, "bearing.empty");
			s.sound(console(), StoryInit.STATIC, 1, 1);
			return;
		}
		if (wrong) {
			s.data().putBoolean("lured", true);
			s.debt(Shift.Sign.HUNT);
		}
		Place from = n == 0 ? FIELD : Place.VERSHINA;
		BlockPos to = s.data().getBoolean("lured") ? WRONG : new BlockPos(Place.KONVOY.x, 64, Place.KONVOY.z);
		double reach = 1.12;
		s.chapter.line(from.x, from.z, (int) (from.x + (to.getX() - from.x) * reach), (int) (from.z + (to.getZ() - from.z) * reach));
		s.sound(console(), StoryInit.TUMBLER, 1, 1);
		s.clue(console(), wrong ? "bearing.lured" : n == 0 ? "bearing.caught0" : "bearing.caught1");
		s.next();
	}

	/** Пустое поле, столб, громкоговоритель */
	private void field(Scene s) {
		BlockPos foot = s.data().contains("pole") ? BlockPos.of(s.data().getLong("pole")) : WRONG;
		if (!s.every(10)) {
			return;
		}
		if (!s.data().contains("pole") && s.loaded(WRONG)) {
			foot = s.ground(WRONG.getX(), WRONG.getZ());
			s.data().putLong("pole", foot.asLong());
			for (int y = 0; y < 4; y++) {
				s.level.setBlockAndUpdate(foot.above(y), Blocks.SPRUCE_FENCE.defaultBlockState());
			}
			s.level.setBlockAndUpdate(foot.above(4), StoryInit.DEAD_RADIO.defaultBlockState());
		}
		if (!s.near(foot, 40).isEmpty() && s.once("speaks")) {
			ServerPlayer first = s.nearest(foot, 60);
			s.sound(foot.above(4), StoryInit.SHIFT, 3, .7f);
			s.radio(20, "speaker", "bearing.speaker1", first == null ? "" : first.getScoreboardName());
			s.radio(110, "speaker", "bearing.speaker2");
			BlockPos behind = foot;
			s.later(150, scene -> {
				scene.gust(behind, 48);
				scene.haunt(scene.nearest(behind, 60), false, "behind", "follow", "scarecrow", "trail");
				scene.tracks(scene.ground(behind.getX() - 30, behind.getZ() + 26), scene.ground(behind.getX() - 4, behind.getZ() + 4), Shape.BARE, 0);
			});
			s.here().putLong("end", s.now + 260);
		}
		if (s.here().getLong("end") > 0 && s.now > s.here().getLong("end")) {
			s.clue(foot, "bearing.plate");
			s.data().putBoolean("lured", false);
			s.chapter.line(FIELD.x, FIELD.z, Place.KONVOY.x, Place.KONVOY.z);
			s.next();
		}
	}

	@Override
	protected void map(Scene s, String step, ServerPlayer player) {
		if (step.equals("map")) {
			s.clue(player.blockPosition(), "bearing.third", player.getScoreboardName());
			if (s.data().getBoolean("lured")) {
				s.go("field");
			} else {
				s.go("listen");
			}
		}
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "diesel" -> all.put("diesel", diesel());
			case "west", "east" -> {
				int n = step.equals("west") ? 0 : 1;
				all.put(CRANKS[n], crank(n));
				all.put("console", console());
			}
			case "listen" -> {
				if (s.here().getLong("end") == 0) {
					all.put("reel", reel());
				}
			}
			default -> {
			}
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		switch (spot) {
			case "diesel" -> {
				// вдвоём рукоять идёт легче
				long hands = s.near(pos, 6).stream().filter(p -> s.holding(p, id + "diesel")).count();
				if (s.now % 12 < 4) {
					s.sound(pos, StoryInit.CRANK, .9f, .8f + hands * .1f);
				}
				if (s.hold(player, id + "diesel", hands > 1 ? 60 : 120)) {
					s.sound(pos, StoryInit.START, 2, .8f);
					lamps(s);
					s.clue(pos, "bearing.power");
					s.next();
				}
			}
			case "crank0", "crank1" -> {
				s.tap(player, id + spot);
				int angle = Math.floorMod(s.get("angle") + (player.isShiftKeyDown() ? -2 : 2), 360);
				s.here().putInt("angle", angle);
				s.here().putLong("turned", s.now);
				s.sound(pos, TwoInit.DISH, .8f, 1);
				s.tell(player, "bearing.angle", angle);
			}
			case "console" -> {
				if (s.tap(player, id + spot)) {
					catching(s, step.equals("west") ? 0 : 1, player);
				}
			}
			case "reel" -> {
				if (s.tap(player, id + spot)) {
					s.sound(pos, StoryInit.TAPE, 1, 1);
					int at = 20;
					for (int i = 1; i <= 6; i++) {
						s.radio(at, "kolya", "bearing.last" + i);
						at += i == 5 ? 130 : 85;
					}
					s.later(at - 40, scene -> scene.ownVoice(player));
					s.here().putLong("end", s.now + at + 60);
					s.leaf(player, "kol1");
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** Поле загорается лампа за лампой, от дизельной к дальней чаше */
	private void lamps(Scene s) {
		int at = 10;
		for (BlockPos lamp : Spots.all(FIELD, "lamp").stream().sorted(java.util.Comparator.comparingDouble(pos -> pos.distSqr(diesel()))).toList()) {
			s.chapter.light(s.level, lamp, s.now + at);
			at += 9;
		}
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return switch (step) {
			case "tape", "diesel" -> diesel();
			case "west", "east" -> {
				int n = step.equals("west") ? 0 : 1;
				boolean cranked = reader != null && s.near(crank(n), 8).stream().anyMatch(p -> p != reader);
				yield cranked ? console() : crank(n);
			}
			case "field" -> WRONG;
			case "listen" -> reel();
			default -> null;
		};
	}

	@Override
	protected void reward(Scene s) {
		s.chapter.gift("finder");
		s.chapter.gift("car_radio");
		s.crew.forEach(p -> s.give(p, new ItemStack(TwoInit.FINDER)));
		s.slip("kol2");
	}
}
