package ru.slaviki.horror.intruder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Night;

/**
 * Память второй главы: на чём ездят, кто за рулём, какой дорогой, где второй дом, и что он сам оставил на дорогах и дверях.
 * Отдельно от {@link Memory}: старый мир открывается без переноса, файла просто ещё нет.
 */
public final class Roadbook extends SavedData {
	/** Сцен второй главы за ночь: остальное время ночи принадлежит старым */
	static final int MOST = 2;
	/** Дорога становится привычкой: столько поездок и столько дней с первой */
	static final int TRIPS = 3, WEEK = 7;
	private static final int FORGETS = 14, MILE = 120;
	/** Второй дом: столько раз по десять секунд провели под той крышей ночью */
	static final int SETTLED = 60;
	private static final int TREE_LIVES = 4;

	/** Дорога, которой ездит человек */
	static final class Route {
		int trips;
		long first, last;
	}

	static final class Driver {
		/** Вид машины -> сколько раз по десять секунд был за рулём */
		final Map<String, Integer> drove = new HashMap<>();
		final Map<String, Route> roads = new HashMap<>();

		int wheel() {
			return drove.values().stream().mapToInt(n -> n).sum();
		}
	}

	/** Дом вне базы */
	static final class Nest {
		BlockPos at;
		int nights;
		long last;
	}

	record Tree(long day, List<BlockPos> blocks) {
	}

	private final Map<UUID, Driver> drivers = new HashMap<>();
	private final Map<Long, Nest> nests = new HashMap<>();
	final List<Tree> trees = new ArrayList<>();
	/** Фигура под снегом: изголовье. null - её нет */
	BlockPos drift;
	/** Отметка мелом на двери: где, в какую ночь, и ночь, когда число исправили */
	BlockPos chalk;
	long chalkOf = -1, passes = -1;
	/** Ночь, до конца которой он сыт */
	private long fed = -1;
	private long night = -1;
	private int scenes;
	private long hitchOf = -1;
	private int hitch;

	// ---------- только на этот запуск ----------

	private static final class Live {
		final ArrayDeque<Vec3> trail = new ArrayDeque<>();
		String road = "";
		double gone;
		UUID car;
	}

	/** Точек колеи помнит столько, через два блока: метров сто двадцать */
	private static final int TRAIL = 60;
	private final Map<UUID, Live> live = new HashMap<>();
	/** Машина -> тик, когда на ней в последний раз кто-то сидел */
	private final Map<UUID, Long> used = new HashMap<>();

	public static Roadbook of(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Roadbook::new, Roadbook::load, null), "slaviki_roadbook");
	}

	/** Ночь не делится полуночью: новая начинается до зимних сумерек */
	static long tonight(ServerLevel level) {
		return Night.day(level.getDayTime() - 9000);
	}

	/** Пять раз в секунду от режиссёра: кто едет и где */
	void watch(ServerLevel level) {
		long now = level.getGameTime(), day = Night.day(level.getDayTime());
		for (ServerPlayer player : level.players()) {
			Live one = live.computeIfAbsent(player.getUUID(), id -> new Live());
			Wheels.Car car = player.isSpectator() ? null : Wheels.ridden(player);
			if (car == null) {
				one.road = "";
				one.gone = 0;
				continue;
			}
			used.put(car.body().getUUID(), now);
			one.car = car.body().getUUID();
			Vec3 at = car.at(), last = one.trail.peekLast();
			double step = last == null ? 0 : at.distanceTo(last);
			if (last == null || step >= 2) {
				if (step > 24) {
					one.trail.clear();      // перенесло: колея тут не продолжается
				}
				one.trail.addLast(at);
				while (one.trail.size() > TRAIL) {
					one.trail.removeFirst();
				}
				if (Wheels.drives(player) && step <= 24) {
					drives(player.getUUID(), one, at, step, day);
				}
			}
			if (now % 200 < 4 && Wheels.drives(player)) {
				driver(player.getUUID()).drove.merge(car.kind(), 1, Integer::sum);
				setDirty();
			}
		}
		if (now % 200 < 4) {
			settle(level, day);
		}
	}

	private void drives(UUID who, Live one, Vec3 at, double step, long day) {
		Ways.Lane lane = Ways.park(at) ? Ways.lane(at, 2) : null;
		if (lane == null || !lane.name().equals(one.road)) {
			one.road = lane == null ? "" : lane.name();
			one.gone = 0;
			return;
		}
		double was = one.gone;
		one.gone += step;
		if (was < MILE && one.gone >= MILE) {
			drove(who, lane.name(), day);
		}
	}

	/** Проехал по этой дороге всерьёз. Туда и обратно в один день - две поездки */
	void drove(UUID who, String road, long day) {
		Route route = driver(who).roads.computeIfAbsent(road, key -> new Route());
		if (route.trips == 0 || day - route.last > FORGETS) {
			route.first = day;
			route.trips = 0;
		}
		route.trips++;
		route.last = day;
		setDirty();
	}

	/** Где ночуют вне базы: под крышей, в парке, в темноте */
	private void settle(ServerLevel level, long day) {
		if (Night.daylight(level.getDayTime()) > .25f) {
			return;
		}
		Director director = Director.current();
		for (ServerPlayer player : level.players()) {
			House house = director == null || director.level() != level ? null : director.home(player);
			if (player.isSpectator() || house == null || !Stage.holds(house, player) || !Ways.park(player.position())) {
				continue;
			}
			sleeps(BlockPos.containing(house.bounds.getCenter()), day);
		}
	}

	void sleeps(BlockPos house, long day) {
		Nest nest = nests.values().stream().filter(one -> one.at.closerThan(house, 20)).findFirst().orElse(null);
		if (nest == null) {
			nest = new Nest();
			nest.at = house.immutable();
			nests.put(house.asLong(), nest);
		}
		nest.nights++;
		nest.last = day;
		nests.values().removeIf(one -> day - one.last > FORGETS);
		setDirty();
	}

	Driver driver(UUID who) {
		return drivers.computeIfAbsent(who, id -> new Driver());
	}

	/** Второй дом: где чаще всего ночуют в парке. null - ещё не обжились */
	BlockPos second() {
		return nests.values().stream().filter(nest -> nest.nights >= SETTLED).max(Comparator.comparingInt(nest -> nest.nights)).map(nest -> nest.at).orElse(null);
	}

	/** Дорога, на которой он уже умеет ждать этого человека: неделя прошла, а ездят всё там же */
	boolean habit(UUID who, String road, long day) {
		Route route = drivers.containsKey(who) ? driver(who).roads.get(road) : null;
		return route != null && route.trips >= TRIPS && day - route.first >= WEEK && day - route.last <= FORGETS;
	}

	/** Колея этого человека, от старых точек к свежим */
	List<Vec3> trail(ServerPlayer who) {
		Live one = live.get(who.getUUID());
		return one == null ? List.of() : List.copyOf(one.trail);
	}

	/** Куда он едет: по последним точкам колеи, а без них - куда смотрит */
	Vec3 heading(ServerPlayer who) {
		List<Vec3> trail = trail(who);
		Vec3 way = trail.size() < 4 || trail.getLast().distanceTo(who.position()) > 12 ? Vec3.ZERO : trail.getLast().subtract(trail.get(trail.size() - 4)).multiply(1, 0, 1);
		if (way.lengthSqr() > 1) {
			return way.normalize();
		}
		Wheels.Car car = Wheels.ridden(who);
		return car == null ? Vec3.directionFromRotation(0, who.getYRot()) : car.forward();
	}

	/** Машина, из которой недавно вышли и ушли дальше gap блоков; никто на неё не смотрит. null - такой нет */
	Wheels.Car parked(ServerLevel level, ServerPlayer target, double gap, boolean force) {
		long now = level.getGameTime();
		Wheels.Car best = null;
		int habit = -1;
		for (Wheels.Car car : Wheels.near(level, target.position(), 72)) {
			// из двух берёт ту, на которой этот человек ездит чаще
			int drove = driver(target.getUUID()).drove.getOrDefault(car.kind(), 0);
			if (drove > habit && car.empty() && (force || now - used.getOrDefault(car.body().getUUID(), Long.MIN_VALUE / 2) < 20 * 60 * 30)
					&& Sight.nearest(level, car.at()) > gap && !Sight.anyoneSees(level, car.at())) {
				best = car;
				habit = drove;
			}
		}
		return best;
	}

	// ---------- его ночь ----------

	private void turn(ServerLevel level) {
		long now = tonight(level);
		if (now != night) {
			night = now;
			scenes = 0;
			setDirty();
		}
	}

	/** Можно ли сейчас играть сцену второй главы рядом с этим человеком */
	boolean opens(ServerLevel level, ServerPlayer target) {
		turn(level);
		return scenes < MOST && Ways.open(target);
	}

	/** Сыграна одна. Второе и третье появление попутчика - та же самая сцена */
	void played(ServerLevel level) {
		turn(level);
		scenes++;
		setDirty();
	}

	int scenes(ServerLevel level) {
		turn(level);
		return scenes;
	}

	/** Сколько раз попутчик уже стоял у дороги этой ночью */
	int hitch(ServerLevel level) {
		return hitchOf == tonight(level) ? hitch : 0;
	}

	void hitched(ServerLevel level, int turn) {
		hitchOf = tonight(level);
		hitch = turn;
		setDirty();
	}

	/** Накормили: до утра никого не тронет */
	void feed(ServerLevel level) {
		fed = tonight(level);
		setDirty();
	}

	boolean fed(ServerLevel level) {
		return fed == tonight(level) && Night.daylight(level.getDayTime()) < .6f;
	}

	/** Написал число на двери */
	void marked(ServerLevel level, BlockPos at) {
		chalk = at.immutable();
		chalkOf = tonight(level);
		setDirty();
	}

	/** Число на двери сошлось: этот дом он сегодня пройдёт мимо */
	boolean passes(ServerLevel level, ServerPlayer target) {
		return chalk != null && passes == tonight(level) && target.blockPosition().closerThan(chalk, 24);
	}

	/** Исправили: верно или снова нет */
	void counted(ServerLevel level, BlockPos at, boolean right) {
		if (at.equals(chalk)) {
			passes = right ? tonight(level) : -1;
			setDirty();
		}
	}

	/** Во сколько раз охотнее он берётся за сцену: ждёт на знакомой дороге и ходит ко второму дому */
	double pull(ServerLevel level, ServerPlayer target, String trick) {
		if (Trick.ROADS.contains(trick)) {
			Ways.Lane lane = Ways.lane(target.position(), 6);
			int wheel = driver(target.getUUID()).wheel();
			// того, кто всегда за рулём, он знает лучше пассажира
			return (lane != null && habit(target.getUUID(), lane.name(), Night.day(level.getDayTime())) ? 2.6 : 1) * (1 + Math.min(.4, wheel / 400.));
		}
		BlockPos second = second();
		return second != null && second.closerThan(target.blockPosition(), 28) ? 1.7 : 1;
	}

	/** Лежит ли ещё хоть одно дерево поперёк дороги. Старые и разобранные забывает */
	boolean blocked(ServerLevel level) {
		long day = Night.day(level.getDayTime());
		if (trees.removeIf(tree -> day - tree.day > TREE_LIVES || ru.slaviki.horror.park.Atlas.live(level, tree.blocks.getFirst()) && tree.blocks.stream().noneMatch(pos -> Props.trunk(level.getBlockState(pos))))) {
			setDirty();
		}
		return !trees.isEmpty();
	}

	String report(ServerLevel level) {
		String kinds = drivers.values().stream().flatMap(one -> one.drove.entrySet().stream()).collect(java.util.stream.Collectors.groupingBy(Map.Entry::getKey, java.util.TreeMap::new,
				java.util.stream.Collectors.summingInt(Map.Entry::getValue))).toString();
		Set<String> habits = new HashSet<>();
		drivers.forEach((who, one) -> one.roads.keySet().stream().filter(road -> habit(who, road, Night.day(level.getDayTime()))).forEach(habits::add));
		BlockPos second = second();
		return "сцен главы за ночь " + scenes(level) + " из " + MOST + ", ездят " + kinds + ", ждёт на " + habits + ", второй дом " + (second == null ? "не знает" : second.toShortString())
				+ (fed(level) ? ", сыт" : "") + (trees.isEmpty() ? "" : ", завалов " + trees.size());
	}

	// ---------- запись ----------

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		CompoundTag all = new CompoundTag();
		drivers.forEach((id, one) -> {
			CompoundTag drove = new CompoundTag(), roads = new CompoundTag(), both = new CompoundTag();
			one.drove.forEach(drove::putInt);
			one.roads.forEach((name, route) -> roads.putLongArray(name, new long[]{route.trips, route.first, route.last}));
			both.put("drove", drove);
			both.put("roads", roads);
			all.put(id.toString(), both);
		});
		tag.put("drivers", all);
		ListTag homes = new ListTag();
		nests.values().forEach(nest -> {
			CompoundTag one = new CompoundTag();
			one.putLong("at", nest.at.asLong());
			one.putInt("nights", nest.nights);
			one.putLong("last", nest.last);
			homes.add(one);
		});
		tag.put("nests", homes);
		ListTag logs = new ListTag();
		trees.forEach(tree -> {
			CompoundTag one = new CompoundTag();
			one.putLong("day", tree.day);
			one.putLongArray("blocks", tree.blocks.stream().mapToLong(BlockPos::asLong).toArray());
			logs.add(one);
		});
		tag.put("trees", logs);
		if (drift != null) {
			tag.putLong("drift", drift.asLong());
		}
		if (chalk != null) {
			tag.putLong("chalk", chalk.asLong());
		}
		tag.putLongArray("nightly", new long[]{night, scenes, hitchOf, hitch, fed, chalkOf, passes});
		return tag;
	}

	static Roadbook load(CompoundTag tag, HolderLookup.Provider registries) {
		Roadbook book = new Roadbook();
		CompoundTag all = tag.getCompound("drivers");
		for (String id : all.getAllKeys()) {
			Driver one = book.driver(UUID.fromString(id));
			CompoundTag drove = all.getCompound(id).getCompound("drove"), roads = all.getCompound(id).getCompound("roads");
			drove.getAllKeys().forEach(kind -> one.drove.put(kind, drove.getInt(kind)));
			for (String name : roads.getAllKeys()) {
				long[] numbers = roads.getLongArray(name);
				if (numbers.length == 3) {
					Route route = new Route();
					route.trips = (int) numbers[0];
					route.first = numbers[1];
					route.last = numbers[2];
					one.roads.put(name, route);
				}
			}
		}
		for (Tag each : tag.getList("nests", Tag.TAG_COMPOUND)) {
			CompoundTag one = (CompoundTag) each;
			Nest nest = new Nest();
			nest.at = BlockPos.of(one.getLong("at"));
			nest.nights = one.getInt("nights");
			nest.last = one.getLong("last");
			book.nests.put(nest.at.asLong(), nest);
		}
		for (Tag each : tag.getList("trees", Tag.TAG_COMPOUND)) {
			long[] blocks = ((CompoundTag) each).getLongArray("blocks");
			if (blocks.length > 0) {
				book.trees.add(new Tree(((CompoundTag) each).getLong("day"), java.util.Arrays.stream(blocks).mapToObj(BlockPos::of).toList()));
			}
		}
		book.drift = tag.contains("drift") ? BlockPos.of(tag.getLong("drift")) : null;
		book.chalk = tag.contains("chalk") ? BlockPos.of(tag.getLong("chalk")) : null;
		long[] nightly = tag.getLongArray("nightly");
		if (nightly.length == 7) {
			book.night = nightly[0];
			book.scenes = (int) nightly[1];
			book.hitchOf = nightly[2];
			book.hitch = (int) nightly[3];
			book.fed = nightly[4];
			book.chalkOf = nightly[5];
			book.passes = nightly[6];
		}
		return book;
	}

	/** Для тестов: чистая книга, будто глава только началась */
	void clear() {
		drivers.clear();
		nests.clear();
		trees.clear();
		live.clear();
		used.clear();
		drift = chalk = null;
		night = hitchOf = fed = chalkOf = passes = -1;
		scenes = hitch = 0;
		setDirty();
	}
}
