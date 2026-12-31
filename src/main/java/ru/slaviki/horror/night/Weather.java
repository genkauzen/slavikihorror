package ru.slaviki.horror.night;

/**
 * Особая погода поверх снега и метели. Правило каждой в одну фразу:
 * снежная гроза - «молния показывает всё, и тебя тоже»; оттепель - «следы плывут, сегодня не прочитаешь»;
 * наст - «следов не остаётся, зато каждый шаг хрустит»; штиль после метели - «слышно далеко, и любой след на снегу чей-то».
 * Расписание считает сервер, клиенту оно приходит. Без классов игры: проверяет tools/weather.sh
 */
public final class Weather {
	public enum Kind { PLAIN, THUNDER, THAW, CRUST, LULL, FOG }

	/** Когда начинается и кончается оттепель и до какого часа следующего дня держится наст. Тики от начала дня */
	static final int THAWS = 5000, FREEZES = 13500, CRUSTED = 24000 + 11000;
	/** Когда может стелиться плотный морозный туман: с вечера до рассвета */
	private static final int FOG_FROM = 12500, FOG_TO = 23000;
	/** Сколько держится штиль после метели и за сколько до смены её слышно */
	private static final int LULL = 7000;
	public static final int OMEN = 20 * 90;
	/** За сколько тиков воздух перестраивается */
	private static final int TURNS = 600;
	/** Доля метелей, внутри которых гроза; доля спокойных вечеров с туманом */
	private static final double THUNDERS = .4, FOGS = .28;
	private static final int MONTH = 31;

	/** Сейчас и что было до этого. На обеих сторонах */
	private static volatile Kind now = Kind.PLAIN, was = Kind.PLAIN, next = Kind.PLAIN;
	private static volatile long since = Long.MIN_VALUE / 2, turns = Long.MAX_VALUE;

	private Weather() {
	}

	public static Kind now() {
		return now;
	}

	static Kind was() {
		return was;
	}

	/** Что придёт следом. Пока до смены дольше предвестия - то же, что сейчас */
	public static Kind coming(long gameTime) {
		return turns - gameTime <= OMEN && turns > gameTime ? next : now;
	}

	/** Сколько тиков осталось до смены погоды (0..OMEN) */
	public static int left(long gameTime) {
		if (turns == Long.MAX_VALUE) {
			return 0;
		}
		return (int) Math.max(0, Math.min(OMEN, turns - gameTime));
	}

	/** Насколько нынешняя погода уже установилась, 0..1 */
	public static float settled(long gameTime, float partial) {
		double t = Math.max(0, Math.min(1, (gameTime - since + partial) / TURNS));
		return (float) (t * t * (3 - 2 * t));
	}

	/** Доля указанной погоды прямо сейчас с учётом плавного перехода, 0..1 */
	public static float presence(Kind kind, long gameTime, float partial) {
		float s = settled(gameTime, partial);
		return (now == kind ? s : 0f) + (was == kind ? 1f - s : 0f);
	}

	/** Сменить. turnsAt - когда по времени мира сменится на after */
	public static void set(Kind kind, long gameTime, Kind after, long turnsAt) {
		if (kind != now) {
			was = now;
			now = kind;
			since = gameTime;
		}
		next = after;
		turns = turnsAt;
	}

	/** Новый мир: без переходов */
	public static void clear() {
		now = was = next = Kind.PLAIN;
		since = Long.MIN_VALUE / 2;
		turns = Long.MAX_VALUE;
	}

	/** day с нуля, как в Storm. Две оттепели за месяц: около десятого числа и перед самым Новым годом */
	static boolean thaw(long seed, long day) {
		long month = Math.floorDiv(day, (long) MONTH), date = Math.floorMod(day, (long) MONTH);
		return date == 8 + mix(seed, month, 1) % 4 || date == 20 + mix(seed, month, 2) % 4;
	}

	static boolean thunder(long seed, long day) {
		return mix(seed, day, 3) % 1000 < THUNDERS * 1000;
	}

	static boolean fog(long seed, long day) {
		return mix(seed, day, 4) % 1000 < FOGS * 1000;
	}

	private static int fogStart(long seed, long day) {
		return FOG_FROM + (int) (mix(seed, day, 5) % 4500);
	}

	private static int fogEnd(long seed, long day, int start) {
		return Math.min(FOG_TO, start + 3500 + (int) (mix(seed, day, 6) % 3500));
	}

	private static long mix(long seed, long day, int salt) {
		long x = seed * 31 + day * 0x9E3779B97F4A7C15L + salt * 0xD1B54A32D192ED03L;
		x = (x ^ x >>> 30) * 0xBF58476D1CE4E5B9L;
		x = (x ^ x >>> 27) * 0x94D049BB133111EBL;
		return (x ^ x >>> 31) >>> 1;
	}

	/** Метель дня: с какого тика и по какой. null - её нет */
	interface Storms {
		int[] of(long day);
	}

	static Kind at(long seed, long dayTime, Storms storms) {
		long day = Math.floorDiv(dayTime, 24000L);
		int t = (int) Math.floorMod(dayTime, 24000L);
		for (int back = 0; back <= 1; back++) {
			int at = t + back * 24000;
			int[] storm = storms.of(day - back);
			if (storm != null && at >= storm[0] && at < storm[1]) {
				return thunder(seed, day - back) ? Kind.THUNDER : Kind.PLAIN;
			}
			if (thaw(seed, day - back) && at >= THAWS && at < CRUSTED && (back == 0 || storms.of(day) == null || t < storms.of(day)[0])) {
				return at < FREEZES ? Kind.THAW : Kind.CRUST;
			}
			if (storm != null && at >= storm[1] && at < storm[1] + LULL) {
				return Kind.LULL;
			}
		}
		if (fog(seed, day)) {
			int start = fogStart(seed, day);
			if (t >= start && t < fogEnd(seed, day, start)) {
				return Kind.FOG;
			}
		}
		return Kind.PLAIN;
	}

	/** Во сколько раз дальше слышно шаги по снегу */
	public static double crunch() {
		return now == Kind.CRUST ? 1.5 : 1;
	}

	/** Остаются ли сейчас следы */
	public static boolean prints() {
		return now != Kind.CRUST;
	}
}
