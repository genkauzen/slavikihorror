package ru.slaviki.horror.client.intruder;

import ru.slaviki.horror.intruder.Gait;
import ru.slaviki.horror.intruder.Mood;

/**
 * Мимика. Восемь форм, у каждой своя сила слева и справа: лицо никогда не двигается ровно пополам.
 * При нулевых силах вершины не трогает вовсе, поэтому спокойное лицо - это прежняя модель один в один.
 * Он не чувствует, а повторяет: гримаса приходит на секунду позже повода и остаётся, когда повод уже прошёл. Без классов игры: то же рисует tools/face.sh.
 */
public final class Face {
	/** Надбровье вверх и вниз, глазница шире и уже, щека, угол рта, верхняя губа, челюсть вбок */
	public static final int BROW_UP = 0, BROW_DOWN = 1, WIDE = 2, NARROW = 3, CHEEK = 4, SMILE = 5, LIP = 6, ASIDE = 7, SHAPES = 8;
	/** Дальше лица не видно: не считается */
	public static final float NEAR = 12;
	/** Насколько опаздывает и насколько потом залипает, секунды */
	private static final float LATE = 1, STAYS = 1.5f;

	/** Сила каждой формы: чётные - левая сторона модели (-X), нечётные - правая. Угол рта бывает и вниз, с минусом */
	public final float[] weights = new float[SHAPES * 2];
	private final float[] speeds = new float[SHAPES * 2];
	/** Огоньки в глазницах: 0 - пусто, 1 - смотрит. Взгляд на них: вбок и вверх, -1..1 */
	public float light, eyeX, eyeY;
	private final float[] lightSpeed = new float[1], eyeXSpeed = new float[1], eyeYSpeed = new float[1];
	private Mood shown = Mood.EMPTY, waits = Mood.EMPTY;
	private float since, worn;

	public Mood shown() {
		return shown;
	}

	/** Далеко или лица не видно: спокоен сразу */
	public void rest() {
		java.util.Arrays.fill(weights, 0);
		java.util.Arrays.fill(speeds, 0);
		light = eyeX = eyeY = 0;
		shown = waits = Mood.EMPTY;
		since = worn = 0;
	}

	public boolean calm() {
		for (float w : weights) {
			if (Math.abs(w) > .004f) {
				return false;
			}
		}
		return true;
	}

	/** mood - что он должен чувствовать сейчас. lookX, lookY - куда смотреть относительно лица, радианы */
	public void tick(Mood mood, float lookX, float lookY, float dt) {
		dt = Math.min(dt, .1f);
		if (mood != waits) {
			waits = mood;
			since = 0;
		}
		since += dt;
		worn += dt;
		boolean sharp = mood == Mood.SCREAM;
		if (shown != mood && since > (sharp ? 0 : shown == Mood.EMPTY ? LATE : STAYS)) {
			shown = mood;
			worn = 0;
		}
		for (int i = 0; i < weights.length; i++) {
			int shape = i / 2, side = i % 2 == 0 ? -1 : 1;
			// правая сторона всегда чуть позади левой
			float want = want(shown, shape, side, worn - (side > 0 ? .28f : 0)), time = shown == Mood.SCREAM ? .10f : shown == Mood.ANGRY ? .8f : 1.35f;
			float[] v = {speeds[i]};
			weights[i] = Gait.damp(weights[i], want, v, time, 9, dt);
			speeds[i] = v[0];
		}
		// взгляд быстрый и приходит раньше головы, но и он не щёлкает
		light = Gait.damp(light, shown == Mood.KNOWN || shown == Mood.STUDY || shown == Mood.WEARS || shown == Mood.PLEASED ? 1 : 0, lightSpeed, 1.1f, 2, dt);
		eyeX = Gait.damp(eyeX, Math.max(-1, Math.min(1, lookX / .7f)), eyeXSpeed, .12f, 14, dt);
		eyeY = Gait.damp(eyeY, Math.max(-1, Math.min(1, lookY / .6f)), eyeYSpeed, .12f, 14, dt);
	}

	/** Чего хочет лицо в этом состоянии. t - сколько оно уже длится */
	private static float want(Mood mood, int shape, int side, float t) {
		return switch (mood) {
			case EMPTY -> 0;
			// улыбка сползает: углы рта опускаются, глазницы немигающе раскрыты, челюсть чуть уводит вбок
			case LISTEN -> shape == SMILE ? side < 0 ? -1.4f : -1.05f : shape == BROW_UP ? side < 0 ? .25f : .48f : shape == WIDE ? side < 0 ? .45f : .30f : shape == ASIDE ? .28f : 0;
			case KNOWN -> shape == BROW_UP ? .9f : shape == WIDE ? .8f : shape == SMILE ? -.3f : 0;
			// один глаз резко прищурен, второй пусто таращится, челюсть слегка съезжает набок
			case STUDY -> shape == ASIDE ? .32f : side < 0 ? shape == NARROW ? 1 : shape == BROW_DOWN ? .75f : shape == CHEEK ? .55f : shape == LIP ? .25f : 0 : shape == BROW_UP ? .95f : shape == WIDE ? .62f : shape == SMILE ? -.45f : 0;
			case WEARS -> tries(shape, side, t);
			case PLEASED -> shape == SMILE ? 1 : shape == CHEEK ? .9f : shape == NARROW ? .7f : 0;
			case ANGRY -> shape == ASIDE ? -.22f : side < 0 ? shape == BROW_DOWN ? 1.15f : shape == LIP ? 1 : shape == NARROW ? .52f : shape == CHEEK ? .45f : shape == SMILE ? -.5f : 0 : shape == BROW_DOWN ? .92f : shape == LIP ? .68f : shape == NARROW ? .28f : shape == CHEEK ? .2f : shape == SMILE ? -.22f : 0;
			case SCREAM -> shape == ASIDE ? .24f : side < 0 ? shape == BROW_UP ? 1.12f : shape == WIDE ? 1.2f : shape == LIP ? 1.22f : shape == CHEEK ? .88f : shape == SMILE ? .52f : 0 : shape == BROW_UP ? .82f : shape == WIDE ? 1.05f : shape == LIP ? .95f : shape == CHEEK ? .62f : shape == SMILE ? .18f : 0;
		};
	}

	/** Примеряет твоё лицо: по одной черте за раз, как перед зеркалом. Ни одна не доведена до конца */
	private static float tries(int shape, int side, float t) {
		int slot = (int) (Math.max(0, t) / 2.1f) % 5;
		return switch (slot) {
			case 0 -> shape == BROW_UP ? .9f : 0;
			case 1 -> shape == SMILE ? side < 0 ? .9f : -.5f : shape == CHEEK && side < 0 ? .5f : 0;
			case 2 -> shape == ASIDE ? .9f : shape == NARROW ? .4f : 0;
			case 3 -> shape == SMILE ? -.9f : shape == BROW_UP && side < 0 ? .6f : shape == WIDE ? .5f : 0;
			default -> shape == LIP && side > 0 ? .9f : shape == BROW_DOWN ? .5f : shape == ASIDE ? -.7f : 0;
		};
	}

	// ---------- геометрия ----------

	/** Голова в модели: та же матрица, что HEAD в blender/build_intruder.py. Здесь x - вбок, y - от лица назад, z - вверх, как в скрипте */
	private static final double SIZE = 1.10, LEAN = Math.toRadians(9), COS = Math.cos(LEAN), SIN = Math.sin(LEAN);

	/** Сдвиг вершины лица (место в модели игры) от формы полной силы. out - блоки. false - форма её не касается */
	static boolean shift(int shape, boolean jaw, float px, float py, float pz, float[] out) {
		double by = (-pz + .40) / SIZE, bz = (py - 2.68) / SIZE, x = px / SIZE, y = by * COS + bz * SIN, z = -by * SIN + bz * COS;
		double ax = Math.abs(x), sg = Math.signum(x), dx = 0, dy = 0, dz = 0;
		double front = smooth((-y - .01) / .10);      // затылок, уши и волосы не участвуют
		if (front <= 0) {
			return false;
		}
		double ex = ax - .112, ez = z - .50, e = Math.hypot(ex / .083, ez / .074);
		double brow = z - brow(ax), ridge = Math.exp(-sq(brow / (brow > 0 ? .070 : .032))) * smooth((.27 - ax) / .05);
		double lid = Math.exp(-sq((e - 1) / .55));
		double t = Math.min(1, ax / .205), lip = z - (.238 + .152 * Math.pow(t, 1.7)), corner = Math.exp(-(sq((ax - .195) / .070) + sq((z - .375) / .075)));
		switch (shape) {
			case BROW_UP -> {
				dz = .044 * ridge;
				dy = -.006 * ridge;
			}
			case BROW_DOWN -> {
				dz = -(.040 - .10 * ax) * ridge;       // к переносице сильнее
				dx = -sg * .012 * ridge * smooth(ax / .05);
				dy = -.012 * ridge;
			}
			case WIDE -> {
				dx = sg * .10 * ex * lid * 1.6;
				dz = ez * .34 * lid;
			}
			case NARROW -> {
				dz = -ez * (ez < 0 ? .62 : .30) * lid;      // щурится нижним веком
				dy = -.010 * lid;
			}
			case CHEEK -> {
				double k = Math.exp(-(sq((ax - .150) / .055) + sq((z - .410) / .045)));
				dz = .026 * k;
				dy = -.024 * k;
			}
			case SMILE -> {
				dz = .050 * corner;
				dx = sg * .016 * corner;
				dy = .004 * corner;
			}
			case LIP -> {
				double k = jaw || lip < -.016 ? 0 : lip < 0 ? 1 + lip / .016 * .2 : Math.exp(-sq(lip / .055));
				k *= 1 - .55 * t;
				dz = .034 * k;
				dy = -.010 * k;
			}
			case ASIDE -> dx = jaw ? .040 * smooth((-y + .02) / .22) : .012 * corner;
			default -> { }
		}
		dx *= front;
		dy *= front;
		dz *= front;
		if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) < .0004) {
			return false;
		}
		out[0] = (float) (dx * SIZE);
		out[1] = (float) ((dy * SIN + dz * COS) * SIZE);
		out[2] = (float) (-(dy * COS - dz * SIN) * SIZE);
		return true;
	}

	private static double brow(double ax) {
		double[] xs = {0, .03, .09, .15, .20, .24}, zs = {.572, .578, .598, .606, .588, .555};
		for (int i = 1; i < xs.length; i++) {
			if (ax < xs[i]) {
				return zs[i - 1] + (zs[i] - zs[i - 1]) * (ax - xs[i - 1]) / (xs[i] - xs[i - 1]);
			}
		}
		return zs[zs.length - 1];
	}

	/** Насколько вершина слушается левой стороны (-X): посередине лица стороны смешаны */
	private static float left(float x) {
		return 1 - (float) smooth(x / .10 + .5);
	}

	private static double sq(double v) {
		return v * v;
	}

	private static double smooth(double v) {
		v = Math.max(0, Math.min(1, v));
		return v * v * (3 - 2 * v);
	}

	/** Вершины одной части, которых касается хоть одна форма */
	public static final class Rig {
		private final float[] rest;
		private final int[][] at = new int[SHAPES][];
		private final float[][] by = new float[SHAPES][];
		/** Те же вершины с мимикой, раскладка как у модели: 8 чисел на вершину */
		public final float[] shaped;

		/** vertices - вся модель, от from до to - вершины этой части */
		public Rig(float[] vertices, int from, int to, boolean jaw) {
			rest = java.util.Arrays.copyOfRange(vertices, from * 8, to * 8);
			shaped = rest.clone();
			float[] out = new float[3];
			for (int shape = 0; shape < SHAPES; shape++) {
				int[] index = new int[to - from];
				float[] move = new float[(to - from) * 4];
				int n = 0;
				for (int i = 0; i < to - from; i++) {
					if (shift(shape, jaw, rest[i * 8], rest[i * 8 + 1], rest[i * 8 + 2], out)) {
						index[n] = i * 8;
						move[n * 4] = out[0];
						move[n * 4 + 1] = out[1];
						move[n * 4 + 2] = out[2];
						move[n * 4 + 3] = left(rest[i * 8]);
						n++;
					}
				}
				at[shape] = java.util.Arrays.copyOf(index, n);
				by[shape] = java.util.Arrays.copyOf(move, n * 4);
			}
		}

		public float[] shape(float[] weights) {
			System.arraycopy(rest, 0, shaped, 0, rest.length);
			for (int shape = 0; shape < SHAPES; shape++) {
				float l = weights[shape * 2], r = weights[shape * 2 + 1];
				if (Math.abs(l) + Math.abs(r) < .004f) {
					continue;
				}
				int[] index = at[shape];
				float[] move = by[shape];
				for (int i = 0; i < index.length; i++) {
					float k = r + (l - r) * move[i * 4 + 3];
					shaped[index[i]] += move[i * 4] * k;
					shaped[index[i] + 1] += move[i * 4 + 1] * k;
					shaped[index[i] + 2] += move[i * 4 + 2] * k;
				}
			}
			return shaped;
		}
	}
}
