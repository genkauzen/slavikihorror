package ru.slaviki.horror.frost;

import java.util.SplittableRandom;

final class Exposure {
	static final int SUNSET = 12000;
	enum Phase { CLEAR, WARNING, DUSK, PEAK, DAWN }

	// По одной ночи на пятидневку. Сдвиг на сутки даёт промежутки от четырёх до шести.
	static boolean scheduled(long seed, long first, long day, long order) {
		if (day <= first) return false;
		long offset = day - first - 3;
		return day == order || offset >= 0 && offset % 5 == new SplittableRandom(seed + offset / 5).nextInt(2);
	}

	static Phase phase(boolean scheduled, int tick) {
		if (!scheduled || tick < 6000) return Phase.CLEAR;
		if (tick < SUNSET) return Phase.WARNING;
		if (tick < 13000) return Phase.DUSK;
		return tick < 23000 ? Phase.PEAK : Phase.DAWN;
	}

	double seconds;
	int critical;

	boolean step(Phase phase, float heat, float insulation) {
		if (phase != Phase.PEAK || heat > 0) {
			seconds = Math.max(0, seconds - 8 * Math.max(1, heat));
			critical = 0;
			return false;
		}
		seconds = Math.min(120, seconds + 1.0 / Math.max(1, insulation));
		return seconds >= 119.99999 && ++critical % 3 == 1;
	}
}
