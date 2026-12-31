package ru.slaviki.horror.client.intruder;

import java.util.Locale;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Часы одного тела и память о последних кадрах. Часы говорят мышцам, сколько прошло, и не пугаются лишнего прохода за кадр (тень, отражение в стекле,
 * планшет). Память хранит две последние секунды: когда поза испортилась, в журнал уходит не только плохой кадр, но и то, что к нему привело.
 * Без классов игры: то же самое гоняет tools/stand.sh.
 */
public final class Trace {
	/** Не рисовали дольше - никто не видел, поза ставится сразу. Раньше на столько назад часы шли только у нового тела */
	private static final double LOST = 1;
	/** Обе руки вбок и почти прямые */
	public static final float SPREAD = .80f;
	private static final int FRAMES = 40, NUMBERS = 27;
	private static final String[] NAMES = {"тик", "доля", "dt", "x", "y", "z", "таз", "голова", "сгиб", "шаг", "ноги", "лев.воздух", "прав.воздух", "чучело", "держит", "лезет", "висит",
			"тянется", "стук", "жест", "прячется", "пир", "Т", "локоть-", "локоть+", "кисть-y", "кисть+y"};

	private final float[][] frames = new float[FRAMES][NUMBERS];
	private final String[] views = new String[FRAMES];
	private int next;
	private double last = Double.NaN;

	/** Секунд от прошлого кадра до этого. 0 - тот же миг ещё раз, больше секунды - ставь позу сразу */
	public float step(double now) {
		double gap = now - last;
		if (gap < 0 && gap > -LOST) {
			return 0;       // второй проход за кадр с меньшей долей тика: время не идёт назад
		}
		last = now;
		return gap >= 0 && gap <= LOST ? (float) gap : 10;
	}

	/** Что не так с позой, null - всё в порядке. Дёшево: семь суставов, без единой лишней вершины */
	public static String fault(Skeleton skeleton) {
		for (int i = 0; i <= skeleton.parts.length; i++) {
			Matrix4f m = i < skeleton.parts.length ? skeleton.parts[i] : skeleton.chest;
			float size = m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02(), place = m.m30() + m.m31() + m.m32();
			// сравнение с NaN всегда ложно
			if (!(size > .6f && size < 1.4f && Math.abs(place) < 64)) {
				return (Float.isFinite(size + place) ? "кость растянута: " : "не число: ") + (i < skeleton.parts.length ? Skeleton.PARTS[i] : "chest");
			}
		}
		float spread = spread(skeleton);
		return spread > SPREAD ? String.format(Locale.ROOT, "Т-поза %.2f", spread) : null;
	}

	/** 0..1, насколько тело похоже на Т: меньшая из двух рук, вбок от груди и насколько выпрямлена */
	public static float spread(Skeleton skeleton) {
		Vector3f across = skeleton.chest.transformDirection(new Vector3f(1, 0, 0)).normalize();
		float least = 1;
		for (int i = -1; i <= 1; i += 2) {
			Vector3f arm = skeleton.wrist(i, new Vector3f()).sub(skeleton.shoulder(i, new Vector3f()));
			float far = arm.length();
			least = Math.min(least, Math.max(0, i * arm.dot(across) / far) * Math.max(0, Math.min(1, (far / Skeleton.ARM - .72f) / .2f)));
		}
		return least;
	}

	/** Запомнить кадр. view - откуда смотрят */
	public void note(String view, int tick, float partial, float dt, double x, double y, double z, Muscles.Orders o, Skeleton.State s, float feast, Skeleton skeleton) {
		float[] f = frames[next];
		views[next] = view;
		next = (next + 1) % FRAMES;
		Vector3f left = skeleton.wrist(-1, new Vector3f()), right = skeleton.wrist(1, new Vector3f());
		float[] now = {tick, partial, dt, (float) x, (float) y, (float) z, o.body, o.head, s.bend, s.speed, s.plant, s.feet[0].air, s.feet[1].air, s.cross, s.hold, s.climb, s.hang,
				s.reach, s.knock, Math.max(Math.max(s.rear, s.flinch), Math.max(s.study, s.work)), s.turn, feast, spread(skeleton),
				left.distance(skeleton.shoulder(-1, new Vector3f())), right.distance(skeleton.shoulder(1, new Vector3f())), left.y, right.y};
		System.arraycopy(now, 0, f, 0, NUMBERS);
	}

	/** Последние кадры таблицей, старые сверху */
	public String dump() {
		StringBuilder out = new StringBuilder(String.join("\t", NAMES)).append("\tвид\n");
		for (int i = 0; i < FRAMES; i++) {
			int at = (next + i) % FRAMES;
			if (views[at] == null) {
				continue;
			}
			for (float v : frames[at]) {
				out.append(v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v)).append('\t');
			}
			out.append(views[at]).append('\n');
		}
		return out.toString();
	}
}
