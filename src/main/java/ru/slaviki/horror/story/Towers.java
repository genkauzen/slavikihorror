package ru.slaviki.horror.story;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.story.watch.NightWatch;
import ru.slaviki.horror.story.cases.Cases;
import ru.slaviki.horror.story.cases.Gift;

/**
 * Сеть вышек. Хранится в мире, а не в блоках: соседняя вышка может быть не загружена, но терминал её показывает.
 * Две живые вышки связаны, если между ними не больше LINK блоков; связь идёт и через третью живую.
 */
public final class Towers extends SavedData {
	/** Дальность связи: вышки одной группы стоят не дальше 167 */
	public static final int LINK = 200;
	/** Прибор ближе этого по земле - часть той же вышки */
	private static final int REACH = 24;
	/** Полный бак: два игровых дня */
	public static final int FULL = 48000;
	/** Внутренний резерв рации и терминала: пять минут без тока. Копится вдвое медленнее, чем тратится, и только под током. */
	public static final int RESERVE = 20 * 60 * 5;
	private static final int RESERVE_FILL = 2;
	private static final int STEP = 10;
	private static final int TAPE = 8;
	public static final int NAMES = 12;
	/** Предохранитель выбивает не чаще раза в десять минут */
	public static final int CALM = 20 * 60 * 10;
	/** Радиус комнаты выключателя и допуск по высоте */
	public static final int SWITCH_REACH = 10, SWITCH_HEIGHT = 4;
	/** Гул генератора слышат не только люди */
	public static final int HUM_NOISE = 14;

	/** Строка на ленте. text начинается с '#', если это служебное сообщение (ключ перевода). */
	public record Line(long time, String author, String text) {
	}

	public static final class Tower {
		public int id;
		private NightWatch watch;
		/** null - генератора нет, вышка мертва */
		public BlockPos generator;
		public final Set<BlockPos> terminals = new LinkedHashSet<>();
		public final Set<BlockPos> radios = new LinkedHashSet<>();
		public final Set<BlockPos> boxes = new LinkedHashSet<>();
		public final Set<BlockPos> switches = new LinkedHashSet<>();
		/** Лампы, погашенные выключателями */
		public final Set<BlockPos> dark = new LinkedHashSet<>();
		/** Праздничные огни среди ламп: выключатель комнаты их не трогает, у них свой щелчок */
		final Set<BlockPos> strings = new java.util.HashSet<>();
		/** Главный рубильник. Без щитка он всегда включён. */
		public boolean breaker = true;
		/** Выбило предохранитель */
		public boolean blown;
		/** Линия вдоль тропы замкнута у этого по счёту столбика: щиток выбивает, пока её не срастят или не рассветёт. 0 - цела */
		public int severed;
		public BlockPos severedAt;
		/** Раньше этого игрового времени снова не выбьет */
		private long calm;
		/** Сколько ещё раз моргнуть лампами */
		private int flicker;
		public boolean running;
		public int fuel;
		/** Сколько тиков рация и терминал ещё проживут без тока */
		public int reserve;
		public final List<Line> tape = new ArrayList<>();
		/** Чужая листва внутри кабины уже убрана: дальше игроки могут сажать что хотят */
		private boolean pruned;
		/** Что уже показано на блоках; null - кусок мира только что загрузился */
		private Boolean shown;
		/** Показано ли на рациях и терминалах, что они работают */
		private boolean talking;
		/** После мигания вернуть ровный свет */
		private boolean settle;
		private List<BlockPos> lamps;
		private float windows = 1;
		/** Раньше этого игрового времени Intruder генератор не тронет */
		private long cut;

		/** Генератор крутится: жжёт уголь и гудит, даже если рубильник выключен */
		public boolean engine() {
			return generator != null && running && fuel > 0;
		}

		/** Ток дошёл до приборов */
		public boolean alive() {
			return engine() && breaker && !blown && severed == 0;
		}

		/** Рация и терминал работают: от тока или от своего резерва */
		public boolean talks() {
			return (alive() || reserve > 0) && (watch == null || !watch.iced(id));
		}

		/** Резерв в минутах, с округлением вверх */
		public int minutes() {
			return Mth.positiveCeilDiv(reserve, 20 * 60);
		}

		/** Вышка для сети и сюжета, а не просто выключатель на стене */
		public boolean station() {
			return generator != null || !terminals.isEmpty() || !radios.isEmpty();
		}

		/** Кабина, а если терминала нет - что есть */
		public BlockPos at() {
			return !terminals.isEmpty() ? terminals.iterator().next() : !radios.isEmpty() ? radios.iterator().next()
					: generator != null ? generator : !boxes.isEmpty() ? boxes.iterator().next() : switches.iterator().next();
		}

		public int charge() {
			return Math.round(fuel * 100f / FULL);
		}

		private boolean empty() {
			return !station() && boxes.isEmpty() && switches.isEmpty();
		}
	}

	private final Map<Integer, Tower> towers = new TreeMap<>();
	private int nextId;
	private NightWatch watch;
	private long lastDayTime = -1;
	private StoryNet.Lights sent;

	public static Towers of(ServerLevel level) {
		Towers data = level.getDataStorage().computeIfAbsent(new Factory<>(Towers::new, Towers::load, null), "slaviki_story_towers");
		if (data.watch == null && level.dimension() == Level.OVERWORLD) {
			data.watch = NightWatch.of(level.getServer());
			data.towers.values().forEach(t -> t.watch = data.watch);
		}
		return data;
	}

	/** Рации той же живой сети, кроме самой этой. Пусто, если нет ни тока, ни резерва. Работает и для незагруженных вышек. */
	public static List<BlockPos> linked(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel server)) {
			return List.of();
		}
		Towers all = of(server);
		Tower own = all.byDevice(pos);
		if (own == null || !own.talks()) {
			return List.of();
		}
		List<BlockPos> radios = new ArrayList<>();
		for (Tower tower : all.net(own)) {
			tower.radios.stream().filter(radio -> !radio.equals(pos)).forEach(radios::add);
		}
		return radios;
	}

	public Collection<Tower> all() {
		return towers.values();
	}

	public Tower byDevice(BlockPos pos) {
		for (Tower tower : towers.values()) {
			if (pos.equals(tower.generator) || tower.terminals.contains(pos) || tower.radios.contains(pos)
					|| tower.boxes.contains(pos) || tower.switches.contains(pos)) {
				return tower;
			}
		}
		return null;
	}

	/** Вышка, в кабине или у подножия которой стоит эта точка */
	public Tower near(BlockPos pos, int radius) {
		return towers.values().stream().filter(tower -> tower.station() && flat(tower.at(), pos) <= radius)
				.min(Comparator.comparingDouble(tower -> flat(tower.at(), pos))).orElse(null);
	}

	private static double flat(BlockPos a, BlockPos b) {
		return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
	}

	/** Все живые вышки, до которых доходит связь, начиная с ближних; сама вышка первая. Мёртвая видит только себя. */
	public List<Tower> net(Tower from) {
		List<Tower> found = new ArrayList<>();
		found.add(from);
		if (!from.talks()) {
			return found;
		}
		ArrayDeque<Tower> queue = new ArrayDeque<>(found);
		while (!queue.isEmpty()) {
			Tower next = queue.poll();
			for (Tower other : towers.values()) {
				if (other.talks() && !found.contains(other) && flat(next.at(), other.at()) <= LINK) {
					found.add(other);
					queue.add(other);
				}
			}
		}
		return found;
	}

	/** Для терминала: сеть и молчащие соседи, до которых связь дошла бы */
	public List<Tower> silent(Tower from) {
		List<Tower> net = net(from);
		return towers.values().stream().filter(tower -> tower.station() && !net.contains(tower)
				&& net.stream().anyMatch(live -> flat(live.at(), tower.at()) <= LINK)).toList();
	}

	public long living() {
		return towers.values().stream().filter(Tower::alive).count();
	}

	// ---------- приборы появляются и исчезают ----------

	void join(ServerLevel level, BlockPos pos, BlockState state) {
		Tower tower = byDevice(pos);
		if (tower == null) {
			boolean generator = state.getBlock() instanceof GeneratorBlock;
			tower = towers.values().stream().filter(t -> away(t, pos) <= REACH && !(generator && t.generator != null))
					.min(Comparator.comparingDouble(t -> away(t, pos))).orElse(null);
			if (tower == null) {
				tower = new Tower();
				tower.watch = watch;
				tower.id = nextId++;
				towers.put(tower.id, tower);
			}
			if (generator) {
				tower.generator = pos.immutable();
			} else if (state.getBlock() instanceof RadioBlock) {
				tower.radios.add(pos.immutable());
			} else if (state.getBlock() instanceof FuseBoxBlock) {
				tower.boxes.add(pos.immutable());
			} else if (state.getBlock() instanceof LightSwitchBlock) {
				tower.switches.add(pos.immutable());
			} else {
				tower.terminals.add(pos.immutable());
			}
			setDirty();
		}
		tower.shown = null;
	}

	void forget(ServerLevel level, BlockPos pos, BlockState state) {
		Tower tower = byDevice(pos);
		if (tower == null) {
			return;
		}
		if (pos.equals(tower.generator)) {
			tower.generator = null;
			tower.running = false;
			tower.fuel = 0;
			Generator.spill(level, pos, state);
		}
		tower.terminals.remove(pos);
		tower.radios.remove(pos);
		if (tower.boxes.remove(pos) && tower.boxes.isEmpty()) {
			// щитка нет - нечем и выключить обратно
			tower.breaker = true;
			tower.blown = false;
		}
		if (tower.switches.remove(pos)) {
			tower.dark.removeIf(lamp -> tower.switches.stream().noneMatch(at -> covers(at, lamp)));
		}
		tower.shown = null;
		if (tower.empty()) {
			towers.remove(tower.id);
		}
		setDirty();
	}

	/** Насколько прибор далеко от вышки: от кабины или от генератора */
	private static double away(Tower tower, BlockPos pos) {
		double d = flat(tower.at(), pos);
		return tower.generator == null ? d : Math.min(d, flat(tower.generator, pos));
	}

	// ---------- электричество ----------

	private static boolean strung(BlockState state) {
		return state.getBlock() instanceof ru.slaviki.horror.story.yule.GarlandBlock || state.getBlock() instanceof ru.slaviki.horror.story.yule.TreeBlock;
	}

	/** Нитку гирлянды щёлкнули рукой: сеть это запомнит и не зажжёт её обратно */
	public void string(Collection<BlockPos> string, boolean on) {
		for (Tower tower : towers.values()) {
			for (BlockPos pos : string) {
				if (tower.lamps != null && tower.lamps.contains(pos)) {
					if (on) {
						tower.dark.remove(pos);
					} else {
						tower.dark.add(pos);
					}
					setDirty();
				}
			}
		}
	}

	/** Лампа в комнате этого выключателя */
	public static boolean covers(BlockPos sw, BlockPos lamp) {
		return flat(sw, lamp) <= SWITCH_REACH && Math.abs(sw.getY() - lamp.getY()) <= SWITCH_HEIGHT;
	}

	/** Почему у этой вышки нет тока; null - ток есть */
	public static Component why(ServerLevel level, Tower tower) {
		if (tower != null && tower.watch != null && tower.watch.iced(tower.id)) {
			return Component.translatable("watch.slaviki_story.ice.step");
		}
		if (tower != null && tower.alive()) {
			return null;
		}
		if (tower == null || tower.generator == null) {
			return message("no_generator");
		}
		if (ru.slaviki.horror.park.Atlas.live(level, tower.generator)) {
			List<Item> missing = Generator.missing(level.getBlockState(tower.generator));
			if (!missing.isEmpty()) {
				return Generator.needs(missing);
			}
		}
		if (tower.severed > 0 && tower.engine()) {
			return Component.translatable("message.slaviki_story.severed", tower.severed);
		}
		return message(tower.fuel <= 0 ? "no_fuel" : !tower.running ? "not_started" : tower.blown ? "blown" : "breaker_off");
	}

	private static Component message(String key) {
		return Component.translatable("message.slaviki_story." + key);
	}

	/** Дёрнуть рубильник. Включение заодно взводит выбитый предохранитель. */
	public void pull(ServerLevel level, Tower tower) {
		tower.breaker = !tower.breaker;
		if (tower.breaker) {
			tower.blown = false;
		}
		power(level, tower, StoryInit.BREAKER);
	}

	/** Обрыв на линии: post - столбик, number - какой он по счёту от вышки */
	public void sever(ServerLevel level, Tower tower, BlockPos post, int number) {
		tower.severed = number;
		tower.severedAt = post.immutable();
		ru.slaviki.horror.story.trail.Trails.cut(level, post, true);
		power(level, tower, StoryInit.BLOWN);
		write(level, tower, "", "#line " + number);
		setDirty();
	}

	/** Срастили провод у этого столбика. true - это и был обрыв */
	public boolean splice(ServerLevel level, BlockPos post) {
		boolean found = false;
		for (Tower tower : towers.values()) {
			if (tower.severed > 0 && post.equals(tower.severedAt)) {
				tower.severed = 0;
				tower.severedAt = null;
				power(level, tower, StoryInit.BREAKER);
				setDirty();
				found = true;
			}
		}
		if (ru.slaviki.horror.park.Atlas.live(level, post)) {
			ru.slaviki.horror.story.trail.Trails.cut(level, post, false);
		}
		return found;
	}

	/** Не пошли чинить - к рассвету ток вернётся сам */
	private void dawn(ServerLevel level) {
		long time = Math.floorMod(level.getDayTime(), 24000L);
		if (level.getGameTime() % 40 == 9 && (time > 23000 || time < 11000)) {
			for (Tower tower : List.copyOf(towers.values())) {
				if (tower.severed > 0 && (level != level.getServer().overworld() || !Cases.of(level.getServer()).line(tower.severedAt))) {
					splice(level, tower.severedAt);
				}
			}
		}
	}

	/** Новый предохранитель вместо выбитого */
	public boolean mend(ServerLevel level, Tower tower) {
		if (!tower.blown) {
			return false;
		}
		tower.blown = false;
		power(level, tower, StoryInit.PART);
		return true;
	}

	/** Выбить предохранитель, если есть что выбивать и давно не выбивало */
	public boolean blow(ServerLevel level, Tower tower) {
		long now = level.getGameTime();
		if (tower.boxes.isEmpty() || !tower.alive() || now < tower.calm) {
			return false;
		}
		tower.calm = now + CALM;
		tower.blown = true;
		power(level, tower, StoryInit.BLOWN);
		return true;
	}

	private void power(ServerLevel level, Tower tower, SoundEvent sound) {
		tower.flicker = 3;
		for (BlockPos pos : tower.boxes) {
			if (ru.slaviki.horror.park.Atlas.live(level, pos)) {
				level.playSound(null, pos, sound, SoundSource.BLOCKS, 1, 1);
			}
		}
		setDirty();
		show(level, tower);
	}

	/** Щёлкнул выключатель: горит хоть одна лампа комнаты - гасим все, иначе зажигаем все */
	public void toggle(ServerLevel level, Tower tower, BlockPos sw) {
		rescan(level, tower);
		List<BlockPos> room = tower.lamps.stream().filter(lamp -> covers(sw, lamp) && !tower.strings.contains(lamp)).toList();
		if (room.isEmpty()) {
			BlockState state = level.getBlockState(sw);
			level.setBlock(sw, state.cycle(LightSwitchBlock.ON), 3);
		} else if (room.stream().anyMatch(lamp -> !tower.dark.contains(lamp))) {
			tower.dark.addAll(room);
		} else {
			room.forEach(tower.dark::remove);
		}
		// положение всех тумблеров правим до показа, иначе старое "выключено" погасит комнату обратно
		switches(level, tower);
		tower.shown = null;
		setDirty();
		show(level, tower);
	}

	// ---------- жизнь сети ----------

	void tick(ServerLevel level) {
		dawn(level);
		if (level.getGameTime() % STEP != 0 || towers.isEmpty()) {
			return;
		}
		long now = level.getDayTime();
		// ночь могли проспать: уголь сгорел и за это время, но не больше суток за раз
		int passed = lastDayTime < 0 ? 0 : (int) Math.clamp(now - lastDayTime, 0, 24000);
		lastDayTime = now;
		burn(level, passed);
		long time = level.getGameTime();
		if (time % 20 == 0) {
			StoryNet.Lights lights = new StoryNet.Lights(lights(level));
			// новичок и сменивший мир тоже должны узнать, поэтому раз в пять секунд шлём и без перемен
			if (!lights.equals(sent) || time % 100 == 0) {
				sent = lights;
				level.players().forEach(player -> StoryNet.send(player, lights));
			}
		}
		for (Tower tower : towers.values()) {
			if (tower.engine() && ru.slaviki.horror.park.Atlas.live(level, tower.generator)) {
				if (time % 40 == 0) {
					// громкость 1.5 даёт слышимость 24 блока
					level.playSound(null, tower.generator, StoryInit.HUM, SoundSource.BLOCKS, 1.5f, .9f + level.random.nextFloat() * .1f);
				}
				if (time % 100 == 0) {
					Noise.make(level, tower.generator.getCenter(), null, HUM_NOISE);
				}
			}
			// в бурю мачта стонет сама, поэтому стон ещё не значит, что на вышке кто-то есть
			if (time % 200 == 0 && level.isThundering() && level.random.nextInt(5) == 0 && tower.generator != null && ru.slaviki.horror.park.Atlas.live(level, tower.generator)) {
				level.playSound(null, tower.generator, StoryInit.MAST, SoundSource.BLOCKS, 1.5f, .85f + level.random.nextFloat() * .15f);
			}
			if (time % 200 == 0) {
				surge(level, tower);
			}
			if (tower.flicker > 0) {
				tower.flicker--;
			}
			show(level, tower);
		}
	}

	/** Гроза и гость рядом со щитком изредка выбивают предохранитель */
	private void surge(ServerLevel level, Tower tower) {
		for (BlockPos pos : tower.boxes) {
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && (level.isThundering() && level.random.nextInt(30) == 0
					|| Threats.interference(level, pos.getCenter()) > .75f && level.random.nextInt(6) == 0)) {
				blow(level, tower);
				return;
			}
		}
	}

	static int capacity(ServerLevel level) {
		return Cases.of(level.getServer()).has(Gift.RESERVE) ? RESERVE * 2 : RESERVE;
	}

	private static boolean lightsOn(ServerLevel level, Tower tower) {
		return tower.alive() || !tower.engine() && tower.breaker && !tower.blown && tower.severed == 0
				&& tower.reserve > 0 && capacity(level) > RESERVE;
	}

	/** Прошло ticks игрового времени */
	public void burn(ServerLevel level, int ticks) {
		if (ticks <= 0) {
			return;
		}
		int capacity = capacity(level);
		for (Tower tower : towers.values()) {
			// уголь мог кончиться посреди проспанной ночи: дальше рация жила уже на резерве
			int worked = tower.engine() ? Math.min(ticks, tower.fuel) : 0;
			int fed = tower.alive() ? worked : 0;
			int reserve = Math.max(0, Math.min(capacity, tower.reserve + fed * (capacity / RESERVE) / RESERVE_FILL) - (ticks - fed));
			if (reserve != tower.reserve) {
				tower.reserve = reserve;
				setDirty();
			}
			if (worked > 0) {
				tower.fuel -= worked;
				if (tower.fuel == 0) {
					write(level, tower, "", "#out");
					stop(level, tower);
				}
				setDirty();
			}
		}
	}

	void start(ServerLevel level, Tower tower) {
		tower.running = true;
		write(level, tower, "", "#up");
		setDirty();
		show(level, tower);
	}

	public void stop(ServerLevel level, Tower tower) {
		tower.running = false;
		setDirty();
		show(level, tower);
	}

	public void write(ServerLevel level, Tower tower, String author, String text) {
		write(level, tower, level.getDayTime(), author, text);
	}

	/** Запись о том, что было раньше */
	public void write(ServerLevel level, Tower tower, long time, String author, String text) {
		tower.tape.add(new Line(time, author, text));
		while (tower.tape.size() > TAPE) {
			tower.tape.removeFirst();
		}
		setDirty();
	}

	private void prune(ServerLevel level, Tower tower) {
		BlockPos at = tower.at();
		if (!tower.pruned && level.hasChunksAt(at.offset(-20, 0, -20), at.offset(20, 0, 20))) {
			tower.pruned = true;
			PlacePiece piece = Sites.piece(level, at, Sites.TOWERS);
			if (piece != null) {
				piece.prune(level);
			}
			setDirty();
		}
	}

	/** Привести блоки в соответствие с сетью, когда они загружены */
	void show(ServerLevel level, Tower tower) {
		prune(level, tower);
		devices(level, tower);
		boolean on = lightsOn(level, tower);
		boolean talks = tower.talks();
		if (tower.shown == null || tower.talking != talks) {
			lit(level, tower.terminals, talks);
			lit(level, tower.radios, talks);
			tower.talking = talks;
		}
		boolean changed = tower.shown == null || tower.shown != on;
		// лампы могли поставить уже при свете; чужие без генератора не трогаем
		boolean rescan = tower.generator != null && level.getGameTime() % 100 == 0;
		if (!changed && !rescan && tower.flicker == 0 && !tower.settle) {
			return;
		}
		BlockPos centre = tower.at();
		if (changed || rescan) {
			if (changed) {
				lit(level, tower.boxes, on);
				tower.shown = on;
			}
			if (!ru.slaviki.horror.park.Atlas.live(level, centre)) {
				tower.shown = null;
				return;
			}
			rescan(level, tower);
			switches(level, tower);
		}
		// после щелчка рубильника лампы один раз проседают
		boolean dip = tower.flicker == 2;
		tower.settle = tower.flicker > 0;
		boolean glow = on != dip;
		for (BlockPos pos : tower.lamps) {
			if (!ru.slaviki.horror.park.Atlas.live(level, pos)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			boolean lamp = glow && !tower.dark.contains(pos);
			if (state.getBlock() instanceof CopperBulbBlock && state.getValue(CopperBulbBlock.LIT) != lamp) {
				level.setBlock(pos, state.setValue(CopperBulbBlock.LIT, lamp), 3);
			}
		}
	}

	/** Генератор, щиток и тумблеры показывают своё состояние */
	private void devices(ServerLevel level, Tower tower) {
		BlockPos at = tower.generator;
		if (at != null && ru.slaviki.horror.park.Atlas.live(level, at) && level.getBlockState(at).getBlock() instanceof GeneratorBlock) {
			BlockState state = level.getBlockState(at);
			update(level, at, state, state.setValue(DeviceBlock.LIT, tower.engine())
					.setValue(GeneratorBlock.FUEL, Math.min(4, Mth.positiveCeilDiv(tower.fuel * 4, FULL))));
		}
		for (BlockPos pos : tower.boxes) {
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && level.getBlockState(pos).getBlock() instanceof FuseBoxBlock) {
				BlockState state = level.getBlockState(pos);
				update(level, pos, state, state.setValue(FuseBoxBlock.ON, tower.breaker).setValue(FuseBoxBlock.BLOWN, tower.blown));
			}
		}
	}

	/** Заново найти лампы; новая лампа в погашенной комнате тоже не горит */
	private static void rescan(ServerLevel level, Tower tower) {
		Set<BlockPos> before = tower.lamps == null ? Set.of() : Set.copyOf(tower.lamps);
		tower.lamps = lamps(level, tower);
		tower.windows = windows(level, tower);
		tower.strings.clear();
		tower.lamps.stream().filter(lamp -> strung(level.getBlockState(lamp))).forEach(tower.strings::add);
		for (BlockPos sw : tower.switches) {
			if (ru.slaviki.horror.park.Atlas.live(level, sw) && level.getBlockState(sw).getBlock() instanceof LightSwitchBlock && !level.getBlockState(sw).getValue(LightSwitchBlock.ON)) {
				tower.lamps.stream().filter(lamp -> !before.contains(lamp) && covers(sw, lamp) && !tower.strings.contains(lamp)).forEach(tower.dark::add);
			}
		}
	}

	/** Положение тумблеров: вниз, если вся комната погашена */
	private static void switches(ServerLevel level, Tower tower) {
		for (BlockPos sw : tower.switches) {
			if (!ru.slaviki.horror.park.Atlas.live(level, sw) || !(level.getBlockState(sw).getBlock() instanceof LightSwitchBlock)) {
				continue;
			}
			List<BlockPos> room = tower.lamps.stream().filter(lamp -> covers(sw, lamp) && !tower.strings.contains(lamp)).toList();
			if (!room.isEmpty()) {
				BlockState state = level.getBlockState(sw);
				update(level, sw, state, state.setValue(LightSwitchBlock.ON, room.stream().anyMatch(lamp -> !tower.dark.contains(lamp))));
			}
		}
	}

	private static void update(ServerLevel level, BlockPos pos, BlockState was, BlockState now) {
		if (was != now) {
			level.setBlock(pos, now, 3);
		}
	}

	private static void lit(ServerLevel level, Set<BlockPos> all, boolean on) {
		for (BlockPos pos : all) {
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && level.getBlockState(pos).getBlock() instanceof DeviceBlock) {
				BlockState state = level.getBlockState(pos);
				update(level, pos, state, state.setValue(DeviceBlock.LIT, on));
			}
		}
	}

	private static Iterable<BlockPos> cabin(BlockPos centre) {
		return BlockPos.betweenClosed(centre.offset(-12, -5, -12), centre.offset(12, 11, 12));
	}

	/** Лампы кабины и комнат всех выключателей и щитков */
	private static List<BlockPos> lamps(ServerLevel level, Tower tower) {
		Set<BlockPos> lamps = new LinkedHashSet<>();
		bulbs(level, cabin(tower.at()), lamps);
		if (tower.generator != null) {
			bulbs(level, BlockPos.betweenClosed(tower.generator.offset(-3, -1, -3), tower.generator.offset(3, 4, 3)), lamps);
			// фонари вдоль лестницы: от земли до кабины
			BlockPos top = tower.at();
			if (flat(top, tower.generator) <= 16 && top.getY() - tower.generator.getY() > 5) {
				bulbs(level, BlockPos.betweenClosed(top.getX() - 10, tower.generator.getY() - 6, top.getZ() - 10, top.getX() + 10, top.getY() - 6, top.getZ() + 10), lamps);
			}
		}
		for (Set<BlockPos> rooms : List.of(tower.switches, tower.boxes)) {
			for (BlockPos at : rooms) {
				bulbs(level, BlockPos.betweenClosed(at.offset(-SWITCH_REACH, -SWITCH_HEIGHT, -SWITCH_REACH),
						at.offset(SWITCH_REACH, SWITCH_HEIGHT, SWITCH_REACH)), lamps);
			}
		}
		return new ArrayList<>(lamps);
	}

	/** Какая доля окон открыта: закрытые ставни видно и с соседней вышки */
	private static float windows(ServerLevel level, Tower tower) {
		int all = 0, open = 0;
		for (BlockPos pos : BlockPos.betweenClosed(tower.at().offset(-7, 0, -7), tower.at().offset(7, 3, 7))) {
			if (!ru.slaviki.horror.park.Atlas.live(level, pos)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof ShutterBlock) {
				all++;
				open += state.getValue(ShutterBlock.OPEN) ? 1 : 0;
			}
		}
		return all == 0 ? 1 : open / (float) all;
	}

	/** Свет вышек для тех, кто смотрит издалека: яркость 0..1, отрицательная - лампы дрожат, рядом кто-то есть */
	public Map<BlockPos, Float> lights(ServerLevel level) {
		Map<BlockPos, Float> lights = new java.util.HashMap<>();
		for (Tower tower : towers.values()) {
			if (!lightsOn(level, tower) || !tower.station() || tower.lamps != null && !tower.lamps.isEmpty() && tower.dark.containsAll(tower.lamps)) {
				continue;
			}
			float bright = .3f + .7f * tower.windows;
			boolean uneasy = ru.slaviki.horror.park.Atlas.live(level, tower.at()) && Threats.interference(level, tower.at().getCenter()) > .2f;
			lights.put(tower.at(), uneasy ? -bright : bright);
		}
		return lights;
	}

	/** Чужая рука заглушила генератор. Не чаще раза в полтора дня, иначе это не страшно, а утомительно. */
	public boolean cut(ServerLevel level, Tower tower) {
		if (!tower.engine() || !cuttable(level, tower)) {
			return false;
		}
		tower.cut = level.getGameTime() + 36000;
		stop(level, tower);
		write(level, tower, "", "#cut");
		level.playSound(null, tower.generator, StoryInit.STOP, SoundSource.BLOCKS, 2, .6f);
		return true;
	}

	public static boolean cuttable(ServerLevel level, Tower tower) {
		return level.getGameTime() >= tower.cut;
	}

	private static void bulbs(ServerLevel level, Iterable<BlockPos> area, Set<BlockPos> into) {
		for (BlockPos pos : area) {
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && level.getBlockState(pos).getBlock() instanceof CopperBulbBlock) {
				into.add(pos.immutable());
			}
		}
	}

	/** Кто сейчас в кабине */
	public static List<String> inside(ServerLevel level, Tower tower) {
		BlockPos at = tower.at();
		return level.players().stream().filter(player -> !player.isSpectator() && flat(player.blockPosition(), at) <= 8
				&& Math.abs(player.getY() - at.getY()) <= 5).map(ServerPlayer::getScoreboardName).toList();
	}

	// ---------- сохранение ----------

	private static ListTag positions(Collection<BlockPos> all) {
		ListTag list = new ListTag();
		all.forEach(pos -> list.add(net.minecraft.nbt.LongTag.valueOf(pos.asLong())));
		return list;
	}

	private static void positions(ListTag list, Set<BlockPos> into) {
		list.forEach(tag -> into.add(BlockPos.of(((net.minecraft.nbt.LongTag) tag).getAsLong())));
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ListTag list = new ListTag();
		for (Tower tower : towers.values()) {
			CompoundTag t = new CompoundTag();
			t.putInt("Id", tower.id);
			if (tower.generator != null) {
				t.putLong("Generator", tower.generator.asLong());
			}
			t.put("Terminals", positions(tower.terminals));
			t.put("Radios", positions(tower.radios));
			t.put("Boxes", positions(tower.boxes));
			t.put("Switches", positions(tower.switches));
			t.put("Dark", positions(tower.dark));
			t.putBoolean("BreakerOff", !tower.breaker);
			t.putBoolean("Blown", tower.blown);
			if (tower.severed > 0) {
				t.putInt("Severed", tower.severed);
				t.putLong("SeveredAt", tower.severedAt.asLong());
			}
			t.putLong("Calm", tower.calm);
			t.putLong("Cut", tower.cut);
			t.putBoolean("Running", tower.running);
			t.putInt("Fuel", tower.fuel);
			t.putInt("Reserve", tower.reserve);
			t.putBoolean("Pruned", tower.pruned);
			ListTag tape = new ListTag();
			for (Line line : tower.tape) {
				tape.add(line(line));
			}
			t.put("Tape", tape);
			list.add(t);
		}
		tag.put("Towers", list);
		tag.putInt("Next", nextId);
		tag.putLong("DayTime", lastDayTime);
		return tag;
	}

	static CompoundTag line(Line line) {
		CompoundTag l = new CompoundTag();
		l.putLong("Time", line.time);
		l.putString("Author", line.author);
		l.putString("Text", line.text);
		return l;
	}

	public static Towers load(CompoundTag tag, HolderLookup.Provider registries) {
		Towers data = new Towers();
		for (Tag each : tag.getList("Towers", Tag.TAG_COMPOUND)) {
			CompoundTag t = (CompoundTag) each;
			Tower tower = new Tower();
			tower.id = t.getInt("Id");
			tower.generator = t.contains("Generator") ? BlockPos.of(t.getLong("Generator")) : null;
			positions(t.getList("Terminals", Tag.TAG_LONG), tower.terminals);
			positions(t.getList("Radios", Tag.TAG_LONG), tower.radios);
			positions(t.getList("Boxes", Tag.TAG_LONG), tower.boxes);
			positions(t.getList("Switches", Tag.TAG_LONG), tower.switches);
			positions(t.getList("Dark", Tag.TAG_LONG), tower.dark);
			tower.breaker = !t.getBoolean("BreakerOff");
			tower.blown = t.getBoolean("Blown");
			tower.severed = t.getInt("Severed");
			tower.severedAt = tower.severed > 0 ? BlockPos.of(t.getLong("SeveredAt")) : null;
			tower.calm = t.getLong("Calm");
			tower.cut = t.getLong("Cut");
			tower.running = t.getBoolean("Running");
			tower.fuel = t.getInt("Fuel");
			// мир до версии 1.0: где генератор уже работал, резерв успел бы накопиться
			tower.reserve = t.contains("Reserve") ? Math.clamp(t.getInt("Reserve"), 0, RESERVE * 2) : tower.running && tower.fuel > 0 ? RESERVE : 0;
			tower.pruned = t.getBoolean("Pruned");
			for (Tag line : t.getList("Tape", Tag.TAG_COMPOUND)) {
				CompoundTag l = (CompoundTag) line;
				tower.tape.add(new Line(l.getLong("Time"), l.getString("Author"), l.getString("Text")));
			}
			if (!tower.empty()) {
				data.towers.put(tower.id, tower);
			}
		}
		data.nextId = tag.getInt("Next");
		data.lastDayTime = tag.contains("DayTime") ? tag.getLong("DayTime") : -1;
		return data;
	}
}
