package ru.slaviki.horror.two;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.park.Stops;

/** Точки чертежей в мире: по имени метки или по координатам самого чертежа. Чертёж строится один раз. */
public final class Spots {
	private static final Map<Long, Map<String, BlockPos>> MARKS = new ConcurrentHashMap<>();

	private Spots() {
	}

	/** Первая постройка этого вида в посёлке; null - такой нет */
	public static Stops.Stop stop(Place place, String kind) {
		for (Stops.Stop stop : Stops.get().all()) {
			if (stop.place() == place && stop.kind().equals(kind)) {
				return stop;
			}
		}
		return null;
	}

	/** Постройка этого вида, ближайшая к сдвигу dx, dz от середины посёлка: одинаковых домов бывает несколько */
	public static Stops.Stop stop(Place place, String kind, int dx, int dz) {
		return Stops.get().all().stream().filter(stop -> stop.place() == place && stop.kind().equals(kind))
				.min(java.util.Comparator.comparingDouble(stop -> Math.hypot(stop.at().getX() - place.x - dx, stop.at().getZ() - place.z - dz))).orElse(null);
	}

	/** Блок чертежа этой постройки */
	public static BlockPos local(Stops.Stop stop, int x, int y, int z) {
		return new BlockPos(x, y, z).rotate(stop.turn()).offset(stop.at());
	}

	/** Метка чертежа; если её нет, середина постройки, а если нет и постройки - середина места */
	public static BlockPos mark(Place place, String kind, String mark) {
		Stops.Stop stop = stop(place, kind);
		if (stop == null) {
			return new BlockPos(place.x, 64, place.z);
		}
		BlockPos pos = marks(stop).get(mark);
		return pos == null ? stop.at() : pos.offset(stop.at());
	}

	/** Блок чертежа по его собственным координатам, например за столом диспетчера */
	public static BlockPos local(Place place, String kind, int x, int y, int z) {
		Stops.Stop stop = stop(place, kind);
		return stop == null ? new BlockPos(place.x, 64, place.z) : new BlockPos(x, y, z).rotate(stop.turn()).offset(stop.at());
	}

	/** Все метки с таким началом имени во всём посёлке: lamp - lamp0, lamp1... */
	public static List<BlockPos> all(Place place, String prefix) {
		List<BlockPos> found = new ArrayList<>();
		for (Stops.Stop stop : Stops.get().all()) {
			if (stop.place() == place) {
				marks(stop).forEach((name, pos) -> {
					if (name.startsWith(prefix)) {
						found.add(pos.offset(stop.at()));
					}
				});
			}
		}
		return found;
	}

	private static Map<String, BlockPos> marks(Stops.Stop stop) {
		return MARKS.computeIfAbsent(stop.seed(), seed -> Map.copyOf(stop.plan().marks));
	}
}
