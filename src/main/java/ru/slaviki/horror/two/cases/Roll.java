package ru.slaviki.horror.two.cases;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.two.Links;
import ru.slaviki.horror.two.LureSpeaker;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Дело 5. Перекличка.
 * Вечер, пустой лагерь. Рупоры щёлкают и голосом вожатой зовут третий отряд на линейку. Вы встаёте на полосы, рупор считает вас вслух
 * и насчитывает на одного больше. В радиорубке лежит список: восемь фамилий. Кто у микрофона, читает их по одной или пускает ленту подряд
 * (так можно и одному: нажал, пятнадцать секунд на бег до жёлтого корпуса). С пустых коек отвечают: «Здесь». Над подушкой пар, на стекле
 * проступает иней. У одного нет ни пара, ни инея. Сдёрните с него одеяло. Ошиблись - в корпусе гаснет свет, и они меняются койками.
 * Под одеялом тулуп, сложенный по росту ребёнка. «Не подглядывать», - говорит рупор.
 * Он перелёг. Двадцать четыре тумбочки в трёх корпусах, на каждой ледяная кружка, и одна парит: чай он не пьёт, только держит.
 * Пока вы ищете не там, он перекладывается, и слышно, как звякает ложка. Найденную кружку вылить.
 * Последнее: объявить отбой. Восемь «спокойной ночи» гаснут по одному. Девятое говорят за спиной у того, кто держит микрофон.
 */
public final class Roll extends Mission {
	private static final Place CAMP = Place.YOLOCHKA;
	private static final List<String> HUTS = List.of("camp_red", "camp_blue", "camp_gold");
	private static final String THIRD = "camp_gold";
	private static final int BEDS = 8, GRACE = 300, GAP = 120, DELAY = 40, FROST = 260, LOOKS = 6, MOVES = 3;

	public Roll() {
		super("roll", 5, "line", "list", "roll", "mug", "sleep");
	}

	private static BlockPos console() {
		return Spots.mark(CAMP, "camp_radio", "console");
	}

	private static BlockPos yard() {
		return Spots.mark(CAMP, "camp_flag", "start");
	}

	private static BlockPos bunk(int i) {
		return Spots.mark(CAMP, THIRD, "bunk" + i);
	}

	private static BlockPos hut(String kind) {
		return Spots.local(CAMP, kind, 0, 1, 0);
	}

	/** Кружка на тумбочке: 0..23, по восемь на корпус */
	private static BlockPos mug(int i) {
		int k = i % BEDS;
		return Spots.local(CAMP, HUTS.get(i / BEDS), k < 4 ? -9 : 9, 2, -4 + 3 * (k % 4));
	}

	private static BlockPos middle() {
		return new BlockPos(CAMP.x, 64, CAMP.z);
	}

	/** Кто на какой койке: beds[фамилия] = койка */
	private static int[] beds(Scene s) {
		int[] beds = s.data().getIntArray("beds");
		return beds.length == BEDS ? beds : shuffle(s);
	}

	private static int[] shuffle(Scene s) {
		List<Integer> all = new ArrayList<>();
		for (int i = 0; i < BEDS; i++) {
			all.add(i);
		}
		Collections.shuffle(all, new Random(s.level.random.nextLong()));
		int[] beds = all.stream().mapToInt(Integer::intValue).toArray();
		s.data().putIntArray("beds", beds);
		s.data().putInt("his", s.level.random.nextInt(BEDS));
		return beds;
	}

	/** Рупоры на столбах: слышно по всему лагерю */
	private static void horns(Scene s, float pitch) {
		s.sound(Spots.mark(CAMP, "camp_radio", "speaker"), TwoInit.MIC, 3, pitch);
		for (BlockPos horn : Spots.all(CAMP, "speaker")) {
			s.sound(horn, TwoInit.MIC, 2, pitch);
		}
	}

	private static void horn(Scene s, String text, Object... args) {
		horns(s, 1);
		s.hear(middle(), 130, "roll.horn", Component.translatable("two.see.roll." + text, args));
	}

	@Override
	protected void enter(Scene s, String step) {
		switch (step) {
			case "line" -> {
				s.radio(40, "vera", "roll.call1");
				s.radio(140, "vera", "roll.call2");
			}
			case "list" -> horn(s, "toradio");
			case "mug" -> {
				s.here().putInt("warm", s.level.random.nextInt(16));      // жёлтый корпус он только что оставил
				s.here().putLong("moved", s.now);
			}
			default -> {
			}
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		if (s.every(200) && !s.near(middle(), 130).isEmpty()) {
			s.hush(500);      // здесь сегодня говорит рупор
		}
		switch (step) {
			case "line" -> line(s);
			case "roll" -> roll(s);
			case "mug" -> mugs(s);
			case "sleep" -> sleep(s);
			default -> {
			}
		}
	}

	// ---------- линейка ----------

	private static void line(Scene s) {
		if (!s.every(20) || s.near(middle(), 110).isEmpty()) {
			return;
		}
		int clock = s.clock();
		if (clock < 11000 || clock > 23200) {
			if (s.once("early")) {
				s.hear(middle(), 110, "roll.early");
			}
			return;
		}
		if (s.once("called")) {
			horn(s, "line");
		}
		List<ServerPlayer> stand = s.near(yard(), 11);
		if (stand.isEmpty()) {
			if (s.spent() % 600 < 20) {
				horn(s, "late");
			}
			s.here().putInt("count", 0);
			return;
		}
		// рупор считает не спеша, по одному
		int count = s.add("count");
		if (count <= stand.size()) {
			horn(s, "count", count);
		} else if (count == stand.size() + 2) {
			horn(s, "count", stand.size() + 1);
			ServerPlayer last = stand.getLast();
			BlockPos back = BlockPos.containing(last.position().subtract(last.getLookAngle().multiply(2, 0, 2)));
			s.sound(back, SoundEvents.SNOW_STEP, 1.2f, .7f);
			s.tracks(s.ground(back.getX() - 2, back.getZ()), s.ground(back.getX(), back.getZ()), ru.slaviki.horror.track.Tracks.Shape.BARE, 0);
		} else if (count >= stand.size() + 4) {
			s.clue(yard(), "roll.full");
			s.next();
		}
	}

	// ---------- перекличка ----------

	private void roll(Scene s) {
		long all = s.here().getLong("all");
		if (all > 0 && s.now >= all) {
			int next = s.get("next");
			if (next >= BEDS) {
				s.here().putLong("all", 0);
				horn(s, "end");
			} else if (s.now >= all + (long) next * GAP) {
				s.here().putInt("next", next + 1);
				call(s, next);
			}
		}
		if (s.here().getLong("at") > 0 && s.now >= s.here().getLong("at")) {
			s.here().putLong("at", 0);
			reply(s, s.get("name"));
		}
		breathe(s);
	}

	private static void call(Scene s, int name) {
		horn(s, "name", Component.translatable("two.ask.roll." + name));
		s.here().putInt("name", name);
		s.here().putLong("at", s.now + DELAY);
		s.here().putBoolean("heard", true);
	}

	private static void reply(Scene s, int name) {
		int bed = beds(s)[name];
		BlockPos at = bunk(bed);
		boolean his = name == s.data().getInt("his");
		s.sound(at, TwoInit.CHILD, .8f, his ? 1 : .95f + name * .02f);
		for (ServerPlayer player : s.near(hut(THIRD), 14)) {
			s.tell(player, "roll.here" + name % 4);
		}
		for (ServerPlayer player : s.near(console(), 8)) {
			s.tell(player, "roll.wire");
		}
		if (!his) {
			s.here().putInt("breath", bed + 1);
			s.here().putLong("until", s.now + 70);
			frost(s, bed / 2, true);
			s.here().putLong("frost" + bed / 2, s.now + FROST);
		}
	}

	/** Пар над подушкой и срок инея */
	private static void breathe(Scene s) {
		int bed = s.get("breath") - 1;
		if (bed >= 0 && s.every(5)) {
			BlockPos at = bunk(bed);
			if (s.now > s.here().getLong("until")) {
				s.here().putInt("breath", 0);
			} else {
				s.level.sendParticles(ParticleTypes.CLOUD, at.getX() + .5, at.getY() + .75, at.getZ() + .5, 1, .06, .02, .06, .004);
			}
		}
		if (s.every(20)) {
			for (int i = 0; i < 4; i++) {
				long until = s.here().getLong("frost" + i);
				if (until > 0 && s.now > until) {
					s.here().putLong("frost" + i, 0);
					frost(s, i, false);
				}
			}
		}
	}

	/** Иней: прозрачное стекло становится белым и обратно */
	private static void frost(Scene s, int pane, boolean on) {
		BlockPos mid = Spots.mark(CAMP, THIRD, "pane" + pane);
		if (!ru.slaviki.horror.park.Atlas.live(s.level, mid)) {
			return;
		}
		Block from = on ? Blocks.GLASS_PANE : Blocks.WHITE_STAINED_GLASS_PANE, to = on ? Blocks.WHITE_STAINED_GLASS_PANE : Blocks.GLASS_PANE;
		for (BlockPos pos : BlockPos.betweenClosed(mid.offset(-1, -1, -1), mid.offset(1, 0, 1))) {
			BlockState state = s.level.getBlockState(pos);
			if (state.is(from)) {
				s.level.setBlock(pos, to.withPropertiesOf(state), Block.UPDATE_CLIENTS);
			}
		}
		if (on) {
			s.sound(mid, TwoInit.ICE, .8f, 1.2f);
		}
	}

	private void blanket(Scene s, ServerPlayer player, int bed, BlockPos pos) {
		if (!s.here().getBoolean("heard")) {
			s.tap(player, id + "bunk" + bed);
			s.tell(player, "roll.first");
			return;
		}
		if (!s.hold(player, id + "bunk" + bed, 30)) {
			return;
		}
		s.sound(pos, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1, .8f);
		if (beds(s)[s.data().getInt("his")] == bed) {
			s.gust(pos, 16);
			s.clue(pos, "roll.found");
			s.leaf(player, "roll2");
			horn(s, "peep");
			s.next();
			return;
		}
		s.hear(pos, 16, "roll.wrong" + s.level.random.nextInt(3));
		s.sound(pos, StoryInit.BREAKER, 1, .8f);
		s.near(hut(THIRD), 14).forEach(p -> p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 130, 0, false, false)));
		if (s.once("owed")) {
			s.debt(Shift.Sign.VISIT);
		}
		shuffle(s);
		s.here().putBoolean("heard", false);
		s.here().putLong("all", 0);
		horn(s, "swap");
	}

	// ---------- тёплая кружка ----------

	private void mugs(Scene s) {
		if (!s.every(10)) {
			return;
		}
		for (int h = 0; h < HUTS.size(); h++) {
			if (s.loaded(hut(HUTS.get(h))) && s.once("set" + h)) {
				for (int i = h * BEDS; i < (h + 1) * BEDS; i++) {
					s.level.setBlock(mug(i), MugsBlock.of(1, i == s.get("warm") ? 1 : 0), Block.UPDATE_CLIENTS);
				}
			}
		}
		int warm = s.get("warm");
		BlockPos at = mug(warm);
		if (s.loaded(at)) {
			s.level.sendParticles(ParticleTypes.WHITE_SMOKE, at.getX() + .3, at.getY() + .35, at.getZ() + .35, 1, .02, .02, .02, .004);
		}
		if (s.spent() > 700 && s.once("walks")) {
			s.hush(0);
			s.haunt(s.nearest(middle(), 110), true, "windows", "follow", "peek", "stare");
		}
		boolean alone = s.near(hut(HUTS.get(warm / BEDS)), 15).isEmpty();
		if (alone && s.get("moves") < MOVES && s.now - s.here().getLong("moved") > 1000 && !s.near(middle(), 110).isEmpty()) {
			s.add("moves");
			int next = Math.floorMod(warm / BEDS + 1 + s.level.random.nextInt(2), 3) * BEDS + s.level.random.nextInt(BEDS);
			s.here().putInt("warm", next);
			s.here().putLong("moved", s.now);
			cup(s, warm, 0);
			cup(s, next, 1);
			s.sound(mug(next), TwoInit.GLASSES, 2.6f, 1.3f);
			horn(s, "spoon");
		}
	}

	private static void cup(Scene s, int i, int hot) {
		if (ru.slaviki.horror.park.Atlas.live(s.level, mug(i)) && s.level.getBlockState(mug(i)).getBlock() instanceof MugsBlock) {
			s.level.setBlock(mug(i), MugsBlock.of(1, hot), Block.UPDATE_CLIENTS);
		}
	}

	private void pour(Scene s, ServerPlayer player, int i, BlockPos pos) {
		if (i != s.get("warm")) {
			if (s.tap(player, id + "mug" + i)) {
				s.tell(player, "roll.cold" + Math.floorMod(i * 5 + 1, LOOKS));
				s.sound(pos, TwoInit.ICE, .5f, 1.5f);
			}
			return;
		}
		if (!s.hold(player, id + "mug" + i, 30)) {
			return;
		}
		cup(s, i, 0);
		s.sound(pos, SoundEvents.BOTTLE_EMPTY, 1, .8f);
		s.clue(pos, "roll.warm");
		s.hush(0);
		s.gust(pos, 14);
		s.haunt(player, true, "behind", "stare", "windows", "follow");
		s.next();
	}

	// ---------- отбой ----------

	private void sleep(Scene s) {
		long good = s.here().getLong("good");
		if (good == 0 || (s.now - good) % 34 != 0) {
			return;
		}
		int i = (int) ((s.now - good) / 34) - 1;
		if (i < 0) {
			return;
		}
		if (i < BEDS) {
			s.sound(bunk(i), TwoInit.CHILD, 1.4f, .8f);
			s.hear(middle(), 130, "roll.night" + (i == BEDS - 1 ? 1 : 0), Component.translatable("two.ask.roll." + i));
			for (String kind : HUTS) {
				if (i == 2 + HUTS.indexOf(kind) * 2) {
					s.sound(hut(kind), StoryInit.BREAKER, 1.4f, .9f);
				}
			}
			return;
		}
		if (i >= BEDS + 2) {
			for (ServerPlayer player : s.near(console(), 12)) {
				// не из рупора: из-за плеча
				BlockPos back = BlockPos.containing(player.position().subtract(player.getLookAngle().multiply(1.5, 0, 1.5)).add(0, 1, 0));
				s.sound(back, TwoInit.CHILD, .6f, .5f);

			}
			s.clue(console(), "roll.ninth");
			s.next();
		}
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (step.equals("roll")) {
			if (choice == BEDS) {
				s.here().putLong("all", s.now + GRACE);
				s.here().putInt("next", 0);
				horn(s, "tape");
			} else {
				s.here().putLong("all", 0);
				call(s, choice);
			}
		} else if (step.equals("sleep") && s.here().getLong("good") == 0) {
			if (choice == 1) {
				s.hear(console(), 14, "roll.ninthout");
				player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 160, 0, false, false));
				s.sound(player.blockPosition().above(), TwoInit.CHILD, .7f, .5f);
				if (s.once("owed")) {
					s.debt(Shift.Sign.HUNT);
				}
				return;
			}
			if (choice == 2) {
				horn(s, "thanks");
				s.debt(Shift.Sign.VISIT);
			} else {
				horn(s, "sleep");
			}
			s.here().putLong("good", s.now);
		}
	}

	// ---------- руки ----------

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "list" -> all.put("list", console());
			case "roll" -> {
				all.put("console", console());
				for (int i = 0; i < BEDS; i++) {
					all.put("bunk" + i, bunk(i));
				}
			}
			case "mug" -> {
				for (int i = 0; i < BEDS * HUTS.size(); i++) {
					all.put("mug" + i, mug(i));
				}
			}
			case "sleep" -> {
				if (s.here().getLong("good") == 0) {
					all.put("console", console());
				}
			}
			default -> {
			}
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (spot.equals("list")) {
			if (s.tap(player, id + spot)) {
				shuffle(s);
				s.leaf(player, "roll1");
				s.next();
			}
		} else if (spot.equals("console")) {
			if (s.tap(player, id + spot)) {
				s.sound(pos, TwoInit.MIC, .8f, 1.2f);
				s.ask(player, step.equals("roll") ? "roll" : "sleep", step.equals("roll") ? BEDS + 1 : 3, pos);
			}
		} else if (spot.startsWith("bunk")) {
			blanket(s, player, Integer.parseInt(spot.substring(4)), pos);
		} else if (spot.startsWith("mug")) {
			pour(s, player, Integer.parseInt(spot.substring(3)), pos);
		} else {
			return false;
		}
		return true;
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return switch (step) {
			case "line" -> yard();
			case "roll" -> s.here().getBoolean("heard") || s.here().getLong("all") > 0 ? hut(THIRD) : console();
			case "mug" -> middle();
			default -> console();
		};
	}

	@Override
	protected void clean(Scene s) {
		for (int i = 0; i < 4; i++) {
			frost(s, i, false);
		}
	}

	@Override
	protected void reward(Scene s) {
		s.crew.stream().findFirst().ifPresent(p -> s.give(p, new ItemStack(LureSpeaker.ITEM)));
		Links.unlock(s.level.getServer(), "lure_speaker");
		s.chapter.gift("lure_speaker");
		s.radio(80, "vera", "roll.end1");
		s.radio(190, "vera", "roll.end2");
	}
}
