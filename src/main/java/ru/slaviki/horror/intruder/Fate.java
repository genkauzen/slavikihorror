package ru.slaviki.horror.intruder;

import net.minecraft.util.RandomSource;

/**
 * Что будет с пойманным. Первая встреча никогда не смертельна: он пробует. Каждая следующая ближе к смерти,
 * после смерти или трёх спокойных дней счёт начинается заново.
 */
public enum Fate {
	/** Лицо вплотную и крик, без ран */
	SCARE,
	/** Сбивает с ног, рассматривает сверху и уходит */
	KNOCK,
	/** Хватает, крик в лицо, и пасть накрывает целиком */
	KILL;

	static Fate pick(int strikes, float health, int phase, RandomSource random) {
		if (strikes >= 2 || strikes == 1 && random.nextFloat() < (phase > 3 ? .90f : .75f)) {
			return KILL;
		}
		return health <= 6 || random.nextInt(3) == 0 ? SCARE : KNOCK;      // еле живого только пугает
	}
}
