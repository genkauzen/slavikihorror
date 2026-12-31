package ru.slaviki.horror.intruder;

import net.minecraft.server.level.ServerLevel;

/** Что он задумал на ближайшую ночь: для снимка фотоловушки. Если его потом рассердить, планы изменятся. */
public final class Forecast {
	private Forecast() {
	}

	/** Уже даёт о себе знать */
	public static boolean shows(ServerLevel level) {
		return Memory.of(level).phase(level) > 0;
	}

	/** Имя кадра: AWAY, WATCH, HOUSE, FRIENDS, HUNT */
	public static String next(ServerLevel level) {
		Evening evening = Memory.of(level).evening(level);
		return evening == Evening.QUIET ? "AWAY" : evening.name();
	}
}
