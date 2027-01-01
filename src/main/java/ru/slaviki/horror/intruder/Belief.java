package ru.slaviki.horror.intruder;

import java.util.function.IntPredicate;

/**
 * Где человек может быть сейчас. Не знание, а догадка: потерял из виду - она растекается по ходам со скоростью шага, сильнее туда, куда он бежал.
 * Осмотренное и пустое место из неё выпадает. Поэтому он не ходит дважды в один угол, отрезает выходы и понимает, когда искать уже негде.
 * Здесь только числа, без мира: проверяется без игры (tools/mind.sh).
 */
public final class Belief {
	/** Доля, которая за секунду переходит из клетки к соседям, и сколько таких переходов: человек уходит до четырёх блоков в секунду */
	private static final float MOVES = .55f;
	private static final int STRIDES = 4;
	/** Столько остаётся от места, которое осмотрел: в темноте можно и проглядеть */
	private static final float MISSED = .06f;
	/** Насколько далеко смотрит вокруг будущей цели, в блоках */
	private static final double PATCH = 3.5;
	/** За столько секунд бег забывается, и дальше человек мог свернуть куда угодно */
	private static final float FORGETS = .78f;

	private final double[] x, y, z;
	private final boolean[] rests;
	private final int[] near;
	private float[] mass, next;
	private double wayX, wayZ;
	private float drive;

	/** near - по четыре соседа на клетку, -1 - хода нет */
	public Belief(double[] x, double[] y, double[] z, boolean[] rests, int[] near) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.rests = rests;
		this.near = near;
		mass = new float[x.length];
		next = new float[x.length];
	}

	public int size() {
		return x.length;
	}

	public double x(int cell) {
		return x[cell];
	}

	public double y(int cell) {
		return y[cell];
	}

	public double z(int cell) {
		return z[cell];
	}

	public float at(int cell) {
		return mass[cell];
	}

	/** Заметил или услышал: человек где-то здесь, с ошибкой error блоков, и двигался в сторону (wayX, wayZ). false - этого места на карте нет */
	public boolean seed(double px, double py, double pz, double error, double wayX, double wayZ) {
		double wide = Math.max(1, error), sum = 0;
		for (int i = 0; i < mass.length; i++) {
			double dx = x[i] - px, dy = (y[i] - py) * 1.5, dz = z[i] - pz, far = (dx * dx + dy * dy + dz * dz) / (wide * wide);
			next[i] = far > 9 ? 0 : (float) Math.exp(-far);
			sum += next[i];
		}
		if (sum < 1e-4) {
			return false;
		}
		for (int i = 0; i < mass.length; i++) {
			mass[i] = (float) (next[i] / sum);
		}
		double length = Math.hypot(wayX, wayZ);
		this.wayX = length < 1e-4 ? 0 : wayX / length;
		this.wayZ = length < 1e-4 ? 0 : wayZ / length;
		drive = length < 1e-4 ? 0 : 1;
		return true;
	}

	/** Прошла секунда: человек мог уйти дальше или остаться */
	public void second() {
		for (int stride = 0; stride < STRIDES; stride++) {
			java.util.Arrays.fill(next, 0);
			for (int i = 0; i < mass.length; i++) {
				if (mass[i] < 1e-7f) {
					continue;
				}
				double sum = 0;
				double[] pull = PULL.get();
				for (int k = 0; k < 4; k++) {
					int to = near[i * 4 + k];
					pull[k] = to < 0 ? 0 : 1 + drive * 5 * Math.max(-.18, (x[to] - x[i]) * wayX + (z[to] - z[i]) * wayZ);
					sum += pull[k];
				}
				float goes = sum <= 0 ? 0 : mass[i] * (drive > .3f ? .92f : MOVES);
				next[i] += mass[i] - goes;
				for (int k = 0; k < 4 && goes > 0; k++) {
					if (pull[k] > 0) {
						next[near[i * 4 + k]] += (float) (goes * pull[k] / sum);
					}
				}
			}
			float[] was = mass;
			mass = next;
			next = was;
		}
		drive *= FORGETS;
	}

	private static final ThreadLocal<double[]> PULL = ThreadLocal.withInitial(() -> new double[4]);

	/** Осмотрелся: клетки, которые видно и где никого нет. Спрашивает только там, где есть что вычёркивать, и не больше limit раз */
	public void looked(IntPredicate sees, int limit) {
		float least = 0;
		for (float one : mass) {
			least = Math.max(least, one);
		}
		least *= .04f;
		int from = cursor % Math.max(1, mass.length);
		for (int k = 0; k < mass.length && limit > 0; k++) {
			int i = (from + k) % mass.length;
			cursor = i + 1;
			if (mass[i] > least) {
				limit--;
				if (sees.test(i)) {
					mass[i] *= MISSED;
				}
			}
		}
	}

	private int cursor;

	/** Сколько догадки осталось: было 1, около нуля - обошёл всё, куда человек мог уйти ногами */
	public float left() {
		float sum = 0;
		for (float one : mass) {
			sum += one;
		}
		return sum;
	}

	/** Куда идти смотреть: где вероятнее всего и не слишком далеко от него самого. -1 - негде */
	public int best(double px, double py, double pz) {
		int best = -1;
		double top = 0;
		float peak = 0;
		for (float one : mass) {
			peak = Math.max(peak, one);
		}
		for (int i = 0; i < mass.length; i++) {
			// сравнивать всё со всем незачем: места, где почти никого быть не может, целью не станут
			if (!rests[i] || mass[i] < peak * .25f) {
				continue;
			}
			double sum = 0;
			for (int j = 0; j < mass.length; j++) {
				if (mass[j] > 1e-6f && Math.abs(x[j] - x[i]) < PATCH && Math.abs(z[j] - z[i]) < PATCH && Math.abs(y[j] - y[i]) < 2.5) {
					sum += mass[j];
				}
			}
			double worth = sum / (9 + Math.sqrt((x[i] - px) * (x[i] - px) + (y[i] - py) * (y[i] - py) * 4 + (z[i] - pz) * (z[i] - pz)));
			if (worth > top) {
				top = worth;
				best = i;
			}
		}
		return best;
	}
}
