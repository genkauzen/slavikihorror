package ru.slaviki.horror.intruder.path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.Ledge;

/**
 * Поиск дороги A* по живым блокам, кусками: сколько успел за отведённое время, столько и сделал. Знает то, чего не знает ваниль:
 * стены с краем, лестницы с люком, прыжки через провал, калитки, листву. Цена клетки - время, умноженное на то, как она видна.
 */
public final class Search {
	/** Как идёт. seen, watched - во сколько раз дороже открытая клетка и клетка под взглядом, climb - цена стены */
	public enum Style {
		/** Незаметно */
		SHADOW(3, 8, 1.4),
		/** Быстро */
		RUSH(0, 0, 1),
		/** Верхом: стены почти даром */
		HIGH(2, 5, .45);

		final double seen, watched, climb;

		Style(double seen, double watched, double climb) {
			this.seen = seen;
			this.watched = watched;
			this.climb = climb;
		}
	}

	/** Тиков на блок обычным шагом */
	private static final double WALK = 6;
	private static final int LIMIT = 9000, DROP = 9, GAP = 4;
	/** Чем больше, тем прямее к цели и тем меньше клеток. Дорога при этом хуже лучшей не больше чем во столько же раз */
	private static final double GREED = 1.35;

	private static final class Node {
		final int x, y, z;
		double g = Double.MAX_VALUE, f;
		Node from;
		Route.Move move = Route.Move.WALK;
		Ledge ledge;
		byte seen;
		double ticks;
		boolean closed;
		int heap = -1;

		Node(int x, int y, int z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}
	}

	private final ServerLevel level;
	private final Terrain land;
	private final Exposure sight;
	private final Style style;
	private final BlockPos goal;
	/** Насколько близко считается «пришёл» */
	private final double close;
	private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
	private Node[] heap = new Node[512];
	private int size, opened;
	private Node best;
	private double bestLeft = Double.MAX_VALUE;
	private Node found;
	private boolean done;

	public Search(ServerLevel level, Terrain land, Exposure sight, Style style, BlockPos from, BlockPos goal, double close) {
		this.level = level;
		this.land = land;
		this.sight = sight;
		this.style = style;
		this.goal = goal;
		this.close = close;
		BlockPos start = settle(from);
		Node first = node(start.getX(), start.getY(), start.getZ());
		first.g = 0;
		first.f = left(first);
		push(first);
	}

	/** Клетка, откуда можно идти: стоит на краю, на плите или в воздухе над полом */
	private BlockPos settle(BlockPos from) {
		for (int down = 0; down <= 3; down++) {
			if (land.stands(from.getX(), from.getY() - down, from.getZ())) {
				return from.below(down);
			}
		}
		for (Direction side : Direction.Plane.HORIZONTAL) {
			for (int down = -1; down <= 1; down++) {
				BlockPos near = from.relative(side).below(down);
				if (land.stands(near.getX(), near.getY(), near.getZ())) {
					return near;
				}
			}
		}
		return from;
	}

	public boolean done() {
		return done;
	}

	public int opened() {
		return opened;
	}

	/** Для прогонов: считать шаги, а не время, иначе под нагрузкой дорога находится на другом тике и ночь уже не та же */
	public static boolean steady;
	private static final int STEADY = 160;

	/** Искать до момента until (System.nanoTime). true - закончил */
	public boolean run(long until) {
		for (int i = 0; !done; i++) {
			if ((i & 7) == 7 && (steady ? i > STEADY : System.nanoTime() > until)) {
				return false;
			}
			step();
		}
		return true;
	}

	/** Досчитать сразу, но не больше стольких клеток. true - ответ есть */
	public boolean finish(int most) {
		while (!done && opened < most) {
			step();
		}
		return done;
	}

	private void step() {
		if (size == 0 || opened >= LIMIT) {
			done = true;
			return;
		}
		Node at = pop();
		at.closed = true;
		opened++;
		double flat = Math.hypot(at.x - goal.getX(), at.z - goal.getZ()), up = Math.abs(at.y - goal.getY()), left = flat + up;
		if (left < bestLeft) {
			bestLeft = left;
			best = at;
		}
		if (flat <= close && up <= 1.01) {
			found = at;
			done = true;
			return;
		}
		spread(at);
	}

	/** Дорога. Не дошёл - до самого близкого места; null - с места не сойти */
	public Route route() {
		Node end = found != null ? found : best;
		if (end == null || end.from == null && found == null) {
			return null;
		}
		List<Route.Step> steps = new ArrayList<>();
		int open = 0, watched = 0;
		for (Node at = end; at != null; at = at.from) {
			steps.add(new Route.Step(new BlockPos(at.x, at.y, at.z), at.move, at.ledge, at.seen));
			open += at.seen == Exposure.OPEN ? 1 : 0;
			watched += at.seen == Exposure.WATCHED ? 1 : 0;
		}
		Collections.reverse(steps);
		return new Route(List.copyOf(steps), found != null, end.ticks, open, watched);
	}

	// ---------- ходы ----------

	private void spread(Node at) {
		int here = land.cell(at.x, at.y, at.z);
		double floor = at.y + Terrain.height(here);
		boolean tall = Terrain.kind(here) >= Terrain.FLOOR && land.free(at.x, at.y + 2, at.z);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			int dx = side.getStepX(), dz = side.getStepZ();
			boolean shut = land.fenced(at.x, at.y, at.z, side) || tall && land.fenced(at.x, at.y + 1, at.z, side);
			boolean went = !shut && walk(at, dx, dz, 1, floor, tall);
			// наискосок, только если обе стороны угла свободны
			Direction next = side.getClockWise();
			int ex = next.getStepX(), ez = next.getStepZ();
			if (!shut && roomy(at.x + dx, at.y, at.z + dz) && roomy(at.x + ex, at.y, at.z + ez) && !land.fenced(at.x, at.y, at.z, next)
					&& !land.fenced(at.x + dx, at.y, at.z + dz, next) && !land.fenced(at.x + ex, at.y, at.z + ez, side)) {
				walk(at, dx + ex, dz + ez, 1.414, floor, tall);
			}
			if (!went) {
				if (land.wall(at.x, at.y + 1, at.z, side) || land.wall(at.x, at.y + 2, at.z, side) || land.wall(at.x, at.y + 3, at.z, side)) {
					ledge(at, side);
				} else {
					leap(at, side);
				}
			}
		}
		if (land.ladder(at.x, at.y, at.z) || land.hatch(at.x, at.y, at.z)) {
			ladder(at, 1);
			ladder(at, -1);
		} else if (land.hatch(at.x, at.y - 1, at.z) && land.ladder(at.x, at.y - 2, at.z)) {
			ladder(at, -1);
		}
	}

	private boolean roomy(int x, int y, int z) {
		int cell = land.cell(x, y, z);
		return Terrain.kind(cell) != Terrain.BLOCKED && (cell & (Terrain.DOOR | Terrain.GATE)) == 0;
	}

	private boolean walk(Node at, int dx, int dz, double length, double floor, boolean tall) {
		int x = at.x + dx, z = at.z + dz;
		if (land.stands(x, at.y, z)) {
			int cell = land.cell(x, at.y, z);
			if (at.y + Terrain.height(cell) - floor <= 1.05) {
				go(at, x, at.y, z, Route.Move.WALK, null, length * WALK * rough(cell));
				return true;
			}
			return false;
		}
		if (tall && land.stands(x, at.y + 1, z)) {
			int cell = land.cell(x, at.y + 1, z);
			if (at.y + 1 + Terrain.height(cell) - floor <= 1.1 && length == 1) {
				go(at, x, at.y + 1, z, Route.Move.WALK, null, length * WALK * 1.3 * rough(cell));
				return true;
			}
			return false;
		}
		if (Terrain.kind(land.cell(x, at.y, z)) != Terrain.AIR) {
			return false;
		}
		for (int down = 1; down <= DROP; down++) {
			int cell = land.cell(x, at.y - down, z);
			if (Terrain.kind(cell) >= Terrain.FLOOR) {
				if (down > 1 && length > 1) {
					return false;      // с обрыва прыгает прямо, а не углом
				}
				go(at, x, at.y - down, z, down > 2 ? Route.Move.DROP : Route.Move.WALK, null, length * WALK + down * (down > 2 ? 3 : 1));
				return down == 1;
			}
			if (Terrain.kind(cell) == Terrain.BLOCKED) {
				return false;
			}
		}
		return false;
	}

	/** Вода вязкая, листва шумит, дверь скрипит */
	private static double rough(int cell) {
		double rough = Terrain.kind(cell) == Terrain.WATER ? 3 : 1;
		if ((cell & Terrain.LEAVES) != 0) {
			rough += 1.2;
		}
		if ((cell & (Terrain.DOOR | Terrain.GATE)) != 0) {
			rough += 4;
		}
		return rough;
	}

	/** За край стены: от двух до двенадцати блоков вверх */
	private void ledge(Node at, Direction side) {
		if (Terrain.kind(land.cell(at.x, at.y, at.z)) != Terrain.FLOOR) {
			return;
		}
		if (level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.x, at.z) != at.y) {
			return;      // под крышей: край ищется только под открытым небом
		}
		Ledge ledge = Ledge.find(level, new BlockPos(at.x, at.y, at.z), side, 1);
		if (ledge == null) {
			return;
		}
		BlockPos top = BlockPos.containing(ledge.top());
		double high = top.getY() - at.y;
		go(at, top.getX(), top.getY(), top.getZ(), Route.Move.LEDGE, ledge, 30 + high * 8 * style.climb + 40 * (style.climb - .4));
	}

	/** Через провал, до которого пешком долго */
	private void leap(Node at, Direction side) {
		if (Terrain.kind(land.cell(at.x, at.y, at.z)) != Terrain.FLOOR) {
			return;
		}
		for (int far = 2; far <= GAP; far++) {
			int x = at.x + side.getStepX() * far, z = at.z + side.getStepZ() * far;
			for (int up = 1; up >= -1; up--) {      // ниже - это дно, туда он просто спрыгнет
				if (!land.stands(x, at.y + up, z) || Terrain.kind(land.cell(x, at.y + up, z)) != Terrain.FLOOR) {
					continue;
				}
				if (Intruder.clearArc(level, new Vec3(at.x + .5, at.y, at.z + .5), new Vec3(x + .5, at.y + up, z + .5))) {
					go(at, x, at.y + up, z, Route.Move.LEAP, null, 24 + far * 3);
				}
				return;
			}
		}
	}

	private void ladder(Node at, int way) {
		int y = at.y + way;
		boolean lid = land.hatch(at.x, way > 0 ? y + 1 : y, at.z);
		// голова упирается в крышку: её он поднимет
		if (!(land.free(at.x, y, at.z) || land.hatch(at.x, y, at.z)) || !(land.free(at.x, y + 1, at.z) || land.hatch(at.x, y + 1, at.z))) {
			return;
		}
		go(at, at.x, y, at.z, Route.Move.LADDER, null, 7 + (lid ? 12 : 0));
	}

	private void go(Node from, int x, int y, int z, Route.Move move, Ledge ledge, double ticks) {
		if (Math.abs(x - goal.getX()) > 160 || Math.abs(z - goal.getZ()) > 160) {
			return;
		}
		Node to = node(x, y, z);
		if (to.closed) {
			return;
		}
		if (to.seen < 0) {
			to.seen = (byte) sight.at(x, y, z);
		}
		double price = ticks * (1 + (to.seen == Exposure.OPEN ? style.seen : to.seen == Exposure.WATCHED ? style.watched : 0));
		double g = from.g + price;
		if (g >= to.g) {
			return;
		}
		to.g = g;
		to.from = from;
		to.move = move;
		to.ledge = ledge;
		to.ticks = from.ticks + ticks;
		to.f = g + left(to);
		push(to);
	}

	private double left(Node at) {
		double dx = Math.abs(at.x - goal.getX()), dz = Math.abs(at.z - goal.getZ());
		return (Math.max(dx, dz) + .414 * Math.min(dx, dz) + Math.abs(at.y - goal.getY()) * .5) * WALK * GREED;
	}

	private Node node(int x, int y, int z) {
		long key = BlockPos.asLong(x, y, z);
		Node node = nodes.get(key);
		if (node == null) {
			node = new Node(x, y, z);
			node.seen = -1;
			nodes.put(key, node);
		}
		return node;
	}

	// ---------- очередь: двоичная куча с перестановкой ----------

	private void push(Node node) {
		if (node.heap < 0) {
			if (size == heap.length) {
				heap = java.util.Arrays.copyOf(heap, size * 2);
			}
			node.heap = size;
			heap[size++] = node;
		}
		int i = node.heap;
		while (i > 0 && heap[i].f < heap[(i - 1) / 2].f) {
			swap(i, i = (i - 1) / 2);
		}
	}

	private Node pop() {
		Node top = heap[0];
		Node last = heap[--size];
		heap[size] = null;
		top.heap = -1;
		if (size > 0) {
			heap[0] = last;
			last.heap = 0;
			int i = 0;
			while (true) {
				int kid = i * 2 + 1;
				if (kid >= size) {
					break;
				}
				if (kid + 1 < size && heap[kid + 1].f < heap[kid].f) {
					kid++;
				}
				if (heap[i].f <= heap[kid].f) {
					break;
				}
				swap(i, kid);
				i = kid;
			}
		}
		return top;
	}

	private void swap(int a, int b) {
		Node x = heap[a], y = heap[b];
		heap[a] = y;
		heap[b] = x;
		y.heap = a;
		x.heap = b;
	}
}
