package ru.slaviki.horror.night;

/**
 * Полярное сияние: примерно в каждую третью ночь и всегда 31 декабря. Зависит только от времени мира, поэтому у друзей оно одинаковое.
 * Облака его прячут: ночью со снегом его не видно, какой бы ни была сила. Без классов игры.
 */
public final class Aurora {
	private static final double NIGHTS = .36;
	/** Счёт суток с нуля: 31 декабря */
	private static final int NEW_YEAR = 30;
	/** Разгорается после полной темноты, гаснет к рассвету */
	private static final int FROM = 13200, FULL = 15200, FADES = 21200, TO = 22800;

	private Aurora() {
	}

	/** Насколько сильным оно будет этой ночью, 0..1. 0 - не будет */
	public static float night(long day) {
		if (day == NEW_YEAR) {
			return 1;
		}
		long h = (day + 1) * 0x9E3779B97F4A7C15L;
		h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
		h ^= h >>> 32;
		double roll = (h & 0xFFFFFF) / (double) 0x1000000, power = (h >>> 24 & 0xFFFF) / 65535.;
		return roll < NIGHTS ? (float) (.4 + .5 * power) : 0;
	}

	/** Сила сейчас: дышит, то почти гаснет, то вспыхивает на минуту */
	public static float now(long dayTime, float partial) {
		long day = Math.floorDiv(dayTime, 24000L);
		float power = night(day);
		if (power == 0) {
			return 0;
		}
		double t = dayTime - day * 24000 + partial;
		double wave = .72 + .20 * Math.sin(t / 410 + day) + .14 * Math.sin(t / 173 + day * 2.7);
		return (float) (power * wave * smooth((t - FROM) / (FULL - FROM)) * (1 - smooth((t - FADES) / (TO - FADES))));
	}

	private static double smooth(double x) {
		x = Math.max(0, Math.min(1, x));
		return x * x * (3 - 2 * x);
	}
}
