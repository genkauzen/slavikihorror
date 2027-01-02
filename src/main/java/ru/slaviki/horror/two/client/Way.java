package ru.slaviki.horror.two.client;

import java.util.List;

/** Дорога к цели: стрелка смотрит вдоль неё, а не сквозь лес, и расстояние считается по ней же */
public final class Way {
	/** На сколько блоков вперёд по дороге смотрит стрелка */
	private static final double AHEAD = 34;
	private static double[] x = {}, z = {}, left = {};

	private Way() {
	}

	static void set(List<Integer> dots) {
		int n = dots.size() / 2;
		x = new double[n];
		z = new double[n];
		left = new double[n];
		for (int i = 0; i < n; i++) {
			x[i] = (short) (int) dots.get(i * 2);
			z[i] = (short) (int) dots.get(i * 2 + 1);
		}
		for (int i = n - 2; i >= 0; i--) {
			left[i] = left[i + 1] + Math.hypot(x[i + 1] - x[i], z[i + 1] - z[i]);
		}
	}

	/** Куда смотреть и сколько осталось: x, z, блоки. Нет дороги - прямо на цель */
	public static double[] aim(double px, double pz, double tx, double tz) {
		double straight = Math.hypot(tx - px, tz - pz);
		int n = x.length, best = -1;
		double least = Double.MAX_VALUE;
		for (int i = 0; i < n; i++) {
			double far = Math.hypot(x[i] - px, z[i] - pz);
			if (far < least) {
				least = far;
				best = i;
			}
		}
		// дорога другой цели ещё не сменилась или до цели ближе, чем до дороги
		if (best < 0 || Math.hypot(x[n - 1] - tx, z[n - 1] - tz) > 260 || straight < least || straight < 60) {
			return new double[]{tx, tz, straight};
		}
		double tail = Math.hypot(x[n - 1] - tx, z[n - 1] - tz), all = least + left[best] + tail;
		if (least > AHEAD) {
			return new double[]{x[best], z[best], all};
		}
		int to = best;
		while (to < n - 1 && left[best] - left[to] < AHEAD) {
			to++;
		}
		return to == n - 1 && left[best] < AHEAD ? new double[]{tx, tz, all} : new double[]{x[to], z[to], all};
	}
}
