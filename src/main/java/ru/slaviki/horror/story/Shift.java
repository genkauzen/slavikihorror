package ru.slaviki.horror.story;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Sleigh;
import ru.slaviki.horror.story.cases.Cases;

/**
 * Эфир прежней смены. Вечером приходит сообщение от одного из четверых пропавших. Часть пишут живые, часть - он их голосами.
 * У каждого есть привычка, и подделка ломает ровно одну: её вычисляют, а не угадывают. Ответ один на всех.
 */
public final class Shift {
	/**
	 * Что сообщают: тайник, к кому он придёт, спокойная ночь; ECHO - ваши же слова после развязки, YEAR - поздравление, отвечать не надо;
	 * COUNT - «всех пересчитали?», вопрос от него самого, см. Vigil
	 */
	public enum Kind { CACHE, WARN, CALM, ECHO, YEAR, COUNT;
		boolean asks() {
			return this != ECHO && this != YEAR;
		}

		/** Под каким именем лежит в сохранении: версии до 1.1 на незнакомом слове падали, поэтому им достаётся знакомое */
		private String known() {
			return this == COUNT ? CALM.name() : name();
		}

		/** Незнакомое слово из будущей версии - не повод не пустить в мир */
		private static Kind read(CompoundTag tag) {
			String name = tag.getString(tag.contains("Kind2") ? "Kind2" : "Kind");
			return Arrays.stream(values()).filter(kind -> kind.name().equals(name)).findFirst().orElse(CALM);
		}
	}

	/** Что из этого следует для монстра. Модуль Intruder слушает, история о нём ничего не знает. */
	public enum Sign { CALM, HUNT, VISIT, EXPOSED, AMBUSH, HELP }

	public interface Heard {
		void heard(ServerLevel level, Sign sign, UUID about);
	}

	public static final Event<Heard> SIGN = EventFactory.createArrayBacked(Heard.class, all -> (level, sign, about) -> {
		for (Heard each : all) {
			each.heard(level, sign, about);
		}
	});

	/** Арсеньева, Гущин, Рябов, Дорохов */
	public static final int CREW = 4;
	/** Климов мёртв ещё с первых записок: если назвался он, это всегда подделка */
	public static final int KLIMOV = 4;
	private static final int SELF = 5;
	private static final int GUSHCHIN = 1;
	public static final int TOOK = 1;
	public static final int REFUSED = 2;
	/** Вечер: люди уже дома, а до темноты ещё можно решить */
	private static final int COMES = 11200;
	private static final int MIDNIGHT = 18000;
	private static final int KEEPS = 12;
	private static final int NEW_YEAR = 31;
	/** Доля лжи по актам, проценты */
	private static final int[] LIES = {18, 34, 50, 66};
	private static final TagKey<Item> RADIOS = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("slavikihorror", "radios"));

	/** Одно сообщение. only - прочтёт только он, null - все. */
	private static final class Message {
		long day;
		int who;
		Kind kind;
		int variant;
		boolean fake;
		boolean rich;
		String name = "";
		UUID only;
		String onlyName = "";
		int answer;
		BlockPos cache;
		/** Ящик стоит */
		boolean placed;
		/** Ящик уже открыли */
		boolean opened;
		/** Засада сработала */
		boolean sprung;
	}

	private final List<Message> log = new ArrayList<>();
	private final int[] silent = new int[CREW];
	private final int[] blamed = new int[CREW];
	private final int[] right = new int[CREW];
	Cases cases;
	private final boolean[] helped = new boolean[CREW];
	private int count;
	private int streak;
	private long asked;
	private boolean rich;
	private boolean roster;
	private String words = "";
	private long helpAt;
	private boolean echoed;
	private long echoDay = -1;
	private boolean greeted;

	/** Сколько сообщений уже пришло */
	int count() {
		return count;
	}

	long echoDay() {
		return echoDay;
	}

	boolean anyToday(long day) {
		return log.stream().anyMatch(m -> m.day == day);
	}

	int[] blamed() {
		return blamed.clone();
	}

	int[] right() {
		return right.clone();
	}

	/** Активный нераспечатанный ящик смены, либо null */
	CompoundTag activeCache(long day) {
		for (int i = log.size() - 1; i >= 0; i--) {
			Message m = log.get(i);
			if (m.answer == TOOK && m.cache != null && !m.opened && day <= m.day + 4) {
				CompoundTag tag = new CompoundTag();
				tag.putInt("X", m.cache.getX());
				tag.putInt("Z", m.cache.getZ());
				tag.putInt("DaysLeft", (int) Math.max(0, m.day + 4 - day));
				return tag;
			}
		}
		return null;
	}

	private Message last() {
		return log.isEmpty() ? null : log.getLast();
	}

	/** Живой, пока его дважды не приняли за чужого */
	private boolean alive(int who) {
		return who < CREW && blamed[who] < 2;
	}

	/** Кто из смены и в какой день последний раз выходил в эфир, -1 - не слышали. Чужую тайну не выдаёт и правду от лжи не отличает. */
	int[] air() {
		int[] days = new int[CREW + 1];
		java.util.Arrays.fill(days, -1);
		for (Message m : log) {
			if (m.only == null && m.who <= KLIMOV) {
				days[m.who] = (int) m.day;
			}
		}
		return days;
	}

	boolean roster() {
		return roster;
	}

	// ---------- вечер ----------

	/** Раз в секунду */
	void tick(ServerLevel level, Story story) {
		long day = Story.day(level);
		int time = (int) Math.floorMod(level.getDayTime(), 24000L);
		List<ServerPlayer> here = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
		if (here.isEmpty()) {
			return;
		}
		caches(level, story, here, day);
		if (story.finale().active()) {
			help(level, story, here);
			return;
		}
		if (day < 2 || asked == day || time < COMES || time > MIDNIGHT - 3000) {
			return;
		}
		asked = day;
		story.setDirty();
		if (!greeted && Night.day(level.getDayTime()) >= NEW_YEAR) {
			greeted = true;
			post(level, story, greeting(here), day, here);
			return;
		}
		if (story.won()) {
			if (!echoed && story.done(Task.LAST_LINE)) {
				echoed = true;
				echoDay = day;
				Message echo = new Message();
				echo.kind = Kind.ECHO;
				echo.who = SELF;
				echo.name = words;
				post(level, story, echo, day, here);
				story.finish(level, Task.HEAR_ECHO);
			}
			return;
		}
		int asks = Vigil.of(level.getServer()).letter(level, story, day, streak);
		if (asks >= 0) {
			send(level, story, question(asks), day, here);
			return;
		}
		// не каждый вечер, но и не реже чем через день
		if (count > 0 && last() != null && last().day == day - 1 && level.random.nextInt(100) < 45) {
			return;
		}
		send(level, story, compose(level, story.act(), day, here, level.random), day, here);
	}

	/** Для тестов и команды: сообщение прямо сейчас */
	public void force(ServerLevel level, Kind kind, int who, boolean fake) {
		List<ServerPlayer> here = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
		if (here.isEmpty()) {
			return;
		}
		Message message = new Message();
		message.kind = kind;
		message.who = who;
		message.fake = fake || who >= CREW;
		message.name = here.get(level.random.nextInt(here.size())).getScoreboardName();
		asked = Story.day(level);
		send(level, Story.of(level), message, asked, here);
	}

	/** Пишет «Гущин», а сбивается на «ты»: одна привычка, как и во всякой подделке. Читают все */
	private static Message question(int variant) {
		Message next = new Message();
		next.kind = Kind.COUNT;
		next.who = GUSHCHIN;
		next.fake = true;
		next.variant = variant;
		return next;
	}

	/** Поздравляет тот, кому верили чаще. Не осталось никого - поздравит Климов. */
	private Message greeting(List<ServerPlayer> here) {
		Message year = new Message();
		year.kind = Kind.YEAR;
		year.who = KLIMOV;
		for (int who = 0; who < CREW; who++) {
			if (alive(who) && (year.who == KLIMOV || right[who] > right[year.who])) {
				year.who = who;
			}
		}
		year.fake = year.who == KLIMOV;
		year.name = here.getFirst().getScoreboardName();
		return year;
	}

	/** Живой человек не ошибётся насчёт ночи, в которую летит упряжка: её исход уже решён */
	static Kind agree(Kind said, Sleigh.Flight flight) {
		return flight == null || said == Kind.CACHE ? said : flight.broken() ? Kind.WARN : Kind.CALM;
	}

	public record Caller(int who, boolean fake) {
		public String key() {
			return "watch.slaviki_story.call." + who + (fake && who < CREW ? ".b" : ".a");
		}
	}

	/** Тот же выбор голоса и лжи, но ответ не занимает место вечернего эфира. */
	public Caller caller(ServerLevel level, List<ServerPlayer> here) {
		Message voice = compose(level, Story.act(level), Story.day(level), here, level.random);
		return new Caller(voice.who, voice.fake);
	}

	private Message compose(ServerLevel level, int act, long day, List<ServerPlayer> here, RandomSource random) {
		Message next = new Message();
		List<Integer> living = new ArrayList<>();
		for (int who = 0; who < CREW; who++) {
			if (alive(who) && silent[who] <= day && (last() == null || last().who != who)) {
				living.add(who);
			}
		}
		// первые два раза - только правда: к голосам надо привыкнуть. Три лжи подряд не бывает.
		boolean fake = count >= 2 && streak > -3 && random.nextInt(100) < LIES[act - 1] || count >= 2 && streak >= 4;
		if (living.isEmpty()) {
			fake = true;
		}
		next.fake = fake;
		if (fake) {
			next.who = act > 2 && random.nextInt(5) == 0 ? KLIMOV : random.nextInt(CREW);
		} else {
			next.who = living.get(random.nextInt(living.size()));
		}
		int roll = random.nextInt(100);
		next.kind = count == 0 || rich && !fake ? Kind.CACHE : roll < 50 ? Kind.CACHE : roll < 80 ? Kind.WARN : Kind.CALM;
		if (!fake) {
			next.kind = agree(next.kind, Sleigh.flight(level.getSeed(), Math.floorDiv(level.getDayTime(), 24000L)));
		}
		if (fake && here.size() == 1 && next.kind == Kind.WARN) {
			next.kind = Kind.CALM;      // одному нельзя назвать «не того»
		}
		next.name = here.get(random.nextInt(here.size())).getScoreboardName();
		if (act > 1 && here.size() > 1 && next.kind != Kind.CACHE && random.nextInt(5) < 2) {
			// шепчет одному: сказать ли остальным, решает он сам
			ServerPlayer one = here.get(random.nextInt(here.size()));
			next.only = one.getUUID();
			next.onlyName = one.getScoreboardName();
		}
		return next;
	}

	private void send(ServerLevel level, Story story, Message next, long day, List<ServerPlayer> here) {
		if (next.who < KLIMOV && next.kind != Kind.COUNT) {
			// тем же голосом и о том же - другими словами
			for (Message old : log) {
				if (old.who == next.who && old.kind == next.kind) {
					next.variant = 1 - old.variant;
				}
			}
		}
		count++;
		streak = next.fake ? Math.min(-1, streak - 1) : Math.max(1, streak + 1);
		next.rich = rich && !next.fake && next.kind == Kind.CACHE;
		if (next.rich) {
			rich = false;
		}
		post(level, story, next, day, here);
		ServerPlayer named = here.stream().filter(p -> p.getScoreboardName().equals(next.name)).findFirst().orElse(here.getFirst());
		switch (next.kind) {
			case CALM -> SIGN.invoker().heard(level, next.fake ? Sign.HUNT : Sign.CALM, null);
			case WARN -> {
				// ложь называет одного, а придёт он к другому
				ServerPlayer comes = next.fake ? here.stream().filter(p -> p != named).findAny().orElse(named) : named;
				SIGN.invoker().heard(level, Sign.VISIT, comes.getUUID());
			}
			default -> {
			}
		}
	}

	private void post(ServerLevel level, Story story, Message next, long day, List<ServerPlayer> here) {
		next.day = day;
		// список смены и правила проверки открываются с первым эфиром, даже если памятку ещё не читали
		roster = true;
		log.add(next);
		while (log.size() > KEEPS) {
			log.removeFirst();
		}
		story.setDirty();
		for (ServerPlayer player : here) {
			if ((next.only == null || next.only.equals(player.getUUID())) && hears(player)) {
				player.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .9f, 1);
				player.displayClientMessage(Component.translatable("message.slaviki_story.shift"), true);
			}
		}
	}

	/** Рация при себе или работающая вышка рядом */
	public static boolean hears(ServerPlayer player) {
		if (player.level().dimension() != Level.OVERWORLD) {
			return false;
		}
		if (player.getInventory().contains(stack -> stack.is(RADIOS))) {
			return true;
		}
		Towers.Tower tower = Towers.of(player.serverLevel()).near(player.blockPosition(), 12);
		return tower != null && tower.talks();
	}

	// ---------- ответ ----------

	private boolean open(ServerLevel level, Message message) {
		return message.answer == 0 && message.kind.asks() && message.day == Story.day(level) && Math.floorMod(level.getDayTime(), 24000L) < MIDNIGHT;
	}

	/** true - ответ принят */
	public boolean answer(ServerPlayer player, int answer) {
		ServerLevel level = player.serverLevel().getServer().overworld();
		Story story = Story.of(level);
		Message message = last();
		if (message == null || answer != TOOK && answer != REFUSED || !open(level, message) || !player.isAlive() || !hears(player)
				|| message.only != null && !message.only.equals(player.getUUID())) {
			return false;
		}
		message.answer = answer;
		story.setDirty();
		story.finish(level, Task.ANSWER_SHIFT);
		boolean correct = message.fake == (answer == REFUSED);
		if (message.who < CREW && correct && !message.fake) {
			right[message.who]++;
		}
		if (message.kind == Kind.COUNT && Vigil.of(level.getServer()).answered(level, story, answer == TOOK)) {
			SIGN.invoker().heard(level, Sign.CALM, null);       // место занято, и сегодня ему больше ничего не нужно
		}
		if (answer == TOOK && message.kind == Kind.CACHE) {
			message.cache = where(level, player);
		} else if (answer == REFUSED && message.fake) {
			rich = true;
			SIGN.invoker().heard(level, Sign.EXPOSED, player.getUUID());
		} else if (answer == REFUSED) {
			blamed[message.who]++;
			silent[message.who] = (int) message.day + 4;
		} else if (!message.fake) {
			rich |= level.random.nextInt(3) == 0;
		}
		player.playNotifySound(StoryInit.RADIO_TAIL, SoundSource.VOICE, .6f, 1);
		return true;
	}

	// ---------- тайники ----------

	/** 80-170 блоков от ответившего, по возможности на суше */
	private static BlockPos where(ServerLevel level, ServerPlayer player) {
		BlockPos at = player.blockPosition();
		for (int i = 0; i < 12; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2, far = 80 + level.random.nextInt(90);
			at = BlockPos.containing(player.getX() + Math.cos(angle) * far, level.getSeaLevel(), player.getZ() + Math.sin(angle) * far);
			// биом известен и там, где мир ещё не создан
			var biome = level.getUncachedNoiseBiome(at.getX() >> 2, at.getY() >> 2, at.getZ() >> 2);
			if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && level.getWorldBorder().isWithinBounds(at)) {
				break;
			}
		}
		return at;
	}

	/** Последний принятый тайник, для проверки */
	public BlockPos cache() {
		return log.reversed().stream().map(m -> m.cache).filter(java.util.Objects::nonNull).findFirst().orElse(null);
	}

	private void caches(ServerLevel level, Story story, List<ServerPlayer> here, long day) {
		for (Message message : log) {
			if (message.cache == null || message.placed && (!message.fake || message.sprung) || day > message.day + 4) {
				continue;
			}
			for (ServerPlayer player : here) {
				double far = Math.hypot(player.getX() - message.cache.getX(), player.getZ() - message.cache.getZ());
				if (!message.placed && far < 72 && ru.slaviki.horror.park.Atlas.live(level, message.cache)) {
					place(level, message);
					story.setDirty();
				}
				if (message.placed && !message.opened && ru.slaviki.horror.park.Atlas.live(level, message.cache)) {
					if (!(level.getBlockEntity(message.cache) instanceof RandomizableContainerBlockEntity box) || box.getLootTable() == null) {
						message.opened = true;
						story.setDirty();
					}
				}
				if (message.placed && message.fake && !message.sprung && far < 9) {
					message.sprung = true;
					story.setDirty();
					SIGN.invoker().heard(level, Sign.AMBUSH, player.getUUID());
				}
			}
		}
	}

	private static void place(ServerLevel level, Message message) {
		BlockPos best = null;
		for (int i = 0; i < 40 && best == null; i++) {
			int spread = Math.min(12, i / 2);
			BlockPos at = message.cache.offset(spread == 0 ? 0 : level.random.nextInt(spread * 2 + 1) - spread, 0, spread == 0 ? 0 : level.random.nextInt(spread * 2 + 1) - spread);
			if (!ru.slaviki.horror.park.Atlas.live(level, at)) {
				continue;
			}
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
			var ground = level.getBlockState(feet.below());
			if (ground.isFaceSturdy(level, feet.below(), Direction.UP) && ground.getFluidState().isEmpty() && level.getBlockState(feet).canBeReplaced()
					&& level.getBlockState(feet.above()).canBeReplaced() && level.getBlockEntity(feet.below()) == null) {
				best = feet;
			}
		}
		message.placed = true;
		if (best == null) {
			message.sprung = true;      // кругом вода: ящика не будет, но и засады на пустом месте тоже
			return;
		}
		message.cache = best;
		level.setBlock(best, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), 3);
		// фонарь и у живых, и у него: издалека не отличить
		level.setBlock(best.above(), Blocks.LANTERN.defaultBlockState(), 3);
		if (level.getBlockEntity(best) instanceof RandomizableContainerBlockEntity box) {
			box.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, StoryInit.id("chests/shift_" + (message.fake ? "fake" : message.rich ? "rich" : "cache"))), level.random.nextLong());
		}
	}

	// ---------- последняя ночь ----------

	/** Каждый, кому верили, один раз за ночь придержит его */
	private void help(ServerLevel level, Story story, List<ServerPlayer> here) {
		long now = level.getGameTime();
		if (helpAt == 0 || helpAt < now - 24000) {
			helpAt = now + 20 * 100;
			java.util.Arrays.fill(helped, false);
			return;
		}
		if (now < helpAt) {
			return;
		}
		for (int who = 0; who <= KLIMOV; who++) {
			if (helps(who) && (who == KLIMOV ? cases.klimovHelps(Story.day(level)) : !helped[who])) {
				if (who < CREW) {
					helped[who] = true;
				}
				helpAt = now + 20 * 110;
				story.setDirty();
				for (ServerPlayer player : here) {
					if (story.tomb() != null && player.position().distanceTo(story.tomb().getCenter()) < Finale.ZONE) {
						player.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .9f, 1);
						player.displayClientMessage(Component.translatable("shift.slaviki_story." + who + ".help"), true);
					}
				}
				SIGN.invoker().heard(level, Sign.HELP, null);
				return;
			}
		}
	}

	private boolean helps(int who) {
		return cases != null && cases.returned(who) || alive(who) && right[who] > 0;
	}

	/** Сколько человек поможет в последнюю ночь */
	public int helpers() {
		int sum = 0;
		for (int who = 0; who <= KLIMOV; who++) {
			sum += helps(who) ? 1 : 0;
		}
		return sum;
	}

	// ---------- экран ----------

	void wrote(String line) {
		words = line;
	}

	/** Прочли памятку: теперь список смены под рукой */
	public void read() {
		roster = true;
	}

	public boolean any() {
		return !log.isEmpty();
	}

	/** Есть ли что решать */
	boolean waiting(ServerLevel level, ServerPlayer player) {
		return any() && open(level, last()) && (last().only == null || last().only.equals(player.getUUID()));
	}

	public CompoundTag view(ServerPlayer player) {
		ServerLevel level = player.serverLevel().getServer().overworld();
		long day = Story.day(level);
		CompoundTag tag = new CompoundTag();
		ListTag list = new ListTag();
		for (Message message : log) {
			CompoundTag m = new CompoundTag();
			m.putLong("Day", message.day);
			boolean secret = message.only != null && !message.only.equals(player.getUUID());
			m.putString("Only", message.onlyName);
			m.putBoolean("Secret", secret);
			if (!secret) {
				m.putInt("Who", message.who);
				m.putString("Text", text(message));
				m.putString("Name", message.name);
				m.putInt("Answer", message.answer);
				if (message.answer == TOOK && message.cache != null && day <= message.day + 4 && !message.opened) {
					m.putInt("X", message.cache.getX());
					m.putInt("Z", message.cache.getZ());
				}
				// чем кончилось, видно только утром
				if (message.answer != 0 && day > message.day && message.kind.asks()) {
					m.putBoolean("Known", true);
					m.putBoolean("Fake", message.fake);
				}
			}
			list.add(m);
		}
		tag.put("Log", list);
		tag.putBoolean("Open", waiting(level, player));
		tag.putBoolean("Hears", hears(player));
		tag.putBoolean("Roster", roster);
		return tag;
	}

	private static String text(Message message) {
		if (message.kind == Kind.ECHO) {
			return "echo";
		}
		return message.who + "." + message.kind.name().toLowerCase(Locale.ROOT) + "." + message.variant + (message.fake && message.who < CREW ? ".b" : ".a");
	}

	// ---------- сохранение ----------

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		ListTag list = new ListTag();
		for (Message message : log) {
			CompoundTag m = new CompoundTag();
			m.putLong("Day", message.day);
			m.putInt("Who", message.who);
			m.putString("Kind", message.kind.known());
			if (!message.kind.known().equals(message.kind.name())) {
				m.putString("Kind2", message.kind.name());
			}
			m.putInt("Variant", message.variant);
			m.putBoolean("Fake", message.fake);
			m.putBoolean("Rich", message.rich);
			m.putString("Name", message.name);
			if (message.only != null) {
				m.putUUID("Only", message.only);
				m.putString("OnlyName", message.onlyName);
			}
			m.putInt("Answer", message.answer);
			if (message.cache != null) {
				m.putLong("Cache", message.cache.asLong());
			}
			m.putBoolean("Placed", message.placed);
			if (message.opened) {
				m.putBoolean("Opened", true);
			}
			m.putBoolean("Sprung", message.sprung);
			list.add(m);
		}
		tag.put("Log", list);
		tag.putIntArray("Silent", silent);
		tag.putIntArray("Blamed", blamed);
		tag.putIntArray("Right", right);
		tag.putLong("HelpAt", helpAt);
		for (int who = 0; who < CREW; who++) {
			tag.putBoolean("Helped" + who, helped[who]);
		}
		tag.putInt("Count", count);
		tag.putInt("Streak", streak);
		tag.putLong("Asked", asked);
		tag.putBoolean("RichNext", rich);
		tag.putBoolean("Roster", roster);
		tag.putString("Words", words);
		tag.putBoolean("Echoed", echoed);
		if (echoDay >= 0) {
			tag.putLong("EchoDay", echoDay);
		}
		tag.putBoolean("Greeted", greeted);
		return tag;
	}

	void load(CompoundTag tag) {
		for (Tag each : tag.getList("Log", Tag.TAG_COMPOUND)) {
			CompoundTag m = (CompoundTag) each;
			Message message = new Message();
			message.day = m.getLong("Day");
			message.who = m.getInt("Who");
			message.kind = Kind.read(m);
			message.variant = m.getInt("Variant");
			message.fake = m.getBoolean("Fake");
			message.rich = m.getBoolean("Rich");
			message.name = m.getString("Name");
			if (m.hasUUID("Only")) {
				message.only = m.getUUID("Only");
				message.onlyName = m.getString("OnlyName");
			}
			message.answer = m.getInt("Answer");
			message.cache = m.contains("Cache") ? BlockPos.of(m.getLong("Cache")) : null;
			message.placed = m.getBoolean("Placed");
			message.opened = m.getBoolean("Opened");
			message.sprung = m.getBoolean("Sprung");
			log.add(message);
		}
		copy(tag.getIntArray("Silent"), silent);
		copy(tag.getIntArray("Blamed"), blamed);
		copy(tag.getIntArray("Right"), right);
		helpAt = tag.getLong("HelpAt");
		for (int who = 0; who < CREW; who++) {
			helped[who] = tag.getBoolean("Helped" + who);
		}
		count = tag.getInt("Count");
		streak = tag.getInt("Streak");
		asked = tag.getLong("Asked");
		rich = tag.getBoolean("RichNext");
		roster = tag.getBoolean("Roster");
		words = tag.getString("Words");
		echoed = tag.getBoolean("Echoed");
		echoDay = tag.contains("EchoDay") ? tag.getLong("EchoDay") : -1;
		greeted = tag.getBoolean("Greeted");
	}

	private static void copy(int[] from, int[] to) {
		System.arraycopy(from, 0, to, 0, Math.min(from.length, to.length));
	}
}
