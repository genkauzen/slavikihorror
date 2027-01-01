package ru.slaviki.horror.story;

/** Прогноз терминала для приборов вне пакета: та же тетрадь прежней смены, свой расчёт не нужен */
public final class Forecast {
	private Forecast() {
	}

	/** См. {@link Terminal#forecast}: 0 - ясно, 1 - осадки, 2 - шторм, 3 - снежная гроза, 4 - оттепель */
	public static int evening(long seed, long dayTime) {
		return Terminal.forecast(seed, dayTime);
	}
}
