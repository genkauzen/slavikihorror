package ru.slaviki.horror.two.cases;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;
import ru.slaviki.horror.two.Words;

/**
 * Дело 8. Чужой голос.
 * Радиоузел на углу площади вышел в эфир. Голос ваш, слова ваши: он читает то, что вы сами писали в терминал за эти недели.
 * Два шкафа усилителей надо включить почти разом, потом пульт. Он читает по четыре строки, и в одной заменено слово: было «вышел», стало «дома».
 * На бумажной ленте из телетайпа те же строки как были, только вперемешку. Один читает бумагу, второй слушает. Нашли строку и слово -
 * «Спасибо, исправил». Три раза. После третьего он читает то, чего вы не писали, но собирались.
 * Потом плёнка. Женя написал, как от него отвязаться: голос отдают целиком. Кто-то один садится к микрофону и говорит, пока не кончится
 * катушка: про первый дом, про имя, которое ему не нравилось, про то, чего никому не говорил. За стеклом стоят и слушают.
 * Отдавший молчит в рацию и терминал до самого финала, зато им больше не притворяются. Можно и остановить плёнку: тогда в полночь будет труднее.
 */
public final class Voice extends Mission {
	private static final Place CITY = Place.ZARYANSK;
	private static final int ROUNDS = 3, LINES = 4, FALLBACK = 12, SWAPS = 8, MOST = 9, PACE = 50, TOGETHER = 220, REEL = 420, STORIES = 6;

	public Voice() {
		super("voice", 8, "node", "lines", "choice");
	}

	private static BlockPos spot(String mark) {
		return Spots.mark(CITY, "city_radio", mark);
	}

	private static BlockPos amp(int i) {
		return Spots.local(CITY, "city_radio", i == 0 ? -8 : 8, 2, -3);
	}

	// ---------- строки ----------

	/** Строки, которые писали сами игроки; служебные и тревожные не берём */
	private static List<String> own(Scene s) {
		Set<String> people = new LinkedHashSet<>(), all = new LinkedHashSet<>();
		s.level.getServer().getPlayerList().getPlayers().forEach(p -> people.add(p.getScoreboardName()));
		for (Towers.Tower tower : Towers.of(s.level).all()) {
			for (Towers.Line line : tower.tape) {
				String text = line.text().strip().replaceAll("\\s+", " ");
				int words = text.split(" ").length;
				if (people.contains(line.author()) && !text.startsWith("#") && !text.startsWith("!") && text.length() <= 60 && words >= 3 && words <= MOST) {
					all.add(text);
				}
			}
		}
		return new ArrayList<>(all);
	}

	/** Три раза по четыре строки. Своих не хватило - добираем именами, днями и местами */
	private static void write(Scene s) {
		ServerPlayer reader = s.nearest(spot("console"), 40);
		String lang = Words.lang(reader);
		Random random = new Random(s.level.random.nextLong());
		List<String> lines = own(s);
		Collections.shuffle(lines, random);
		List<Integer> spare = new ArrayList<>();
		for (int i = 0; i < FALLBACK; i++) {
			spare.add(i);
		}
		Collections.shuffle(spare, random);
		List<ServerPlayer> crew = s.crew.isEmpty() ? List.of() : s.crew;
		for (int i = 0; lines.size() < ROUNDS * LINES; i++) {
			String who = crew.isEmpty() ? "Е. Коль" : crew.get(random.nextInt(crew.size())).getScoreboardName();
			lines.add(Words.of(lang, "two.words.line." + spare.get(i), who, Math.max(1, s.day() - random.nextInt(9))));
		}
		CompoundTag all = new CompoundTag();
		for (int i = 0; i < ROUNDS * LINES; i++) {
			all.putString("o" + i, lines.get(i));
			all.putString("a" + i, lines.get(i));
		}
		all.putString("lang", lang);
		s.data().put("lines", all);
		for (int round = 0; round < ROUNDS; round++) {
			spoil(s, round);
		}
	}

	/** Испортить одно слово в одной из четырёх строк */
	private static void spoil(Scene s, int round) {
		CompoundTag all = s.data().getCompound("lines");
		var random = s.level.random;
		for (int i = 0; i < LINES; i++) {
			all.putString("a" + (round * LINES + i), all.getString("o" + (round * LINES + i)));
		}
		int line = random.nextInt(LINES);
		String[] words = all.getString("o" + (round * LINES + line)).split(" ");
		List<Integer> long4 = new ArrayList<>();
		for (int i = 0; i < words.length; i++) {
			if (bare(words[i]).length() >= 4) {
				long4.add(i);
			}
		}
		int word = long4.isEmpty() ? random.nextInt(words.length) : long4.get(random.nextInt(long4.size()));
		String old = words[word], core = bare(old), now = core;
		for (int i = random.nextInt(SWAPS); now.equalsIgnoreCase(core); i = (i + 1) % SWAPS) {
			now = Words.of(all.getString("lang"), "two.words.swap." + i);
		}
		if (!core.isEmpty() && Character.isUpperCase(core.charAt(0))) {
			now = Character.toUpperCase(now.charAt(0)) + now.substring(1);
		}
		words[word] = core.isEmpty() ? now : old.replace(core, now);
		all.putString("a" + (round * LINES + line), String.join(" ", words));
		all.putInt("line" + round, line);
		all.putInt("word" + round, word);
		s.data().put("lines", all);
	}

	private static String bare(String word) {
		return word.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
	}

	/** kind: o - как написано, a - как он читает */
	private static Object[] round(Scene s, String kind, int shift) {
		CompoundTag all = s.data().getCompound("lines");
		Object[] lines = new Object[LINES];
		for (int i = 0; i < LINES; i++) {
			lines[i] = all.getString(kind + (s.get("round") * LINES + (i + shift) % LINES));
		}
		return lines;
	}

	private static void read(Scene s) {
		Object[] lines = round(s, "a", 0);
		BlockPos desk = spot("console");
		s.here().putLong("reads", s.now + LINES * PACE);
		s.here().putBoolean("read", true);
		s.sound(desk, StoryInit.STATIC, .8f, 1);
		for (int i = 0; i < LINES; i++) {
			Object line = lines[i];
			int number = i + 1;
			s.later(20 + i * PACE, scene -> {
				scene.hear(desk, 26, "voice.reads", number, line);
				scene.sound(desk, TwoInit.MIC, .6f, .8f);
			});
		}
		s.crew.stream().filter(p -> Scene.flat(p, desk) < 26).findAny().ifPresent(s::ownVoice);
	}

	// ---------- ход ----------

	@Override
	protected void enter(Scene s, String step) {
		switch (step) {
			case "node" -> {
				s.radio(40, "own", "voice.call1");
				s.radio(130, "own", "voice.call2");
				s.radio(240, "vera", "voice.call3");
			}
			case "lines" -> {
				s.data().remove("lines");
				s.radio(20, "own", "voice.hello");
				s.radio(110, "vera", "voice.paper");
			}
			case "choice" -> {
				s.radio(40, "own", "voice.more0");
				s.radio(150, "own", "voice.more1");
				s.radio(280, "vera", "voice.reel");
			}
			default -> {
			}
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		if (step.equals("lines") && s.every(20) && !s.data().contains("lines") && !s.near(spot("console"), 30).isEmpty()) {
			write(s);
		}
		if (step.equals("choice")) {
			reel(s);
		}
	}

	/** Пока говорят, катушка крутится, а за окнами собираются слушать */
	private void reel(Scene s) {
		if (!s.here().hasUUID("giver") || !s.every(20)) {
			return;
		}
		UUID giver = s.here().getUUID("giver");
		ServerPlayer player = s.crew.stream().filter(p -> p.getUUID().equals(giver)).findFirst().orElse(null);
		if (player == null || Scene.flat(player, spot("mic")) > 40) {
			// ушёл, вышел или погиб: сядет кто-нибудь другой, начнут сначала
			if (s.add("gone") > 15) {
				s.here().remove("giver");
				s.here().putInt("slow." + id + "mic", 0);
				s.here().putInt("told", 0);
				s.here().putInt("gone", 0);
			}
			return;
		}
		s.here().putInt("gone", 0);
		if (s.holding(player, id + "mic")) {
			s.sound(spot("tape"), StoryInit.TAPE, .35f, .6f);
			s.level.sendParticles(ParticleTypes.NOTE, spot("tape").getX() + .5, spot("tape").getY() + 1.1, spot("tape").getZ() + .5, 1, .1, .1, .1, 0);
			s.murk(player, 14);
		}
	}

	// ---------- руки ----------

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "node" -> {
				if (s.here().getBoolean("amps")) {
					all.put("console", spot("console"));
				} else {
					all.put("amp0", amp(0));
					all.put("amp1", amp(1));
				}
			}
			case "lines" -> {
				all.put("console", spot("console"));
				all.put("tape", spot("tape"));
				if (s.here().getBoolean("read") && s.now > s.here().getLong("reads")) {
					all.put("mic", spot("mic"));
				}
			}
			case "choice" -> {
				all.put("mic", spot("mic"));
				if (!s.here().hasUUID("giver")) {
					all.put("tape", spot("tape"));
				}
			}
			default -> {
			}
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		switch (step) {
			case "node" -> node(s, player, spot, pos);
			case "lines" -> {
				if (!s.tap(player, id + spot) || !s.data().contains("lines")) {
					return true;
				}
				switch (spot) {
					case "console" -> {
						if (s.now > s.here().getLong("reads")) {
							read(s);
						}
					}
					case "tape" -> {
						s.sound(player, StoryInit.PAPER, .8f, 1);
						s.here().remove("line." + player.getUUID());
						s.ask(player, "paper", 1, pos, round(s, "o", 1 + s.get("round")));
					}
					default -> {
						s.here().putInt("line." + player.getUUID(), -1);
						s.ask(player, "line", LINES, pos, round(s, "a", 0));
					}
				}
			}
			default -> choice(s, player, spot, pos);
		}
		return true;
	}

	private void node(Scene s, ServerPlayer player, String spot, BlockPos pos) {
		if (spot.equals("console")) {
			if (s.hold(player, id + spot, 40)) {
				s.sound(pos, StoryInit.WARMUP, 1, 1);
				s.next();
			}
			return;
		}
		if (!s.hold(player, id + spot, 16)) {
			return;
		}
		s.here().putLong(spot, s.now);
		s.sound(pos, TwoInit.LEVER, .9f, 1.3f);
		long other = s.here().getLong(spot.equals("amp0") ? "amp1" : "amp0");
		if (other > 0 && s.now - other < TOGETHER) {
			s.here().putBoolean("amps", true);
			s.clue(pos, "voice.amps");
		} else {
			s.near(pos, 14).forEach(p -> s.tell(p, "voice.amp"));
		}
	}

	private void choice(Scene s, ServerPlayer player, String spot, BlockPos pos) {
		if (spot.equals("tape")) {
			if (s.tap(player, id + spot)) {
				s.here().putString("asks." + player.getUUID(), "stop");
				s.ask(player, "stop", 2, pos);
			}
			return;
		}
		if (!s.here().hasUUID("giver")) {
			if (s.tap(player, id + "mic")) {
				s.here().putString("asks." + player.getUUID(), "give");
				s.ask(player, "give", 2, pos);
			}
			return;
		}
		if (!s.here().getUUID("giver").equals(player.getUUID())) {
			s.tap(player, id + "mic");
			s.tell(player, "voice.taken");
			return;
		}
		boolean done = s.slow(player, id + "mic", REEL);
		int told = s.get("slow." + id + "mic") * STORIES / REEL;
		if (told >= s.get("told") && s.get("told") < STORIES) {
			player.displayClientMessage(Component.translatable("two.see.voice.story" + s.get("told")), false);
			if (s.add("told") == 3) {
				s.near(pos, 30).forEach(p -> s.tell(p, "voice.glass"));
				s.haunt(s.near(pos, 30).stream().filter(p -> p != player).findFirst().orElse(player), true, "stare", "windows", "peek");
			}
		}
		if (done) {
			s.sound(pos, TwoInit.TAPE_END, 1.4f, 1);
			s.chapter.gift("mute." + player.getUUID());
			s.chapter.gift("voice.given");
			s.data().putString("giver", player.getScoreboardName());
			player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0, false, false));
			s.hear(pos, 60, "voice.gave", player.getDisplayName());
			s.next();
		}
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (step.equals("lines")) {
			lines(s, player, choice);
			return;
		}
		if (!step.equals("choice") || s.here().hasUUID("giver")) {
			return;
		}
		boolean give = s.here().getString("asks." + player.getUUID()).equals("give");
		if (choice == 1) {
			return;
		}
		if (give) {
			s.here().putUUID("giver", player.getUUID());
			s.sound(spot("mic"), TwoInit.MIC, 1, 1);
			s.tell(player, "voice.speak");
		} else {
			s.chapter.gift("voice.kept");
			s.sound(spot("tape"), TwoInit.TAPE_END, 1.4f, 1.2f);
			s.hear(spot("tape"), 60, "voice.stopped");
			s.debt(Shift.Sign.HUNT);
			s.next();
		}
	}

	/** Сначала строка, потом слово в ней */
	private void lines(Scene s, ServerPlayer player, int choice) {
		String key = "line." + player.getUUID();
		if (!s.data().contains("lines") || !s.here().contains(key)) {
			return;
		}
		CompoundTag all = s.data().getCompound("lines");
		int round = s.get("round"), line = s.get(key);
		if (line < 0) {
			String[] words = all.getString("a" + (round * LINES + choice)).split(" ");
			s.here().putInt(key, choice);
			// показать уже выбранную строку по словам
			s.ask(player, "word", Math.min(MOST, words.length), player.blockPosition(), (Object[]) words);
			return;
		}
		s.here().remove(key);
		if (line == all.getInt("line" + round) && choice == all.getInt("word" + round)) {
			s.sound(spot("console"), TwoInit.PENCIL, 1.2f, 1);
			s.hear(spot("console"), 30, "voice.fixed" + round);
			s.here().putInt("round", round + 1);
			s.here().putBoolean("read", false);
			if (round + 1 >= ROUNDS) {
				s.next();
			} else if (round == 1) {
				s.haunt(player, s.dark(), "windows", "stare", "knock", "prowl");
			}
			return;
		}
		s.hear(spot("console"), 30, "voice.wrong");
		s.sound(spot("console"), StoryInit.BREAKER, 1, .8f);
		s.near(spot("console"), 14).forEach(p -> p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 90, 0, false, false)));
		if (s.once("owed")) {
			s.debt(Shift.Sign.EXPOSED);
		}
		spoil(s, round);
		s.here().putBoolean("read", false);
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return step.equals("choice") ? spot("mic") : step.equals("node") && !s.here().getBoolean("amps") ? amp(s.here().getLong("amp0") > s.here().getLong("amp1") ? 1 : 0) : spot("console");
	}

	@Override
	protected int[] count(Scene s, String step) {
		return step.equals("lines") ? new int[]{s.get("round"), ROUNDS} : null;
	}

	@Override
	protected void reward(Scene s) {
		if (!s.chapter.has("voice.given")) {
			s.chapter.gift("voice.kept");      // и при перемотке командой
		}
		s.radio(80, "vera", s.chapter.has("voice.given") ? "voice.end1" : "voice.end2");
		s.radio(200, "semyon", "voice.end3");
	}
}
