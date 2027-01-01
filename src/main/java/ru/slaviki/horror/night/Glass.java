package ru.slaviki.horror.night;

/** Как ведёт себя стекло ночью: чернеет, светится, оттаивает. Только числа, без классов игры: проверяет tools/glass.sh */
public final class Glass {
	/** Насколько глубока чернота за стеклом. Кто стоит ближе к окну, того освещает комната, и его видно */
	public static final double HOOD = 2.2;
	/** Прижался ближе первого - видно двор, дальше второго - только себя */
	private static final double PRESSED = .75, AWAY = 1.9;
	/** Клеток на блок в тающем инее */
	public static final int CELLS = 32;

	private Glass() {
	}

	private static float smooth(double from, double to, double x) {
		double t = Math.max(0, Math.min(1, (x - from) / (to - from)));
		return (float) (t * t * (3 - 2 * t));
	}

	/**
	 * Насколько черно окно из комнаты. inside, outside - свет ламп по обе стороны, 0..15; day - дневной свет, 0..1; away - от глаз до стекла.
	 * Погасил лампу или прижался лбом - видно, кто снаружи.
	 */
	public static float black(float inside, float outside, float day, double away) {
		return .965f * smooth(3, 8, inside - outside * .8) * (1 - smooth(.12, .5, day)) * smooth(PRESSED, AWAY, away);
	}

	/** Насколько окно светится жёлтым для того, кто на улице. Издалека сильнее: вблизи видно комнату */
	public static float amber(float inside, float day, double away) {
		return smooth(4, 11, inside) * (1 - smooth(.15, .6, day)) * (.10f + .45f * smooth(5, 26, away));
	}

	/** Докуда вверх видно сквозь окно: eye - высота глаз, top - верх стекла, near - до стекла, far - до того, на что смотрят */
	public static double reach(double eye, double top, double near, double far) {
		return eye + (top - eye) * far / near;
	}

	/** Замёрзшее стекло светится всё целиком и вблизи тоже: комнаты сквозь него не видно */
	public static float amber(float inside, float day, double away, boolean frost) {
		return frost ? Math.max(amber(inside, day, away), .34f * smooth(3, 10, inside) * (1 - smooth(.15, .6, day))) : amber(inside, day, away);
	}

	/** Свет из окна на снегу: ступенька за ступенькой слабее, 0 - дальше пяти блоков */
	public static float spill(float inside, float day, double from) {
		return smooth(4, 11, inside) * (1 - smooth(.12, .5, day)) * (float) Math.pow(Math.max(0, 1 - from / 5), 1.6);
	}

	/** Отражение стоит за стеклом на этой глубине. Кто прижался к стеклу снаружи, тот ближе и закрывает его собой */
	public static final double GHOST = 1.2;

	/**
	 * Во сколько раз поджать отражение к глазу, чтобы картинка не изменилась, а само оно легло перед чернотой, но за тем, кто стоит у стекла.
	 * eye - от глаза до стекла, near - от стекла до ближней точки отражения.
	 */
	public static double squeeze(double eye, double near) {
		return Math.min(1, (eye + GHOST) / (eye + Math.max(.03, near)));
	}

	/** Где на рисунке точка стекла, если узор растёт от края: 0 - снизу, 1 - сверху, 2 - слева, 3 - справа. a, b - по стеклу вправо и вверх, 0..1 */
	public static float[] edge(int edge, float a, float b) {
		return switch (edge) {
			case 0 -> new float[]{a, 1 - b};
			case 1 -> new float[]{1 - a, b};
			case 2 -> new float[]{b, 1 - a};
			default -> new float[]{1 - b, a};
		};
	}

	/** Место в узоре на два блока: at - координата блока, part - доля внутри него */
	public static float half(int at, float part) {
		return (Math.floorMod(at, 2) + part) / 2;
	}

	/** То же для узора, который растёт из угла окна */
	public static float[] corner(boolean right, boolean top, float a, float b) {
		return new float[]{right ? 1 - a : a, top ? b : 1 - b};
	}

	/** Осталось ли инея в точке. x, y - в блоках от середины пятна, r - размер: 0 - ещё не тронуто, 1 - вся ладонь. 0 - чисто, 1 - иней */
	public static float palm(double x, double y, double r) {
		if (r <= 0) {
			return 1;
		}
		double d = Math.hypot(x, y / 1.15) - .105;
		// четыре длинных пальца и большой в сторону
		double[][] fingers = {{-.075, .10, -.115, .33}, {-.025, .12, -.035, .40}, {.028, .12, .045, .38}, {.075, .09, .115, .30}, {-.09, -.01, -.205, .115}};
		for (double[] f : fingers) {
			d = Math.min(d, segment(x, y, f[0], f[1], f[2], f[3]) - .021);
		}
		// тепло идёт от середины ладони к кончикам
		double warm = Math.max(0, Math.hypot(x, y) - .46 * r * 1.1);
		return smooth(-.012, .03, Math.max(d, warm));
	}

	/** Круг от дыхания или лба */
	public static float round(double x, double y, double r) {
		return r <= 0 ? 1 : smooth(-.05, .05, Math.hypot(x, y) - .30 * r);
	}

	private static double segment(double x, double y, double ax, double ay, double bx, double by) {
		double dx = bx - ax, dy = by - ay, t = Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)));
		return Math.hypot(x - ax - dx * t, y - ay - dy * t);
	}

	/** Размер пятна через age тиков: греет grow тиков, держится stay, потом затягивает обратно за десять секунд */
	public static double thaw(double age, int grow, int stay) {
		return age < 0 ? 0 : age < grow ? smooth(0, grow, age) : age < grow + stay ? 1 : 1 - smooth(0, 200, age - grow - stay);
	}
}
