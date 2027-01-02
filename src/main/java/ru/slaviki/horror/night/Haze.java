package ru.slaviki.horror.night;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Зимний воздух: погода есть всегда, даже когда осадков нет. Каждые пять минут он меняется сам, плавно и одинаково у всех.
 * Видимость гуляет, а не режется: дымка лежит на земле, приходит грядами, в лесу темнее и чище, чем на опушке.
 */
public final class Haze {
	/** Снежная дымка, ясный мороз с ледяной пылью, позёмка */
	public enum Kind { MIST, FROST, DRIFT }

	/** murk - муть, flakes - сколько хлопьев, glitter - ледяная пыль, wind - ветер в блоках за секунду */
	public record Air(float murk, float flakes, float glitter, float wind) {
		Air to(Air other, float t) {
			return new Air(Mth.lerp(t, murk, other.murk), Mth.lerp(t, flakes, other.flakes), Mth.lerp(t, glitter, other.glitter), Mth.lerp(t, wind, other.wind));
		}
	}

	private static final int LASTS = 6000, TURNS = 1400;
	private static final Air MIST = new Air(1.3f, .11f, .1f, .5f), FROST = new Air(.38f, .03f, 1, .25f), DRIFT = new Air(.62f, .08f, .25f, 3.4f),
			DEADLY_DRIFT = new Air(.85f, .18f, .45f, 5.2f),
			SNOWFALL = new Air(1.75f, 1, 0, 1.1f), BLIZZARD = new Air(2.6f, 1, 0, 9),
			THUNDER = new Air(1.9f, 1, 0, 2), DRIZZLE = new Air(2.15f, .42f, 0, .8f), LULL = new Air(.22f, 0, .5f, .05f), CRUST = new Air(.45f, 0, 1, .3f),
			FOG = new Air(2.95f, .04f, .15f, .18f);

	private Haze() {
	}

	public static Kind kind(long dayTime) {
		return pick(Math.floorDiv(dayTime, (long) LASTS));
	}

	private static Kind pick(long turn) {
		RandomSource random = RandomSource.create(turn * 0x9E3779B97F4A7C15L + 11);
		random.nextInt();
		float roll = random.nextFloat();
		return roll < .55f ? Kind.MIST : roll < .77f ? Kind.DRIFT : Kind.FROST;
	}

	private static Air of(Kind kind) {
		return switch (kind) {
			case MIST -> MIST;
			case FROST -> FROST;
			case DRIFT -> DRIFT;
		};
	}

	/** Воздух сейчас. rain и storm - ванильные уровни осадков и грозы. */
	public static Air at(long dayTime, float partial, float rain, float storm) {
		long turn = Math.floorDiv(dayTime, (long) LASTS);
		float t = Mth.clamp((Math.floorMod(dayTime, (long) LASTS) + partial) / TURNS, 0, 1);
		return of(pick(turn - 1)).to(of(pick(turn)), t * t * (3 - 2 * t)).to(SNOWFALL, rain).to(BLIZZARD, storm);
	}

	/** То же с особой погодой. settled - насколько она уже установилась вместо прежней */
	public static Air at(long dayTime, float partial, float rain, float storm, Weather.Kind was, Weather.Kind now, float settled) {
		Air plain = at(dayTime, partial, rain, storm);
		return special(plain, was, rain, storm, dayTime, partial).to(special(plain, now, rain, storm, dayTime, partial), settled);
	}

	/** Воздух в этом мире прямо сейчас, на обеих сторонах */
	public static Air now(net.minecraft.world.level.Level level, float partial) {
		if (ru.slaviki.horror.frost.Climate.storm(level)) return BLIZZARD;
		if ((!level.isClientSide && ru.slaviki.horror.park.Atlas.on() || level.isClientSide && ru.slaviki.horror.frost.Climate.clientSnapshot() != null)
				&& ru.slaviki.horror.frost.Climate.kind(level) == ru.slaviki.horror.frost.Climate.Kind.DEADLY) {
			return DEADLY_DRIFT;
		}
		return at(level.getDayTime(), partial, level.getRainLevel(partial), Storm.force(level, partial), Weather.was(), Weather.now(), Weather.settled(level.getGameTime(), partial));
	}

	private static Air special(Air plain, Weather.Kind kind, float rain, float storm, long dayTime, float partial) {
		return switch (kind) {
			case PLAIN -> plain;
			case THUNDER -> plain.to(THUNDER, storm);
			case THAW -> plain.to(DRIZZLE, Math.max(.4f, rain));
			case CRUST -> CRUST;
			case LULL -> LULL;
			case FOG -> {
				// плотные гряды тумана плавно накатывают и чуть расходятся, одинаково у всех по времени мира
				double wave = .5 + .5 * Math.sin((dayTime + partial) / 480.0);
				float bank = (float) (.82 + .36 * wave);
				yield new Air(FOG.murk * bank, FOG.flakes, FOG.glitter, FOG.wind * (float) (.8 + .4 * (1 - wave)));
			}
		};
	}
}
