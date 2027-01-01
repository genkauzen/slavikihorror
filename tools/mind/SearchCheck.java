import java.util.*;

import ru.slaviki.horror.intruder.Belief;

/** Дом из комнат: человек скрылся за дверью, пробежал ещё немного и затаился. Кто найдёт раньше: догадка или прежние случайные углы */
final class SearchCheck {
	static final int W = 45, LIMIT = 60;
	/** Клеток в секунду у ищущего; осматривается он на каждой */
	static final int PACE = 4;

	static void run() {
		Random random = new Random(11);
		int games = 300, foundNew = 0, foundOld = 0;
		double tookNew = 0, tookOld = 0;
		for (int game = 0; game < games; game++) {
			boolean[] wall = house(random);
			int me = free(wall, random), seen = free(wall, random);
			int[] far = steps(wall, seen);
			while (far[me] < 6 || far[me] > 14) me = free(wall, random);
			// бежит прочь: 3-8 секунд, потом сидит
			double angle = random.nextDouble() * Math.PI * 2, wx = Math.cos(angle), wz = Math.sin(angle);
			int hidden = seen;
			for (int i = 12 + random.nextInt(21); i > 0; i--) {
				int best = hidden;
				double top = -9;
				for (int to : around(wall, hidden)) {
					double v = (to % W - hidden % W) * wx + (to / W - hidden / W) * wz + random.nextDouble() * 1.2 + far[to] * .15;
					if (v > top) { top = v; best = to; }
				}
				hidden = best;
			}
			if (sees(wall, me, hidden)) { game--; continue; }
			int a = hunt(wall, me, seen, hidden, wx, wz, new Random(game), true);
			int b = hunt(wall, me, seen, hidden, wx, wz, new Random(game), false);
			foundNew += a < LIMIT ? 1 : 0;
			foundOld += b < LIMIT ? 1 : 0;
			tookNew += a;
			tookOld += b;
		}
		MindCheck.check(foundNew >= foundOld && foundNew * 100 / games > 60, "находит за минуту: %d%%, раньше %d%%", foundNew * 100 / games, foundOld * 100 / games);
		MindCheck.check(tookNew < tookOld * .7, "ищет в среднем %.0f с, раньше %.0f с", tookNew / games, tookOld / games);
		MindCheck.check(foundNew * 100 / games < 97, "спрятаться всё ещё можно: не нашёл %d%%", 100 - foundNew * 100 / games);
	}

	static int hunt(boolean[] wall, int me, int seen, int hidden, double wx, double wz, Random random, boolean thinks) {
		int n = W * W;
		double[] x = new double[n], y = new double[n], z = new double[n];
		boolean[] rests = new boolean[n];
		int[] near = new int[n * 4];
		Arrays.fill(near, -1);
		for (int i = 0; i < n; i++) {
			x[i] = i % W;
			z[i] = i / W;
			rests[i] = !wall[i];
			int k = 0;
			if (!wall[i]) for (int to : around(wall, i)) near[i * 4 + k++] = to;
			if (wall[i]) x[i] = -1000;      // в настоящей сети стен просто нет
		}
		Belief belief = new Belief(x, y, z, rests, near);
		belief.seed(seen % W, 0, seen / W, 1.2, wx, wz);
		int goal = seen, looks = 0, waits = 0;
		for (int second = 0; second < LIMIT; second++) {
			belief.second();
			for (int step = 0; step < PACE; step++) {
				int at = me;
				if (sees(wall, at, hidden)) return second;
				belief.looked(i -> sees(wall, at, i), 400);
				if (waits > 0) { waits--; continue; }
				int[] way = steps(wall, goal);
				if (way[me] <= 1) {
					waits = 4;      // постоял, послушал
					looks++;
					int cell = thinks ? belief.best(me % W, 0, me / W) : -1;
					if (cell < 0) {
						for (int i = 0; i < 24; i++) {
							int gx = (int) Math.round(seen % W + random.nextGaussian() * (2 + looks)), gz = (int) Math.round(seen / W + random.nextGaussian() * (2 + looks));
							if (gx > 0 && gz > 0 && gx < W && gz < W && !wall[gz * W + gx] && way[gz * W + gx] < 9999) { cell = gz * W + gx; if (!sees(wall, me, cell)) break; }
						}
					}
					goal = cell < 0 ? seen : cell;
					continue;
				}
				for (int to : around(wall, me)) if (way[to] < way[me]) { me = to; break; }
			}
		}
		return LIMIT;
	}

	static boolean[] house(Random random) {
		boolean[] wall = new boolean[W * W];
		for (int i = 0; i < W; i++) for (int j = 0; j < W; j++) wall[j * W + i] = i == 0 || j == 0 || i == W - 1 || j == W - 1 || i % 7 == 0 || j % 7 == 0;
		for (int i = 0; i < 6; i++) for (int j = 0; j < 6; j++) {
			int cx = i * 7 + 1 + random.nextInt(6), cz = j * 7 + 1 + random.nextInt(6);
			if (i < 5 && random.nextInt(4) > 0) wall[cz * W + i * 7 + 7] = false;
			if (j < 5 && random.nextInt(4) > 0) wall[(j * 7 + 7) * W + cx] = false;
		}
		return wall;
	}

	static int free(boolean[] wall, Random random) {
		int[] far;
		while (true) {
			int i = random.nextInt(W * W);
			if (!wall[i]) {
				far = steps(wall, i);
				int open = 0;
				for (int f : far) open += f < 9999 ? 1 : 0;
				if (open > 700) return i;
			}
		}
	}

	static List<Integer> around(boolean[] wall, int i) {
		List<Integer> all = new ArrayList<>(4);
		for (int d : new int[]{1, W, -1, -W}) if (i + d >= 0 && i + d < W * W && !wall[i + d]) all.add(i + d);
		return all;
	}

	static int[] steps(boolean[] wall, int from) {
		int[] far = new int[W * W];
		Arrays.fill(far, 9999);
		far[from] = 0;
		ArrayDeque<Integer> wave = new ArrayDeque<>(List.of(from));
		while (!wave.isEmpty()) {
			int i = wave.poll();
			for (int to : around(wall, i)) if (far[to] == 9999) { far[to] = far[i] + 1; wave.add(to); }
		}
		return far;
	}

	/** В темноте видно на девять клеток */
	static boolean sees(boolean[] wall, int from, int to) {
		double dx = to % W - from % W, dz = to / W - from / W, far = Math.hypot(dx, dz);
		if (far > 9) return false;
		for (double t = 0; t < far; t += .3) if (wall[(int) Math.round(from / W + dz * t / far) * W + (int) Math.round(from % W + dx * t / far)]) return false;
		return true;
	}
}
