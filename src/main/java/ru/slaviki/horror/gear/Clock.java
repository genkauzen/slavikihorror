package ru.slaviki.horror.gear;

/** Игровое время часами: 0 тиков - 06:00 */
public final class Clock {
	private Clock() {
	}

	public static String text(long dayTime) {
		long minutes = Math.floorMod(dayTime + 6000, 24000L) * 60 / 1000;
		return "%02d:%02d".formatted(minutes / 60, minutes % 60);
	}

	/** С секундами, для камер */
	public static String seconds(long dayTime) {
		long seconds = Math.floorMod(dayTime + 6000, 24000L) * 3600 / 1000;
		return "%02d:%02d:%02d".formatted(seconds / 3600, seconds / 60 % 60, seconds % 60);
	}
}
