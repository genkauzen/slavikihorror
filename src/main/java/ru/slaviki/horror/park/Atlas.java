package ru.slaviki.horror.park;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import ru.slaviki.horror.park.build.Kit;
import ru.slaviki.horror.park.build.Kits;
import ru.slaviki.horror.park.build.Street;

/** Карта парка второй главы: где какое место, какая дорога идёт через точку. Одна и та же при каждом запуске. */
public final class Atlas {
	/** Трасса, грунтовка, лесная дорога, тропа, зимник по льду */
	public enum Way { HIGHWAY, DIRT, FOREST, PATH, ICE }

	private static volatile boolean on;
	private static final Map<Long, Map<String, BlockPos>> MARKS = new ConcurrentHashMap<>();

	private Atlas() {
	}

	/** Есть ли в этом мире вторая глава: в новых мирах да, в старых - только после переноса карты */
	public static boolean on() {
		return on;
	}

	static void on(boolean now) {
		on = now;
	}

	/** Наборы построек готовы: дороги входят в посёлки по улицам */
	static void ready() {
		Roads.gates((place, x, z) -> {
			int[] best = null;
			double least = Double.MAX_VALUE;
			for (Street street : streets(place)) {
				for (int[] end : new int[][]{{street.x1(), street.z1()}, {street.x2(), street.z2()}}) {
					double far = Math.hypot(place.x + end[0] - x, place.z + end[1] - z);
					if (far < least) {
						least = far;
						best = new int[]{place.x + end[0], place.z + end[1]};
					}
				}
			}
			double far = Math.max(1, Math.hypot(x - place.x, z - place.z));
			return best != null ? best : new int[]{(int) (place.x + (x - place.x) / far * place.radius * .8), (int) (place.z + (z - place.z) / far * place.radius * .8)};
		});
		Stops.forget();
		Crossings.forget();
		MARKS.clear();
	}

	public static List<Street> streets(Place place) {
		for (Kit kit : Kits.all()) {
			List<Street> streets = kit.streets().get(place);
			if (streets != null) {
				return streets;
			}
		}
		return List.of();
	}

	/** Улица посёлка, на которой стоит точка; null - двор */
	public static Street street(Place place, int x, int z) {
		for (Street street : streets(place)) {
			if (Land.segment(x - place.x, z - place.z, street.x1(), street.z1(), street.x2(), street.z2()) <= street.wide() / 2.0) {
				return street;
			}
		}
		return null;
	}

	/** Середина места на земле */
	public static BlockPos at(ServerLevel level, Place place) {
		return new BlockPos(place.x, Land.flat(place) ? Land.pad(place, place.x, place.z) + 1 : (int) Math.round(Land.level(place)) + 1, place.z);
	}

	/** Место, на площадке которого стоит точка; null - вне посёлков */
	public static Place place(int x, int z) {
		for (Place place : Place.values()) {
			if (Math.hypot(place.x - x, place.z - z) <= place.radius) {
				return place;
			}
		}
		return null;
	}

	/** Какая дорога проходит через колонку; null - никакая */
	public static Way way(int x, int z) {
		if (!on || !Land.inside(x, z)) {
			return null;
		}
		Roads.Spot spot = Roads.get().near(x + .5, z + .5, .5);
		if (spot != null) {
			return spot.road().way();
		}
		Place place = place(x, z);
		Street street = place == null ? null : street(place, x, z);
		return street == null ? null : street.paved() ? Way.HIGHWAY : Way.DIRT;
	}

	/** Занято картой: посёлок, дорога, постройка у неё или вода. gap - сколько блоков держаться в стороне */
	public static boolean taken(int x, int z, int gap) {
		if (!Land.inside(x, z) || Land.weight(x, z) < .05) {
			return false;
		}
		for (Place place : Place.values()) {
			if (Math.hypot(place.x - x, place.z - z) <= place.radius + gap) {
				return true;
			}
		}
		return Roads.get().near(x, z, Math.min(gap, 40)) != null || Land.river(x, z) < 20 + gap || Land.lake(x, z) < 1.1 + gap / 150.0 || Stops.get().at(x, z, Math.min(gap, 16)) != null;
	}

	/** Вырастет ли здесь дерево */
	public static boolean grows(int x, int z, RandomSource random) {
		if (!Land.inside(x, z) || Land.weight(x, z) < .3) {
			return true;
		}
		Roads.Spot spot = Roads.get().near(x, z, 7);
		if (spot != null && spot.off() < Roads.half(spot.road().way()) + switch (spot.road().way()) {
			case HIGHWAY -> 7;
			case DIRT -> 4;
			case ICE -> 3;
			default -> 2;
		}) {
			return false;
		}
		if (Stops.get().at(x, z, 4) != null) {
			return false;
		}
		Place place = place(x, z);
		if (place != null) {
			return street(place, x + 2, z) == null && street(place, x - 2, z) == null && street(place, x, z + 2) == null && street(place, x, z - 2) == null && random.nextInt(9) == 0;
		}
		return random.nextDouble() < Land.forest(x, z);
	}

	private static Map<String, BlockPos> marks(Stops.Stop stop) {
		return MARKS.computeIfAbsent(stop.seed(), k -> {
			Map<String, BlockPos> out = new java.util.LinkedHashMap<>();
			stop.plan().marks.forEach((name, pos) -> out.put(name, pos.offset(stop.at()).immutable()));
			return out;
		});
	}

	/** Важные точки чертежей места (Plan.mark) в координатах мира, например mark(level, KEDROVKA, "valve0"). Пусто - такой нет */
	public static List<BlockPos> marks(ServerLevel level, Place place, String mark) {
		if (!on) {
			return List.of();
		}
		List<BlockPos> found = new ArrayList<>();
		for (Stops.Stop stop : Stops.get().all()) {
			BlockPos pos = stop.place() == place ? marks(stop).get(mark) : null;
			if (pos != null) {
				found.add(pos);
			}
		}
		return found;
	}

	/** То же для построек у дорог: все такие точки у чертежей этого вида */
	public static List<BlockPos> roadside(String kind, String mark) {
		List<BlockPos> found = new ArrayList<>();
		for (Stops.Stop stop : on ? Stops.get().all() : List.<Stops.Stop>of()) {
			BlockPos pos = stop.place() == null && stop.kind().equals(kind) ? marks(stop).get(mark) : null;
			if (pos != null) {
				found.add(pos);
			}
		}
		return found;
	}

	/**
	 * Готов ли кусок мира прямо сейчас. Обычный isLoaded отвечает «да» и про кусок, который ещё создаётся,
	 * и следующий же вопрос о блоке останавливает сервер до конца генерации: на новой карте это секунды.
	 */
	public static boolean live(net.minecraft.world.level.Level level, BlockPos pos) {
		return level instanceof ServerLevel server ? !level.isOutsideBuildHeight(pos) && server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null : level.isLoaded(pos);
	}

	/** Дорога от точки до места по карте, редкие точки через 8-16 блоков; пусто - дороги нет */
	public static List<BlockPos> route(BlockPos from, Place to) {
		if (!on) {
			return List.of();
		}
		List<BlockPos> way = new ArrayList<>(Roads.get().route(from.getX(), from.getZ(), to));
		if (way.size() > 1 && way.getFirst().distSqr(from) > way.getLast().distSqr(from)) {
			Collections.reverse(way);
		}
		return way;
	}
}
