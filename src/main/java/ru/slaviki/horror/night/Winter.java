package ru.slaviki.horror.night;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.Level;
import sereneseasons.api.season.SeasonHelper;

/** Насколько сейчас зима: 0 - нет, 1 - самая середина. Берёт из Serene Seasons, без него плавно ведёт календарь сам. Обновляется на обеих сторонах. */
public final class Winter {
	private static volatile float now;

	private Winter() {
	}

	public static float now() {
		return now;
	}

	public static void update(Level level) {
		if (FabricLoader.getInstance().isModLoaded("sereneseasons")) {
			now = Bridge.depth(level);
		} else {
			now = fallback(level);
		}
	}

	/** Без Serene Seasons: плавный ход по дню мира (с 1-го дня 0.25, с 6-го зима, с 16-го глубокая). */
	private static float fallback(Level level) {
		long day = Math.max(1L, Night.day(level.getDayTime()));
		int cycle = (int) Math.floorMod(day - 1, 96L);
		if (cycle < 15) {
			return .25f + .75f * (cycle / 15f);
		}
		if (cycle < 45) {
			return 1f;
		}
		if (cycle < 65) {
			return 1f - .75f * ((cycle - 45) / 20f);
		}
		return .25f;
	}

	/** Для тестов и съёмки */
	public static void set(float depth) {
		now = depth;
	}

	private static final class Bridge {
		static float depth(Level level) {
			return switch (SeasonHelper.getSeasonState(level).getSubSeason()) {
				case LATE_AUTUMN -> .3f;
				case EARLY_WINTER -> .7f;
				case MID_WINTER -> 1;
				case LATE_WINTER -> .8f;
				case EARLY_SPRING -> .25f;
				default -> 0;
			};
		}
	}
}
