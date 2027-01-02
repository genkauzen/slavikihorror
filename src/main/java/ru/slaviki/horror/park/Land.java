package ru.slaviki.horror.park;

/**
 * Рельеф парка: высота земли в каждой точке, одна и та же в любом мире. Чистая математика без классов игры,
 * поэтому карту можно нарисовать картинкой (tools/atlas.sh). В игру её вносит {@link Steer}.
 */
public final class Land {
	public static final int SEA = 63;
	/** Нетронутая база: вышка и шахта. Ближе FADE блоков к ней карта земли не меняет, там игра сама сводит старое с новым */
	public static final int X0 = -256, Z0 = -16, X1 = 191, Z1 = 335;
	private static final double FADE = 116, BLEND = 110;
	/** Дальше FAR парк кончается и к EDGE переходит в обычный мир */
	static final double FAR = 2150, EDGE = 2600;
	private static final int CX = 0, CZ = 200;

	/** Река с севера на юг: x, z */
	private static final int[][] RIVER = {{420, -2700}, {470, -1900}, {640, -1300}, {760, -800}, {640, -330}, {560, 60}, {640, 380}, {700, 640}, {700, 760}, {620, 1060}, {520, 1400}, {330, 1750}, {240, 2200}, {160, 2900}};

	private Land() {
	}

	// ---------- шум ----------

	private static double grad(int x, int z, int salt, double dx, double dz) {
		long h = x * 341873128712L + z * 132897987541L + salt * 42317861L;
		h = (h ^ h >>> 31) * 0x7FB5D329728EA185L;
		h = (h ^ h >>> 27) * 0x81DADEF4BC2DD44DL;
		double angle = ((h ^ h >>> 33) >>> 11) * 0x1.0p-53 * Math.PI * 2;
		return Math.cos(angle) * dx + Math.sin(angle) * dz;
	}

	/** Плавный шум, -1..1, с пятном размером scale. Решётка повёрнута, чтобы холмы не строились по сторонам света */
	public static double noise(double x, double z, double scale, int salt) {
		double turn = salt * 1.37, cos = Math.cos(turn) / scale, sin = Math.sin(turn) / scale, px = x * cos - z * sin, pz = x * sin + z * cos;
		int ix = (int) Math.floor(px), iz = (int) Math.floor(pz);
		double fx = px - ix, fz = pz - iz;
		double a = grad(ix, iz, salt, fx, fz), b = grad(ix + 1, iz, salt, fx - 1, fz), c = grad(ix, iz + 1, salt, fx, fz - 1), d = grad(ix + 1, iz + 1, salt, fx - 1, fz - 1);
		fx = fx * fx * fx * (fx * (fx * 6 - 15) + 10);
		fz = fz * fz * fz * (fz * (fz * 6 - 15) + 10);
		return Math.clamp((a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz) * 1.6, -1, 1);
	}

	static double smooth(double from, double to, double at) {
		double t = Math.min(1, Math.max(0, (at - from) / (to - from)));
		return t * t * (3 - 2 * t);
	}

	static double lerp(double t, double a, double b) {
		return a + (b - a) * t;
	}

	// ---------- где карта действует ----------

	/** Расстояние до базы, внутри неё 0 */
	public static double base(double x, double z) {
		return Math.hypot(Math.max(0, Math.max(X0 - x, x - X1)), Math.max(0, Math.max(Z0 - z, z - Z1)));
	}

	/** Насколько земля здесь наша: 0 у базы и за парком, 1 посередине */
	public static double weight(double x, double z) {
		double far = Math.hypot(x - CX, z - CZ);
		if (far >= EDGE) {
			return 0;
		}
		return smooth(FADE, FADE + BLEND, base(x, z)) * (1 - smooth(FAR, EDGE, far));
	}

	public static boolean inside(double x, double z) {
		return Math.hypot(x - CX, z - CZ) < EDGE && base(x, z) > 0;
	}

	// ---------- вода ----------

	static double river(double x, double z) {
		// берега петляют
		double wx = x + 26 * noise(x, z, 170, 11) + 8 * noise(x, z, 50, 12);
		// у моста русло прямое
		double near = 1 - smooth(60, 160, Math.hypot(x - Place.MOST.x, z - Place.MOST.z));
		wx = lerp(near, wx, x);
		double best = 1e9;
		for (int i = 1; i < RIVER.length; i++) {
			best = Math.min(best, segment(wx, z, RIVER[i - 1][0], RIVER[i - 1][1], RIVER[i][0], RIVER[i][1]));
		}
		return best;
	}

	static double segment(double x, double z, double ax, double az, double bx, double bz) {
		double dx = bx - ax, dz = bz - az, t = Math.min(1, Math.max(0, ((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz)));
		return Math.hypot(x - ax - dx * t, z - az - dz * t);
	}

	/** Берег озера: меньше 1 - вода */
	static double lake(double x, double z) {
		double a = Math.hypot((x - 1180) / 168, (z + 150) / 128) + .16 * noise(x, z, 90, 13) + .05 * noise(x, z, 30, 14);
		double b = Math.hypot((x + 620) / 70, (z - 980) / 52) + .18 * noise(x, z, 60, 15);
		double c = Math.hypot((x - 160) / 60, (z + 900) / 46) + .18 * noise(x, z, 60, 16);
		// залив у рыбацкой деревни: домики стоят на его льду
		double bay = Math.hypot((x - 992) / 66, (z + 124) / 29) + .05 * noise(x, z, 30, 18);
		return Math.min(Math.min(a, bay), Math.min(b, c));
	}

	// ---------- высота ----------

	/** Земля до площадок и дорог */
	static double wild(double x, double z) {
		double hills = 15 * noise(x, z, 330, 1) + 7 * noise(x, z, 130, 2) + 2.6 * noise(x, z, 48, 3);
		double high = 84 + 7 * noise(x, z, 900, 4) + hills;
		// хребет на севере и на западе: зубцы из перевёрнутого шума
		double wx = x + 60 * noise(x, z, 260, 31), wz = z + 60 * noise(x, z, 260, 32);
		double ridge = 1 - Math.abs(noise(wx, wz, 430, 5)), fine = 1 - Math.abs(noise(wx, wz, 160, 6));
		double north = smooth(-640, -1500, z + 130 * noise(x, z, 500, 7)) * smooth(1250, 700, Math.abs(x + 250) - 300);
		double west = smooth(-1000, -1800, x + 130 * noise(x, z, 500, 8)) * smooth(-1900, -900, z) * (1 - smooth(500, 1000, z));
		double mount = Math.max(north, west);
		high += mount * (20 + 66 * ridge * ridge * ridge + 20 * ridge * fine * fine);
		// гора метеостанции и гора с лыжным склоном
		high = Math.max(high, peak(x, z, Place.VERSHINA.x, Place.VERSHINA.z, 176, 430));
		high = Math.max(high, peak(x, z, -900, -760, 158, 380));
		double river = river(x, z);
		double bank = smooth(16, 120, river);
		high = lerp(bank, Math.min(high, SEA + 6), high);
		high = lerp(smooth(8, 24, river), SEA - 7, high);
		double lake = lake(x, z);
		high = lerp(smooth(1.05, 1.9, lake), Math.min(high, SEA + 5), high);
		return lerp(smooth(.82, 1.12, lake), SEA - 9, high);
	}

	private static double peak(double x, double z, double px, double pz, double top, double wide) {
		double far = Math.hypot(x - px, z - pz) / wide;
		if (far >= 1) {
			return 0;
		}
		double down = 1 - far;
		return 80 + (top - 80) * Math.pow(down, 1.25) + 7 * noise(x, z, 70, 9) * smooth(0, .2, far);
	}

	/** Высота площадки места, уже с лёгкой неровностью. Постройки знают её точно */
	public static int pad(Place place, int x, int z) {
		return (int) Math.round(level(place)) + bump(place, x, z);
	}

	/** Бугры в полблока-блок только по краям: улицы и дворы ровные, чтобы ездить */
	private static int bump(Place place, double x, double z) {
		double out = smooth(.72, .95, Math.hypot(x - place.x, z - place.z) / place.radius);
		return (int) Math.round(1.1 * out * noise(x, z, 46, 17));
	}

	static double level(Place place) {
		return LEVELS[place.ordinal()];
	}

	private static final double[] LEVELS = new double[Place.values().length];

	static {
		for (Place place : Place.values()) {
			double sum = 0;
			int n = 0;
			for (int a = 0; a < 24; a++) {
				double r = place.radius * (a % 3 + 1) / 3.0, at = a * Math.PI / 12;
				sum += Math.max(SEA + 3, wild(place.x + Math.cos(at) * r, place.z + Math.sin(at) * r));
				n++;
			}
			double level = Math.max(SEA + 5, sum / n);
			LEVELS[place.ordinal()] = switch (place) {
				case VERSHINA -> 168;
				case ZAOZERYE -> SEA + 3;
				case MOST -> 71;
				case ZARYANSK -> Math.min(86, level);
				default -> Math.min(104, level);
			};
		}
	}

	/** Мост и колонна стоят на самой дороге, площадка им не нужна */
	public static boolean flat(Place place) {
		return place != Place.MOST && place != Place.KONVOY;
	}

	/** Земля с площадками, но без дорог: по ней дороги ищут путь */
	static double ground(double x, double z) {
		double high = wild(x, z);
		for (Place place : Place.values()) {
			if (!flat(place)) {
				continue;
			}
			double far = Math.hypot(x - place.x, z - place.z), edge = place.radius + 4;
			if (far < edge + 130) {
				double level = level(place), to = edge + Math.min(126, 22 + 2.6 * Math.abs(high - level));
				// домики Заозёрья стоят у самой воды: озеро площадка не засыпает
				double keep = place == Place.ZAOZERYE ? smooth(.9, 1.1, lake(x, z)) : 1;
				high = lerp((1 - smooth(edge, to, far)) * keep, high, Math.round(level) + bump(place, x, z));
			}
		}
		return high;
	}

	/** Насколько густой лес: 0 - поляна, 1 - чаща */
	public static double forest(double x, double z) {
		double patch = noise(x, z, 210, 21) * .62 + noise(x, z, 74, 22) * .38;
		double open = smooth(-.3, .55, patch);
		double high = wild(x, z);
		double wood = open * open * (1 - smooth(132, 160, high)) * .55 + .015;
		// у базы стоит нетронутая чаща: от неё лес редеет языками, а не обрывается стеной
		double near = 1 - smooth(110, 400, base(x, z) + 95 * patch * -1 + 45 * noise(x, z, 110, 23));
		return Math.max(wood, near * (.55 + .45 * near));
	}

	/** Чей здесь климат. Край парка рваный, у базы граница прежняя: там за ней стоят чужие бесснежные пятна */
	static boolean climate(double x, double z) {
		return Math.hypot(x - CX, z - CZ) < FAR - 180 ? weight(x, z) >= .5 : ragged(x, z) + .1 * noise(x, z, 22, 28) >= .5;
	}

	/** Лежит ли на воде лёд. В море кромка ломаная, перед ней битые льдины */
	static boolean frozen(double x, double z) {
		if (Math.hypot(x - CX, z - CZ) < FAR - 180) {
			return weight(x, z) > .5;
		}
		double edge = ragged(x, z);
		return edge > .55 || edge > .3 && noise(x, z, 17, 29) + .5 * noise(x, z, 7, 30) > lerp((edge - .3) / .25, .75, -.35);
	}

	private static double ragged(double x, double z) {
		return weight(x + 130 * noise(x, z, 300, 24) + 40 * noise(x, z, 70, 25), z + 130 * noise(x, z, 300, 26) + 40 * noise(x, z, 70, 27));
	}
}
