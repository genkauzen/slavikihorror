package ru.slaviki.horror.gear.client;

import java.util.List;

import ru.slaviki.horror.gear.Alarms;
import ru.slaviki.horror.gear.CamPlan;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.Navigator;

/** Рисует карту в массив пикселей ARGB: рельеф, линии высот, друзья, метки. Без игры, поэтому проверяется картинкой. */
public final class MapPaint {
	public interface Heights {
		int UNKNOWN = Integer.MIN_VALUE;

		/** Высота земли в блоках, UNKNOWN - здесь ещё не были */
		int height(int x, int z);

		boolean water(int x, int z);

		/** Здесь крыша или пол, сделанные человеком */
		default boolean built(int x, int z) {
			return false;
		}
	}

	/** От низин к вершинам: серо-зелёный, семь ступеней */
	private static final int[] TONES = {0x1A2118, 0x232C20, 0x2E3929, 0x3B4834, 0x4B5941, 0x5E6D51, 0x748365};
	private static final int WATER = 0x141B1A, WATER_LINE = 0x1E2A28;
	private static final int LINE = 0x8FA37C, LINE_BOLD = 0xB9CCA4;
	private static final int FRIEND = 0xC2D6B0, SELF = 0xF4FAEA, CAMERA = 0xEAF5DC;

	private MapPaint() {
	}

	public static void paint(int[] out, int w, int h, double cx, double cz, double scale, Heights land) {
		int step = scale <= 2 ? 8 : scale <= 4 ? 16 : 32;
		int[] xs = new int[w + 2];
		for (int i = 0; i < xs.length; i++) {
			xs[i] = (int) Math.floor(cx + (i - .5 - w / 2.0) * scale);
		}
		int[] up = new int[w + 2], row = new int[w + 2], down = new int[w + 2];
		read(land, xs, z(cz, -1, h, scale), up);
		read(land, xs, z(cz, 0, h, scale), row);
		for (int y = 0; y < h; y++) {
			read(land, xs, z(cz, y + 1, h, scale), down);
			int wz = z(cz, y, h, scale);
			for (int x = 0; x < w; x++) {
				out[y * w + x] = 0xFF000000 | pixel(land, xs[x + 1], wz, x, y, row[x + 1], row[x], row[x + 2], up[x + 1], down[x + 1], step, scale);
			}
			int[] free = up;
			up = row;
			row = down;
			down = free;
		}
	}

	private static int z(double cz, int y, int h, double scale) {
		return (int) Math.floor(cz + (y + .5 - h / 2.0) * scale);
	}

	private static void read(Heights land, int[] xs, int z, int[] into) {
		for (int i = 0; i < xs.length; i++) {
			into[i] = land.height(xs[i], z);
		}
	}

	private static int pixel(Heights land, int wx, int wz, int x, int y, int here, int west, int east, int north, int south, int step, double scale) {
		if (here == Heights.UNKNOWN) {
			return (x + y) % 6 == 0 ? 0x151A13 : 0x0D110C;     // косая штриховка: здесь никто не был
		}
		if (land.water(wx, wz)) {
			return y % 4 == 0 && (x + y * 3 / 4) % 8 < 4 ? WATER_LINE : WATER;
		}
		int band = Math.floorDiv(here, step);
		if (lower(east, band, step) || lower(south, band, step) || lower(west, band, step) || lower(north, band, step)) {
			return band % 4 == 0 ? LINE_BOLD : LINE;
		}
		float tone = (here - 50) / 16f;
		// свет с северо-запада
		if (west != Heights.UNKNOWN && east != Heights.UNKNOWN && north != Heights.UNKNOWN && south != Heights.UNKNOWN) {
			tone += Math.clamp((east - west + south - north) * -.28 / scale, -1.6, 1.6);
		}
		return TONES[Math.clamp(Math.round(tone), 0, TONES.length - 1)];
	}

	private static boolean lower(int other, int band, int step) {
		return other != Heights.UNKNOWN && Math.floorDiv(other, step) < band;
	}

	private static final int PAPER = 0x0B100B, UNSEEN = 0x080B08, CONTOUR = 0x1B2519, RIVER = 0x10191B, WALL = 0xA9BE93, FLOOR = 0x2A3526;

	/**
	 * Чертёж участка: постройки контуром, рельеф еле заметен. tier - чей ярус смотрим (CamPlan), камеры остальных ярусов без сектора обзора.
	 * Под землёй дома видны одним слабым контуром: по нему понятно, под чем подвал.
	 */
	public static void plan(int[] out, int w, int h, double cx, double cz, double scale, Heights land, List<GearNet.CamInfo> cams, int tier) {
		int step = scale <= 1 ? 4 : scale <= 3 ? 8 : 16;
		boolean below = tier == CamPlan.DOWN;
		boolean[] walls = new boolean[w * h];
		for (int y = 0; y < h; y++) {
			int wz = z(cz, y, h, scale), south = z(cz, y + 1, h, scale), north = z(cz, y - 1, h, scale);
			for (int x = 0; x < w; x++) {
				int wx = (int) Math.floor(cx + (x + .5 - w / 2.0) * scale), east = (int) Math.floor(cx + (x + 1.5 - w / 2.0) * scale),
						west = (int) Math.floor(cx + (x - .5 - w / 2.0) * scale);
				int here = land.height(wx, wz), rgb;
				if (here == Heights.UNKNOWN) {
					rgb = (x + y) % 8 == 0 ? 0x10150F : UNSEEN;
				} else if (land.built(wx, wz) && house(land, wx, wz)) {
					boolean edge = !land.built(east, wz) || !land.built(west, wz) || !land.built(wx, south) || !land.built(wx, north);
					rgb = edge ? below ? 0x46543E : WALL : below ? 0x10160F : FLOOR;
				} else if (land.water(wx, wz)) {
					rgb = y % 3 == 0 && (x + y) % 6 < 3 ? 0x182427 : RIVER;
				} else {
					int band = Math.floorDiv(here, step);
					rgb = !below && (lower(land.height(east, wz), band, step) || lower(land.height(wx, south), band, step)) ? CONTOUR : PAPER;
				}
				walls[y * w + x] = rgb == WALL;
				out[y * w + x] = 0xFF000000 | rgb;
			}
		}
		for (GearNet.CamInfo cam : cams) {
			if (cam.here() && cam.charge() > 0 && (tier == CamPlan.ALL || CamPlan.tier(cam.spot().height()) == tier)) {
				cone(out, w, h, px(cam.pos().getX() + .5, cx, scale, w), px(cam.pos().getZ() + .5, cz, scale, h), Math.max(9, Alarms.RANGE / scale), cam.yaw());
			}
		}
		for (int i = 0; i < walls.length; i++) {      // стены остаются чёткими и под лучами камер
			if (walls[i]) {
				out[i] = 0xFF000000 | WALL;
			}
		}
	}

	/** Одинокая ступенька, пень или забор - ещё не дом: рядом должно быть построено почти всё */
	private static boolean house(Heights land, int x, int z) {
		int near = 0;
		for (int i = 0; i < 25; i++) {
			near += land.built(x + i % 5 - 2, z + i / 5 - 2) ? 1 : 0;
		}
		return near >= 8;
	}

	/** Всё, что поверх рельефа. yaw - куда смотрит хозяин */
	public static void marks(int[] out, int w, int h, double cx, double cz, double scale, GearNet.TabletState data, double selfX, double selfZ, float yaw) {
		for (GearNet.FriendInfo friend : data.friends()) {
			circle(out, w, h, px(friend.x(), cx, scale, w), px(friend.z(), cz, scale, h), Navigator.RADIUS / scale);
		}
		List<GearNet.CamInfo> cams = data.cams();
		for (GearNet.CamInfo cam : cams) {
			if (cam.here() && cam.charge() > 0) {
				cone(out, w, h, px(cam.pos().getX() + .5, cx, scale, w), px(cam.pos().getZ() + .5, cz, scale, h), Alarms.RANGE / scale, cam.yaw());
			}
		}
		for (GearNet.CamInfo cam : cams) {
			if (cam.here()) {
				int x = (int) px(cam.pos().getX() + .5, cx, scale, w), y = (int) px(cam.pos().getZ() + .5, cz, scale, h);
				sprite(out, w, h, x, y, CAMERA, "#######", "#.....#", "#.###.#", "#.###.#", "#.....#", "#######");
			}
		}
		for (GearNet.MarkInfo mark : data.marks()) {
			int x = (int) px(mark.x() + .5, cx, scale, w), y = (int) px(mark.z() + .5, cz, scale, h);
			sprite(out, w, h, x, y, mark.color(), "..###..", ".#####.", ".##.##.", ".#####.", "..###..", "...#...", "...#...");
		}
		arrow(out, w, h, px(selfX, cx, scale, w), px(selfZ, cz, scale, h), yaw);
	}

	private static double px(double at, double center, double scale, int size) {
		return (at - center) / scale + size / 2.0;
	}

	private static void dot(int[] out, int w, int h, int x, int y, int rgb) {
		if (x >= 0 && y >= 0 && x < w && y < h) {
			out[y * w + x] = 0xFF000000 | rgb;
		}
	}

	private static void circle(int[] out, int w, int h, double x, double y, double r) {
		int x0 = Math.max(0, (int) (x - r - 1)), x1 = Math.min(w - 1, (int) (x + r + 1));
		int y0 = Math.max(0, (int) (y - r - 1)), y1 = Math.min(h - 1, (int) (y + r + 1));
		for (int j = y0; j <= y1; j++) {
			for (int i = x0; i <= x1; i++) {
				double d = Math.hypot(i + .5 - x, j + .5 - y);
				if (Math.abs(d - r) < .6) {
					dot(out, w, h, i, j, FRIEND);
				} else if (d < r) {
					out[j * w + i] = lighten(out[j * w + i]);
				}
			}
		}
	}

	/** Что видит камера: светлый клин в её сторону */
	private static void cone(int[] out, int w, int h, double x, double y, double r, float yaw) {
		double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw)), edge = Math.cos(Math.toRadians(35));
		for (int j = Math.max(0, (int) (y - r)); j <= Math.min(h - 1, (int) (y + r)); j++) {
			for (int i = Math.max(0, (int) (x - r)); i <= Math.min(w - 1, (int) (x + r)); i++) {
				double dx = i + .5 - x, dy = j + .5 - y, d = Math.hypot(dx, dy);
				if (d < r && dx * fx + dy * fz > d * edge) {
					out[j * w + i] = lighten(lighten(out[j * w + i]));
				}
			}
		}
	}

	private static int lighten(int argb) {
		int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
		return 0xFF000000 | r + (0xC2 - r) / 5 << 16 | g + (0xD6 - g) / 5 << 8 | b + (0xB0 - b) / 5;
	}

	/** Значок с тёмным ободком, чтобы читался на любом рельефе */
	private static void sprite(int[] out, int w, int h, int cx, int cy, int rgb, String... rows) {
		int x0 = cx - rows[0].length() / 2, y0 = cy - rows.length / 2;
		for (int pass = 0; pass < 2; pass++) {
			for (int y = 0; y < rows.length; y++) {
				for (int x = 0; x < rows[y].length(); x++) {
					if (rows[y].charAt(x) != '#') {
						continue;
					}
					if (pass == 1) {
						dot(out, w, h, x0 + x, y0 + y, rgb);
					} else {
						for (int k = 0; k < 9; k++) {
							dot(out, w, h, x0 + x + k % 3 - 1, y0 + y + k / 3 - 1, 0x0A0D09);
						}
					}
				}
			}
		}
	}

	private static void arrow(int[] out, int w, int h, double cx, double cy, float yaw) {
		double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw));
		for (int pass = 0; pass < 2; pass++) {
			double grow = pass == 0 ? 1.4 : 0;
			for (int y = -9; y <= 9; y++) {
				for (int x = -9; x <= 9; x++) {
					double along = x * fx + y * fz, side = Math.abs(x * -fz + y * fx);
					// острый клин с вырезом сзади
					if (along < 6 + grow && along > -4 - grow + side * .0 && side < (6 - along) * .42 + grow && along > -4 - grow + Math.max(0, 2.4 - side)) {
						dot(out, w, h, (int) Math.floor(cx) + x, (int) Math.floor(cy) + y, pass == 0 ? 0x0A0D09 : SELF);
					}
				}
			}
		}
	}
}
