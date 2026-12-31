package ru.slaviki.horror.night;

import net.minecraft.util.Mth;

/** Когда темно. Общий для сервера и клиента: Intruder позже спросит то же самое. */
public final class Night {
	/** Темнеет чуть раньше ванили (12000), светает чуть позже (24000) */
	private static final int DUSK = 11300;
	private static final int DARK = 13300;
	private static final int DAWN = 22700;
	private static final int LIGHT = 24600;

	private Night() {
	}

	/** 1 - день, 0 - глухая ночь, между ними плавно */
	public static float daylight(long dayTime) {
		int t = (int) Math.floorMod(dayTime, 24000L);
		// зимой темнеет раньше и светает позже
		int dusk = DUSK - (int) (1900 * Winter.now()), dawn = DAWN + (int) (900 * Winter.now());
		if (t < LIGHT - 24000) {
			t += 24000;      // первые минуты утра ещё светает
		}
		if (t >= dawn) {
			return smooth((t - dawn) / (float) (LIGHT - dawn));
		}
		return 1 - smooth((t - dusk) / (float) (DARK - DUSK));
	}

	/** Номер дня с начала мира, первый день - 1 */
	public static long day(long dayTime) {
		return Math.floorDiv(dayTime, 24000L) + 1;
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}
}
