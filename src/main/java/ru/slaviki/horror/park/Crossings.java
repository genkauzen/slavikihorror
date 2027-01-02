package ru.slaviki.horror.park;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import ru.slaviki.horror.park.Atlas.Way;

/** Указатели: у выезда из каждого посёлка и там, где дороги расходятся. На доске до трёх мест со стрелками и расстоянием */
public final class Crossings {
	/** way: 0 - прямо, 1 - направо, 2 - назад, 3 - налево; far - блоков по дороге */
	public record Line(Place to, int way, int far) {
	}

	record Post(int x, int z, Direction facing, List<Line> lines) {
	}

	private static volatile Map<Long, List<Post>> all;

	private Crossings() {
	}

	static void forget() {
		all = null;
	}

	static List<Post> in(ChunkPos chunk) {
		Map<Long, List<Post>> now = all;
		if (now == null) {
			synchronized (Crossings.class) {
				now = all == null ? all = make() : all;
			}
		}
		return now.getOrDefault(chunk.toLong(), List.of());
	}

	private static Map<Long, List<Post>> make() {
		Map<Long, List<Post>> out = new HashMap<>();
		List<int[]> placed = new ArrayList<>();
		for (Roads.Road road : Roads.get().all()) {
			if (road.way() == Way.PATH || road.way() == Way.ICE) {
				continue;
			}
			boolean was = true;
			for (int i = 3; i < road.dots().size() - 3; i++) {
				Roads.Dot dot = road.dots().get(i);
				Place in = Atlas.place((int) dot.x(), (int) dot.z());
				boolean town = in != null && Land.flat(in), shared = false;
				for (Roads.Road other : Roads.get().all()) {
					if (other != road && other.way() != Way.PATH && !shared) {
						for (int j = 0; j < other.dots().size() && !shared; j += 2) {
							shared = Math.abs(other.dots().get(j).x() - dot.x()) < 7 && Math.abs(other.dots().get(j).z() - dot.z()) < 7;
						}
					}
				}
				boolean now = town || shared;
				if (now != was && placed.stream().noneMatch(at -> Math.hypot(at[0] - dot.x(), at[1] - dot.z()) < 90)) {
					placed.add(new int[]{(int) dot.x(), (int) dot.z()});
					post(out, road, i);
				}
				was = now;
			}
		}
		return out;
	}

	private static void post(Map<Long, List<Post>> out, Roads.Road road, int i) {
		Roads.Dot a = road.dots().get(i), b = road.dots().get(i + 1);
		double len = Math.hypot(b.x() - a.x(), b.z() - a.z()), ux = (b.x() - a.x()) / len, uz = (b.z() - a.z()) / len, off = Roads.half(road.way()) + 2.6;
		int x = (int) Math.floor(a.x() - uz * off), z = (int) Math.floor(a.z() + ux * off);
		// доска лицом к тому, кто едет по ходу дороги
		Direction facing = Direction.getNearest(-ux, 0, -uz);
		List<Line> lines = new ArrayList<>();
		for (Place place : Place.values()) {
			if (place == Place.MOST || place == Place.KONVOY || place == Place.ZARYANSK && Math.hypot(place.x - x, place.z - z) > 900) {
				continue;     // закрытого города на указателях издалека нет
			}
			var route = Roads.get().route(x, z, place);
			if (route.size() < 6 || Math.hypot(place.x - x, place.z - z) < place.radius) {
				continue;
			}
			var at = route.get(5);
			double dx = at.getX() - route.getFirst().getX(), dz = at.getZ() - route.getFirst().getZ(), far = Math.max(.1, Math.hypot(dx, dz));
			double ahead = (dx * ux + dz * uz) / far, right = (dx * -uz + dz * ux) / far;
			lines.add(new Line(place, Math.abs(ahead) >= Math.abs(right) ? ahead > 0 ? 0 : 2 : right > 0 ? 1 : 3, route.size() * 12));
		}
		lines.sort(java.util.Comparator.comparingInt(Line::far));
		// ближайшее в каждую сторону
		List<Line> pick = new ArrayList<>();
		for (Line line : lines) {
			if (pick.size() < 3 && pick.stream().noneMatch(one -> one.way == line.way)) {
				pick.add(line);
			}
		}
		for (Line line : lines) {
			if (pick.size() < 3 && !pick.contains(line)) {
				pick.add(line);
			}
		}
		if (!pick.isEmpty()) {
			out.computeIfAbsent(ChunkPos.asLong(x >> 4, z >> 4), k -> new ArrayList<>()).add(new Post(x, z, facing, List.copyOf(pick)));
		}
	}
}
