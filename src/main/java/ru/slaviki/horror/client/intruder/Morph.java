package ru.slaviki.horror.client.intruder;

/** Превращение игрока в Intruder и обратно. Всё зависит от одного числа, поэтому прерванное на середине идёт назад без скачка. */
final class Morph {
	private static final float SECONDS = 1.5f;
	private double last = Double.NaN;
	/** 0 - чужой скин цел, 1 - стоит он сам */
	private float now;

	void update(double time, boolean mask) {
		float want = mask ? 0 : 1;
		float step = (float) (time - last) / SECONDS;
		// впервые увидели или давно не видели - сразу готовое
		now = !(step >= 0 && step < 1) ? want : now < want ? Math.min(want, now + step) : Math.max(want, now - step);
		last = time;
	}

	boolean active() {
		return now > 0 && now < 1;
	}

	boolean masked() {
		return now == 0;
	}

	/** Сколько скина ещё не осыпалось */
	float skin() {
		return 1 - part(.18f, .80f);
	}

	/** Скин темнеет до того, как посыпаться */
	float dark() {
		return part(0, .40f);
	}

	/** Сколько тела уже проступило */
	float body() {
		return part(.12f, .62f);
	}

	/** Вытягивается от роста игрока до своего */
	float growth() {
		return part(.34f, 1);
	}

	private float part(float from, float to) {
		float x = Math.max(0, Math.min(1, (now - from) / (to - from)));
		return x * x * (3 - 2 * x);
	}
}
