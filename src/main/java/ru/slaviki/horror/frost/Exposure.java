package ru.slaviki.horror.frost;

import java.util.SplittableRandom;

final class Exposure {
	static final int SUNSET = 12000;
	enum Phase { CLEAR, WARNING, DUSK, PEAK, DAWN }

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
	int exposed;
	int critical;

	boolean step(boolean deadly, float warmth, float needed, boolean sheltered, boolean slowDay) {
		return step(deadly, warmth, needed, sheltered, slowDay ? .5f : 1f);
	}

	boolean step(boolean deadly, float warmth, float needed, boolean sheltered, float rate) {
		if (sheltered || warmth >= needed) {
			seconds = Math.max(0, seconds - 8);
			exposed = Math.max(0, exposed - 8);
		} else {
			float deficit = (needed - warmth) / Math.max(1, needed);
			seconds = Math.min(120, seconds + deficit * rate);
			exposed = Math.min(180, exposed + 1);
		}
		if (!deadly || seconds < 119.999) {
			critical = 0;
			return false;
		}
		return ++critical % 3 == 0;
	}
}
