package ru.slaviki.horror.park;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import ru.slaviki.horror.park.Atlas.Way;

/** Сеть дорог парка. Каждая ищет путь по рельефу, охотно пользуется уже проложенной, обходит воду и кручи. Чистая математика, как и {@link Land}. */
public final class Roads {
	/** Точка оси дороги; along - сколько блоков от начала */
	public record Dot(double x, double z, double y, double along) {
	}

	public record Road(Way way, String from, String to, List<Dot> dots) {
		public double length() {
			return dots.getLast().along;
		}
	}

	/** Ближайшая дорога к точке: её ось на расстоянии off, side - с какой стороны (по ходу справа плюс), полотно на высоте y, курс ux, uz */
	public record Spot(Road road, double off, double side, double y, double along, double ux, double uz) {
	}

	private record Leg(Road road, int at) {
	}

	private static final int CELL = 32, GRID = 16, SPAN = 2400 / GRID, WIDTH = SPAN * 2 + 1;
	/** За краем полотна земля ещё столько блоков плавно выходит на свою высоту */
	private static final int REACH = 44;
	private static final Object[][] PLAN = {
			{Way.HIGHWAY, "stanciya", "autobase"},
			{Way.HIGHWAY, "autobase", "kedrovka"},
			{Way.HIGHWAY, "kedrovka", "most:-34:0", "most:34:0", "konvoy:-44:0", "konvoy:44:0", "zaryansk"},
			{Way.HIGHWAY, "stanciya", "-2080:1260"},
			{Way.DIRT, "autobase", "yolochka"},
			{Way.DIRT, "yolochka", "rezidenciya"},
			{Way.DIRT, "rezidenciya", "snezhinka"},
			{Way.DIRT, "snezhinka", "lesopilka"},
			{Way.DIRT, "lesopilka", "zaozerye"},
			{Way.DIRT, "lesopilka", "radar"},
			{Way.DIRT, "radar", "zaozerye"},
			{Way.DIRT, "zaozerye", "zaryansk"},
			{Way.DIRT, "kedrovka", "zaozerye"},
			{Way.DIRT, "kedrovka", "karier"},
			{Way.DIRT, "karier", "zaryansk"},
			{Way.DIRT, "nizhnie", "autobase"},
			{Way.DIRT, "karier", "nizhnie"},
			{Way.DIRT, "nizhnie", "stanciya"},
			{Way.FOREST, "vershina", "snezhinka"},
			{Way.FOREST, "vershina", "lesopilka"},
			{Way.FOREST, "-40:344", "autobase"},
			{Way.FOREST, "200:230", "kedrovka"},
			{Way.FOREST, "-40:-26", "lesopilka"},
			{Way.FOREST, "-266:180", "yolochka"},
			{Way.PATH, "-120:-26", "vershina"},
			{Way.PATH, "yolochka", "snezhinka"},
			{Way.PATH, "200:120", "zaozerye"},
			{Way.PATH, "nizhnie", "kedrovka"},
			{Way.PATH, "-60:344", "nizhnie"},
			{Way.PATH, "yolochka", "stanciya"},
			{Way.ICE, "zaozerye", "1390:-140"},
			{Way.DIRT, "1390:-140", "zaryansk"},
			{Way.FOREST, "hutor_bor", "rezidenciya"},
			{Way.FOREST, "hutor_bor", "yolochka"},
			{Way.FOREST, "hutor_klyuch", "lesopilka"},
			{Way.FOREST, "hutor_klyuch", "vershina"},
			{Way.FOREST, "hutor_dalniy", "1390:-140"},
			{Way.FOREST, "hutor_dalniy", "radar"},
			{Way.FOREST, "hutor_log", "karier"},
			{Way.FOREST, "hutor_log", "hutor_tihiy"},
			{Way.FOREST, "hutor_gar", "stanciya"},
			{Way.FOREST, "hutor_gar", "nizhnie"},
			{Way.FOREST, "hutor_tihiy", "nizhnie"},
			{Way.HIGHWAY, "zaryansk", "2260:960"},
	};

	private static volatile Roads made;

	private final List<Road> all = new ArrayList<>();
	private final Long2ObjectOpenHashMap<List<Leg>> cells = new Long2ObjectOpenHashMap<>();
	private final float[] heights = new float[WIDTH * WIDTH];
	/** Где уже лежит дорога: по ней идти дешевле */
	private final byte[] laid = new byte[WIDTH * WIDTH];

	/** Куда въезжает дорога в посёлок: ближайший к точке конец улицы. Без посёлков - его край */
	public interface Gates {
		int[] gate(Place place, int fromX, int fromZ);
	}

	private static Gates gates = (place, x, z) -> {
		double far = Math.hypot(x - place.x, z - place.z);
		return new int[]{(int) (place.x + (x - place.x) / far * place.radius * .8), (int) (place.z + (z - place.z) / far * place.radius * .8)};
	};

	static void gates(Gates to) {
		gates = to;
		made = null;
	}

	public static Roads get() {
		Roads roads = made;
		if (roads == null) {
			synchronized (Roads.class) {
				roads = made;
				if (roads == null) {
					made = roads = new Roads();
				}
			}
		}
		return roads;
	}

	public List<Road> all() {
		return all;
	}

	private Roads() {
		for (int i = 0; i < heights.length; i++) {
			heights[i] = (float) Land.ground((i % WIDTH - SPAN) * GRID, (i / WIDTH - SPAN) * GRID);
		}
		for (Object[] plan : PLAN) {
			lay(plan);
		}
	}

	public static int half(Way way) {
		return switch (way) {
			case HIGHWAY -> 3;
			case DIRT, ICE -> 2;
			default -> 1;
		};
	}

	private void lay(Object[] plan) {
		Way way = (Way) plan[0];
		int n = plan.length - 1;
		int[][] stops = new int[n][];
		for (int i = 0; i < n; i++) {
			stops[i] = point((String) plan[i + 1]);
		}
		// въезд выбирается по соседней точке
		for (int i = 0; i < n; i++) {
			Place place = place((String) plan[i + 1]);
			if (place != null) {
				int[] other = stops[i == 0 ? 1 : i - 1];
				stops[i] = gates.gate(place, other[0], other[1]);
			}
		}
		List<double[]> line = new ArrayList<>();
		for (int i = 1; i < n; i++) {
			boolean straight = ((String) plan[i]).startsWith("most") && ((String) plan[i + 1]).startsWith("most") || ((String) plan[i]).startsWith("konvoy") && ((String) plan[i + 1]).startsWith("konvoy") || way == Way.ICE;
			List<double[]> part = straight ? List.of(new double[]{stops[i - 1][0], stops[i - 1][1]}, new double[]{stops[i][0], stops[i][1]}) : find(stops[i - 1], stops[i], way);
			line.addAll(i == 1 ? part : part.subList(1, part.size()));
		}
		Road road = new Road(way, (String) plan[1], (String) plan[n], profile(way, even(round(line))));
		all.add(road);
		for (int i = 1; i < road.dots.size(); i++) {
			Dot a = road.dots.get(i - 1), b = road.dots.get(i);
			int mark = cell((int) Math.round(a.x / GRID) + SPAN, (int) Math.round(a.z / GRID) + SPAN);
			laid[mark] = (byte) Math.max(laid[mark], way == Way.PATH ? 1 : way == Way.ICE ? 0 : 2);
			int from = REACH + 4;
			for (int cx = Math.floorDiv((int) Math.min(a.x, b.x) - from, CELL); cx <= Math.floorDiv((int) Math.max(a.x, b.x) + from, CELL); cx++) {
				for (int cz = Math.floorDiv((int) Math.min(a.z, b.z) - from, CELL); cz <= Math.floorDiv((int) Math.max(a.z, b.z) + from, CELL); cz++) {
					cells.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(new Leg(road, i));
				}
			}
		}
	}

	private static long key(int cx, int cz) {
		return (long) cx << 32 | cz & 0xFFFFFFFFL;
	}

	private static int cell(int gx, int gz) {
		return Math.clamp(gz, 0, WIDTH - 1) * WIDTH + Math.clamp(gx, 0, WIDTH - 1);
	}

	private static Place place(String name) {
		for (Place place : Place.values()) {
			if (place.id().equals(name)) {
				return place;
			}
		}
		return null;
	}

	/** "kedrovka", "most:-34:0" (сдвиг от места) или "-40:344" */
	private static int[] point(String name) {
		String[] parts = name.split(":");
		Place place = place(parts[0]);
		if (place == null) {
			return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
		}
		return parts.length == 1 ? new int[]{place.x, place.z} : new int[]{place.x + Integer.parseInt(parts[1]), place.z + Integer.parseInt(parts[2])};
	}

	// ---------- поиск пути ----------

	private static final int[][] STEPS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, 1}, {-1, -1}, {1, -1}, {2, 1}, {1, 2}, {-1, 2}, {-2, 1}, {-2, -1}, {-1, -2}, {1, -2}, {2, -1}};

	private List<double[]> find(int[] a, int[] b, Way way) {
		int from = cell(Math.round(a[0] / (float) GRID) + SPAN, Math.round(a[1] / (float) GRID) + SPAN), to = cell(Math.round(b[0] / (float) GRID) + SPAN, Math.round(b[1] / (float) GRID) + SPAN);
		float[] best = new float[heights.length];
		int[] back = new int[heights.length];
		Arrays.fill(best, Float.MAX_VALUE);
		Arrays.fill(back, -1);
		best[from] = 0;
		int tx = to % WIDTH, tz = to / WIDTH;
		double steep = way == Way.PATH ? 1.1 : way == Way.FOREST ? 2.2 : 3.4;
		PriorityQueue<double[]> queue = new PriorityQueue<>((p, q) -> Double.compare(p[0], q[0]));
		queue.add(new double[]{0, from, 0});
		while (!queue.isEmpty()) {
			double[] top = queue.poll();
			int at = (int) top[1];
			if (at == to) {
				break;
			}
			if (top[2] > best[at]) {
				continue;
			}
			int gx = at % WIDTH, gz = at / WIDTH;
			for (int s = 0; s < STEPS.length; s++) {
				int nx = gx + STEPS[s][0], nz = gz + STEPS[s][1];
				if (nx < 0 || nz < 0 || nx >= WIDTH || nz >= WIDTH) {
					continue;
				}
				int next = nz * WIDTH + nx;
				double far = Math.hypot(STEPS[s][0], STEPS[s][1]) * GRID, rise = Math.abs(heights[next] - heights[at]);
				double slope = rise / far;
				double cost = far * (1 + steep * slope * 4 + (slope > .22 ? (slope - .22) * 40 : 0)) * wet(heights[next]) * crowd((nx - SPAN) * GRID, (nz - SPAN) * GRID, a, b);
				if (laid[next] > 0 && laid[at] > 0) {
					cost *= way == Way.PATH ? .8 : laid[next] == 2 ? .42 : .9;
				}
				// поворот на месте дороже прямой
				if (back[at] >= 0) {
					int px = gx - back[at] % WIDTH, pz = gz - back[at] / WIDTH;
					double cos = (px * STEPS[s][0] + pz * STEPS[s][1]) / (Math.hypot(px, pz) * Math.hypot(STEPS[s][0], STEPS[s][1]));
					cost += (1 - cos) * 14;
				}
				float now = (float) (best[at] + cost);
				if (now < best[next]) {
					best[next] = now;
					back[next] = at;
					queue.add(new double[]{now + Math.hypot(nx - tx, nz - tz) * GRID * .42, next, now});
				}
			}
		}
		List<double[]> line = new ArrayList<>();
		for (int at = to; at >= 0; at = back[at]) {
			line.addFirst(new double[]{(at % WIDTH - SPAN) * GRID, (at / WIDTH - SPAN) * GRID});
		}
		line.set(0, new double[]{a[0], a[1]});
		line.set(line.size() - 1, new double[]{b[0], b[1]});
		return line;
	}

	private static double wet(double height) {
		return height <= Land.SEA + 1 ? 9 : height < Land.SEA + 3 ? 1.5 : 1;
	}

	/** Через базу дорога не идёт, через чужой посёлок - с неохотой */
	private static double crowd(int x, int z, int[] a, int[] b) {
		if (Land.base(x, z) < 8) {
			return 60;
		}
		for (Place place : Place.values()) {
			if (Land.flat(place) && Math.hypot(x - place.x, z - place.z) < place.radius + 14) {
				boolean own = Math.hypot(a[0] - place.x, a[1] - place.z) <= place.radius + 20 || Math.hypot(b[0] - place.x, b[1] - place.z) <= place.radius + 20;
				return own ? 3 : 12;
			}
		}
		return 1;
	}

	/** Скруглить углы (Чайкин), концы на месте */
	private static List<double[]> round(List<double[]> line) {
		for (int pass = 0; pass < 3; pass++) {
			List<double[]> next = new ArrayList<>(List.of(line.getFirst()));
			for (int i = 1; i < line.size(); i++) {
				double[] a = line.get(i - 1), b = line.get(i);
				next.add(new double[]{a[0] * .75 + b[0] * .25, a[1] * .75 + b[1] * .25});
				next.add(new double[]{a[0] * .25 + b[0] * .75, a[1] * .25 + b[1] * .75});
			}
			next.add(line.getLast());
			line = next;
		}
		return line;
	}

	/** Точки через равные 6 блоков */
	private static List<double[]> even(List<double[]> line) {
		List<double[]> out = new ArrayList<>(List.of(line.getFirst()));
		double left = 6;
		for (int i = 1; i < line.size(); i++) {
			double[] a = line.get(i - 1), b = line.get(i);
			double far = Math.hypot(b[0] - a[0], b[1] - a[1]), at = left;
			for (; at <= far; at += 6) {
				out.add(new double[]{a[0] + (b[0] - a[0]) * at / far, a[1] + (b[1] - a[1]) * at / far});
			}
			left = at - far;
		}
		out.add(line.getLast());
		return out;
	}

	/** Высоты полотна: земля, сглаженная вдоль пути, без крутых подъёмов; над водой полотно поднимается */
	private List<Dot> profile(Way way, List<double[]> line) {
		int n = line.size();
		double[] y = new double[n];
		for (int i = 0; i < n; i++) {
			double ground = Land.ground(line.get(i)[0], line.get(i)[1]);
			y[i] = way == Way.ICE ? Land.SEA : Math.max(ground, Land.SEA + (way == Way.PATH ? 2 : 4));
			if (Math.abs(line.get(i)[0] - Place.MOST.x) < 40 && Math.abs(line.get(i)[1] - Place.MOST.z) < 12) {
				y[i] = Land.level(Place.MOST);
			}
		}
		if (way != Way.ICE) {
			double[] first = y.clone();
			int wide = way == Way.PATH ? 1 : way == Way.FOREST ? 3 : 5;
			for (int pass = 0; pass < 2; pass++) {
				double[] was = y.clone();
				for (int i = 0; i < n; i++) {
					double sum = 0;
					int count = 0;
					for (int j = Math.max(0, i - wide); j <= Math.min(n - 1, i + wide); j++, count++) {
						sum += was[j];
					}
					y[i] = sum / count;
				}
			}
			double most = way == Way.PATH ? 3.4 : way == Way.FOREST ? 1.8 : 1.15;
			y[0] = first[0];
			y[n - 1] = first[n - 1];
			for (int i = 1; i < n; i++) {
				y[i] = Math.clamp(y[i], y[i - 1] - most, y[i - 1] + most);
			}
			y[n - 1] = first[n - 1];
			for (int i = n - 2; i >= 0; i--) {
				y[i] = Math.clamp(y[i], y[i + 1] - most, y[i + 1] + most);
			}
		}
		List<Dot> dots = new ArrayList<>(n);
		double along = 0;
		for (int i = 0; i < n; i++) {
			along += i == 0 ? 0 : Math.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[1] - line.get(i - 1)[1]);
			dots.add(new Dot(line.get(i)[0], line.get(i)[1], y[i], along));
		}
		return dots;
	}

	// ---------- что под ногами ----------

	/** Дорога, к полотну которой точка ближе всего; null - до любой дальше reach блоков от её края */
	public Spot near(double x, double z, double reach) {
		List<Leg> legs = cells.get(key(Math.floorDiv((int) Math.floor(x), CELL), Math.floorDiv((int) Math.floor(z), CELL)));
		if (legs == null) {
			return null;
		}
		Leg pick = null;
		double least = reach, at = 0, off = 0;
		for (Leg leg : legs) {
			Dot a = leg.road.dots.get(leg.at - 1), b = leg.road.dots.get(leg.at);
			double dx = b.x - a.x, dz = b.z - a.z, sq = dx * dx + dz * dz;
			if (sq < 1e-6) {
				continue;
			}
			double t = Math.clamp(((x - a.x) * dx + (z - a.z) * dz) / sq, 0, 1);
			double far = Math.hypot(x - a.x - dx * t, z - a.z - dz * t), edge = far - half(leg.road.way);
			// на перекрёстке главнее та, что шире
			if (edge < least - 1e-9 || edge <= 0 && least <= 0 && pick != null && leg.road.way.ordinal() < pick.road.way.ordinal()) {
				least = edge;
				pick = leg;
				at = t;
				off = far;
			}
		}
		if (pick == null) {
			return null;
		}
		Dot a = pick.road.dots.get(pick.at - 1), b = pick.road.dots.get(pick.at);
		double dx = b.x - a.x, dz = b.z - a.z, long_ = Math.hypot(dx, dz);
		double side = ((x - a.x) * -dz + (z - a.z) * dx) / long_;
		return new Spot(pick.road, off, side, a.y + (b.y - a.y) * at, a.along + (b.along - a.along) * at, dx / long_, dz / long_);
	}

	/** Где земля должна быть ровной: полотно, площадка или двор у дороги */
	boolean calm(double x, double z) {
		return near(x, z, 6) != null || Atlas.place((int) x, (int) z) != null || Stops.get().at((int) x, (int) z, 6) != null;
	}

	/** Путь по дорогам от ближайшей к точке до места: поиск по всем дорогам, точки через 12 блоков */
	List<net.minecraft.core.BlockPos> route(int x, int z, Place to) {
		if (graph == null) {
			graph = new Graph();
		}
		return graph.route(x, z, to);
	}

	private volatile Graph graph;

	/** Точки всех дорог; соседние по дороге связаны, близкие точки разных дорог тоже (перекрёстки) */
	private final class Graph {
		private final List<Dot> dots = new ArrayList<>();
		private final List<List<Integer>> links = new ArrayList<>();

		Graph() {
			Long2ObjectOpenHashMap<List<Integer>> near = new Long2ObjectOpenHashMap<>();
			for (Road road : all) {
				for (int i = 0; i < road.dots.size(); i += 2) {
					Dot dot = road.dots.get(Math.min(i, road.dots.size() - 1));
					int own = dots.size();
					dots.add(dot);
					links.add(new ArrayList<>());
					if (i > 0) {
						link(own, own - 1);
					}
					int cx = (int) Math.floor(dot.x / 12), cz = (int) Math.floor(dot.z / 12);
					for (int dx = -1; dx <= 1; dx++) {
						for (int dz = -1; dz <= 1; dz++) {
							for (int other : near.getOrDefault(key(cx + dx, cz + dz), List.of())) {
								if (other != own - 1 && Math.hypot(dots.get(other).x - dot.x, dots.get(other).z - dot.z) < 12) {
									link(own, other);
								}
							}
						}
					}
					near.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(own);
				}
			}
			// внутри посёлка все въезды связаны между собой
			for (Place place : Place.values()) {
				int hub = -1;
				for (int i = 0; i < dots.size(); i++) {
					if (Math.hypot(dots.get(i).x - place.x, dots.get(i).z - place.z) < place.radius + 6 && links.get(i).size() < 2) {
						if (hub >= 0) {
							link(hub, i);
						} else {
							hub = i;
						}
					}
				}
			}
		}

		private void link(int a, int b) {
			links.get(a).add(b);
			links.get(b).add(a);
		}

		private int closest(double x, double z) {
			int best = 0;
			double least = Double.MAX_VALUE;
			for (int i = 0; i < dots.size(); i++) {
				double far = Math.hypot(dots.get(i).x - x, dots.get(i).z - z);
				if (far < least) {
					least = far;
					best = i;
				}
			}
			return best;
		}

		List<net.minecraft.core.BlockPos> route(int x, int z, Place to) {
			int from = closest(x, z), goal = closest(to.x, to.z);
			double[] best = new double[dots.size()];
			int[] back = new int[dots.size()];
			Arrays.fill(best, Double.MAX_VALUE);
			Arrays.fill(back, -1);
			best[goal] = 0;
			PriorityQueue<double[]> queue = new PriorityQueue<>((p, q) -> Double.compare(p[0], q[0]));
			queue.add(new double[]{0, goal});
			while (!queue.isEmpty()) {
				double[] top = queue.poll();
				int at = (int) top[1];
				if (at == from) {
					break;
				}
				if (top[0] > best[at]) {
					continue;
				}
				for (int next : links.get(at)) {
					double now = top[0] + Math.hypot(dots.get(next).x - dots.get(at).x, dots.get(next).z - dots.get(at).z);
					if (now < best[next]) {
						best[next] = now;
						back[next] = at;
						queue.add(new double[]{now, next});
					}
				}
			}
			List<net.minecraft.core.BlockPos> way = new ArrayList<>();
			for (int at = best[from] == Double.MAX_VALUE ? -1 : from; at >= 0; at = back[at]) {
				Dot dot = dots.get(at);
				way.add(net.minecraft.core.BlockPos.containing(dot.x, dot.y + 1, dot.z));
			}
			return way;
		}
	}

	/** Готовая высота земли: рельеф, площадки и дорожное полотно */
	public double height(double x, double z) {
		double ground = Land.ground(x, z);
		// двор у дороги вровень с ней
		Stops.Stop stop = Stops.ready() ? Stops.get().at((int) Math.floor(x), (int) Math.floor(z), 14) : null;
		if (stop != null && stop.place() == null) {
			var box = stop.box();
			double out = Math.hypot(Math.max(0, Math.max(box.minX() - x, x - box.maxX())), Math.max(0, Math.max(box.minZ() - z, z - box.maxZ())));
			ground = Land.lerp(1 - Land.smooth(2, 14, out), ground, stop.at().getY() - 1);
		}
		Spot spot = near(x, z, REACH);
		if (spot == null || spot.road.way == Way.ICE) {
			return ground;
		}
		double edge = spot.off - half(spot.road.way) - 1.5, gap = spot.y - ground;
		// над водой и оврагом - мост, землю не поднимаем
		if (gap > 5) {
			return ground;
		}
		double wide = Math.clamp(5 + 2.4 * Math.abs(gap), 6, REACH - 4);
		return Land.lerp(1 - Land.smooth(0, wide, edge), ground, spot.y);
	}
}
