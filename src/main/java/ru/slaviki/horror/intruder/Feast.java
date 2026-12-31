package ru.slaviki.horror.intruder;

/**
 * Одна хореография поедания камеры на всех: сервер, тот, кто смотрит с планшета, и тот, кто стоит сбоку, считают её из одного числа -
 * сколько тиков прошло от начала. Только числа, без классов игры: проверяется и рисуется без Minecraft (tools/feast.sh).
 *
 * Оси тела как в Skeleton: Y вверх от ступней, лицо в +Z, левое в -X. Он стоит на месте, поэтому штатив для него неподвижен.
 */
public final class Feast {
	/** Заметил: сначала взгляд, потом наклон и пауза перед самым объективом */
	public static final int NOTICE = 0, STUDY = 24, REACH = 56;
	/** Пальцы сомкнулись. До этого тика камеру ещё можно спасти, после него исход один */
	public static final int GRAB = 74;
	/** Корпус сорван с крепления, поднесён к пасти, пасть раскрыта и ждёт */
	public static final int TORN = 84, RAISED = 112;
	/** Зубы сошлись на объективе: в этот тик обрывается картинка и пропадает канал */
	public static final int BITE = 128;
	public static final int BITES = 5, EVERY = 14;
	/** Последний кусок во рту: рука пуста и опускается, дожёвывает, оглядывается */
	public static final int EMPTY = BITE + EVERY * (BITES - 1) + 6, LOOK = EMPTY + 34, END = LOOK + 40;

	/** Сколько до камеры от середины тела, блоков: ставит Smash, на это же рассчитан хват */
	public static final double STAND = 2.4;

	/** Где камера и как повёрнута, в осях тела. Углы в радианах. */
	public static final class Spot {
		public float x, y, z;
		/** 0 - объектив смотрит на него (в -Z) */
		public float yaw;
		/** плюс - объектив вниз */
		public float pitch;
		public float roll;

		public void set(Spot from) {
			x = from.x;
			y = from.y;
			z = from.z;
			yaw = from.yaw;
			pitch = from.pitch;
			roll = from.roll;
		}
	}

	private Feast() {
	}

	public static boolean held(float t) {
		return t >= GRAB && t < EMPTY;
	}

	/** Сколько раз уже откусил */
	public static int bites(float t) {
		return t < BITE ? 0 : Math.min(BITES, 1 + (int) ((t - BITE) / EVERY));
	}

	/** Сколько камеры, считая от объектива, уже нет после стольких укусов, блоки. Целая - .61 */
	public static float eaten(int bites) {
		return EATEN[bites];
	}

	private static final float[] EATEN = {0, .20f, .285f, .365f, .44f, 1};
	/** Объектив впереди оси штатива */
	public static final float LENS = 5.5f / 16;
	/** От зубов до объектива, когда камера поднята: лицо занимает весь кадр, но ещё видно целиком. И на сколько голова бросается вперёд, кусая */
	public static final float GAP = .50f, LUNGE = .14f;

	/** Доля пути от крепления к пасти, 0..1 */
	public static float way(float t) {
		return smooth((t - TORN) / (RAISED - TORN));
	}

	/** Насколько согнут: присаживается к объективу, а с камерой в руке распрямляется наполовину. Эту же осанку должны знать ноги (Gait) и сервер */
	public static float bend(float t) {
		return t < TORN ? .32f * smooth((t - 9) / 13) + .68f * smooth((t - STUDY - 1) / 20) : lerp(lerp(1, .40f, smooth((t - TORN - 2) / 26)), 0, smooth((t - EMPTY - 12) / 34));
	}

	/** Тиков от начала укуса номер bites(t), 0..EVERY; после последнего считает дальше */
	public static float into(float t) {
		return t - BITE - EVERY * (Math.max(1, bites(t)) - 1);
	}

	/** 0..1: зубы бросаются на камеру и доходят до неё ровно в тик укуса */
	public static float strike(float t) {
		float next = t < BITE ? BITE : BITE + EVERY * bites(t), left = next - t;
		return next > BITE + EVERY * (BITES - 1) ? 0 : left < 3.2f ? (1 - left / 3.2f) * (1 - left / 3.2f) : 0;
	}

	/** 0..1..0: сразу после укуса голова рвёт кусок на себя, рука держит */
	public static float tear(float t) {
		float in = into(t);
		return t < BITE || in > 7 ? 0 : in < 1 ? 0 : (float) Math.sin((in - 1) / 6 * Math.PI);
	}

	/**
	 * Камера в руке. pivot - ось головы штатива (TripodEntity.PIVOT) в осях тела, mouth - его зубы в поднятой позе (GrabView.mouth), yaw и pitch - куда
	 * повёрнут объектив до захвата относительно «на него».
	 */
	public static void carry(float t, float pivotX, float pivotY, float pivotZ, float yaw, float pitch, float mouthX, float mouthY, float mouthZ, Spot out) {
		float way = way(t), closer = smooth((t - TORN) / 22), arc = (float) Math.sin(way * Math.PI);      // сперва тянет к себе, потом поднимает
		// два рывка: первый только шатает, второй срывает
		float pull = t < GRAB || t > TORN ? 0 : (t - GRAB) / (TORN - GRAB), tug = (float) (pull < .45f ? .55 * Math.sin(pull / .45 * Math.PI) : Math.sin((pull - .45) / .55 * Math.PI));
		float strike = strike(t), tear = tear(t), near = smooth((t - RAISED) / (BITE - RAISED)) * .10f;
		// где камера стоит у зубов: сперва в просвете перед пастью, с каждым укусом ближе, ведь остаток короче
		int bites = bites(t);
		float ahead = LENS + GAP - near, bite = LENS + LUNGE - eaten(Math.min(BITES - 1, bites + 1)) + (bites >= BITES - 1 ? -.02f : 0);
		if (t >= BITE) {
			float from = LENS + LUNGE - eaten(Math.min(BITES - 1, bites)) + (bites >= BITES ? -.02f : 0);
			ahead = from + .17f * smooth((into(t) - .5f) / 4) - .03f * smooth((into(t) - 8) / 4);
		}
		out.x = lerp(pivotX, mouthX, way) - .12f * arc + .035f * tear * (bites % 2 == 0 ? 1 : -1);
		out.y = lerp(pivotY, mouthY - .02f, way) + .035f * tug - .05f * strike - (t < BITE ? 0 : .07f * smooth((into(t) - .5f) / 4) * (1 - strike) + .03f);
		out.z = lerp(pivotZ, mouthZ + ahead, closer) - .07f * tug;
		out.z = lerp(out.z, mouthZ + bite, strike);
		out.yaw = lerp(yaw, 0, smooth((t - GRAB - 1) / 20));
		out.pitch = lerp(pitch, -.06f, way) - .10f * tug - .34f * arc;
		out.roll = t < GRAB ? 0 : .20f * tug + .17f * arc + (t < BITE ? 0 : .30f * tear * (bites % 2 == 0 ? 1 : -1));
	}

	static float smooth(float x) {
		x = Math.max(0, Math.min(1, x));
		return x * x * (3 - 2 * x);
	}

	static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}
}
