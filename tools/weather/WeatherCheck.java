package ru.slaviki.horror.night;
/** Календарь особой погоды в числах: tools/weather.sh */
public class WeatherCheck {
	public static void main(String[] a) {
		int bad = 0, thaws = 0, thunder = 0, storms = 0, pairs = 0; double lull = 0;
		for (long seed = 1; seed <= 500; seed++) {
			int month = 0;
			for (long d = 0; d < 31; d++) {
				boolean thaw = Weather.thaw(seed, d); month += thaw ? 1 : 0; pairs += thaw && Weather.thaw(seed, d + 1) ? 1 : 0;
				boolean st = !thaw && d % 4 == 2; storms += st ? 1 : 0;
				Weather.Storms s = x -> !Weather.thaw(seedOf, x) && x % 4 == 2 ? new int[]{13000, 21000} : null; seedOf = seed;
				for (int t = 0; t < 24000; t += 100) {
					var k = Weather.at(seed, d * 24000 + t, s);
					if (k == Weather.Kind.LULL) lull += 100;
					if (st && t >= 13000 && t < 21000 && k != (Weather.thunder(seed, d) ? Weather.Kind.THUNDER : Weather.Kind.PLAIN)) bad++;
					if (thaw && t >= 5000 && t < 13500 && k != Weather.Kind.THAW) bad++;
					if (thaw && t >= 13500 && k != Weather.Kind.CRUST) bad++;
				}
				thunder += st && Weather.thunder(seed, d) ? 1 : 0;
			}
			if (month != 2) bad++;
			thaws += month;
		}
		double part = thunder / (double) storms;
		System.out.printf("оттепелей за декабрь %.2f, подряд %d, гроз среди метелей %.0f%%, штиля после метели %.1f мин, ошибок расписания %d%n", thaws / 500., pairs, part * 100, lull / storms / 1200, bad);
		System.exit(bad > 0 || pairs > 0 || part < .3 || part > .5 ? 1 : 0);
	}
	static long seedOf;
}
