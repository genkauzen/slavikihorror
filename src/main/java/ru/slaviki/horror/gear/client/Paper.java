package ru.slaviki.horror.gear.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.resources.ResourceLocation;

/** Общее для папки следователя и инструкции: листы, вкладки, карандашные значки и строки от руки. Картинки рисует tools/papers. */
public final class Paper {
	public static final int W = 316, H = 236, TOP = 14;
	public static final int INK = 0xFF2A1D13, FADED = 0xFF6A5236, RED = 0xFF8A2418, BLUE = 0xFF2F4672, GREEN = 0xFF3C5F2E, PALE = 0xFFA48C64;
	/** Поля обеих страниц: слева, справа, ширина строки, верх и низ */
	public static final int LEFT = 18, RIGHT = 171, WIDE = 128, HEAD = 29, FOOT = 223;
	/** Точек картинки на единицу */
	private static final int SHARP = 4;

	/** Значки по порядку листа icons.png */
	public enum Icon {
		CASE, EYE, PEOPLE, PIN, PAPERS, DOOR, CUP, FACE, COUNT, WORDS, HATCH, BETWEEN, SENSOR, POWER, FIRE, DOG, COAT, WINDOW, CLOSET, IRON, RULES, THINGS, CASTLE, CALL,
		TOWERS, TENT, WELL, HUT, VILLAGE, CRYPT, N, NE, E, SE, S, SW, WEST, NW, BOX, DONE, RADIO, BATTERY, CAMERA, TABLET, TAPE, LAMP, COAL, FUSE,
		CLOCK, WARN, MARK, KEY, MIC, AIM, PREV, NEXT, WHAT, SOUND, NOISE, STATION, BEEP, CRAWL, KEYS, YOU,
		PERCH, GATE, PIER, SNOWSHOE, WHISTLE, ROPE;

		public static Icon way(int way) {
			return values()[N.ordinal() + Math.floorMod(way, 8)];
		}
	}

	/** Место, куда можно щёлкнуть; что это значит, решает экран */
	public record Spot(int x, int y, int w, int h, String act, int arg) {
		boolean on(int mx, int my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	private final Canvas c;
	private final int mx, my;
	private final List<Spot> spots = new ArrayList<>();
	/** На сколько текст вылез за лист: проверяет tools/papers, в игре всегда 0 */
	public int over;

	public Paper(Canvas c, int mx, int my) {
		this.c = c;
		this.mx = mx;
		this.my = my;
	}

	public Canvas canvas() {
		return c;
	}

	public static Spot at(List<Spot> spots, int x, int y) {
		return spots.reversed().stream().filter(spot -> spot.on(x, y)).findFirst().orElse(null);
	}

	public List<Spot> spots() {
		return spots;
	}

	/** true - мышь сейчас над ним */
	public boolean spot(int x, int y, int w, int h, String act, int arg) {
		Spot spot = new Spot(x, y, w, h, act, arg);
		spots.add(spot);
		return spot.on(mx, my);
	}

	public static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath("slaviki_story", "textures/gui/case/" + name + ".png");
	}

	public void picture(ResourceLocation id, int x, int y, int w, int h, int argb) {
		c.picture(id, x, y, w, h, 0, 0, w * SHARP, h * SHARP, w * SHARP, h * SHARP, argb);
	}

	public void picture(String name, int x, int y, int w, int h) {
		picture(id(name), x, y, w, h, -1);
	}

	public void icon(Icon icon, int x, int y, int size, int argb) {
		int n = icon.ordinal();
		c.picture(id("icons"), x, y, size, size, n % 8 * 64, n / 8 * 64, 64, 64, 512, 576, argb);
	}

	/** Вкладки торчат из-под папки, поэтому рисуются раньше неё; открытая - светлее и выше */
	public void tabs(Icon[] icons, String[] names, int[] tints, int open) {
		int wide = (W - 12) / icons.length;
		for (int i = 0; i < icons.length; i++) {
			int x = 6 + i * wide;
			boolean here = i == open, hover = spot(x, 0, wide, TOP, "tab", i);
			int y = here || hover ? 0 : 1;
			picture(id("tab"), x, y, wide - 1, 24, here ? -1 : tints[i]);
			int text = names == null ? 0 : c.textWidth(names[i]) + 2, from = x + (wide - 12 - text) / 2;
			icon(icons[i], from, y + 1, 12, here ? RED : INK);
			if (names != null) {
				c.text(names[i], from + 14, y + 3, here ? RED : INK);
			}
		}
	}

	/** Строки от руки: каждая чуть сдвинута, но всегда одинаково. Возвращает y под последней. */
	public int write(String text, int x, int y, int wide, int step, int color) {
		for (String line : c.wrap(text, wide)) {
			c.text(line, x + (line.hashCode() * 31 >>> 7 & 1), y, color);
			y += step;
		}
		over = Math.max(over, y - 2 - FOOT);
		return y;
	}

	public int write(String text, int x, int y, int wide, int color) {
		return write(text, x, y, wide, 9, color);
	}

	public int lines(String text, int wide) {
		return c.wrap(text, wide).size();
	}

	/** Заголовок, подчёркнутый карандашом */
	public int head(String text, int x, int y, int wide, int color) {
		y = write(text, x, y, wide, 9, color);
		int line = Math.min(wide, c.textWidth(text) + 6);
		c.picture(id("line"), x - 1, y - 1, line, 4, 0, 0, line * SHARP, 20, 512, 20, color);
		return y + 4;
	}

	/** Перелистнуть внутри вкладки: стрелки внизу правой страницы */
	public void turn(int page, int pages) {
		if (pages < 2) {
			return;
		}
		String at = page + 1 + "/" + pages;
		int x = RIGHT + WIDE - 26 - c.textWidth(at), y = FOOT - 7;
		if (page > 0) {
			icon(Icon.PREV, x - 14, y - 2, 12, spot(x - 18, y - 4, 18, 15, "page", page - 1) ? RED : INK);
		}
		c.text(at, x + 4, y, FADED);
		if (page < pages - 1) {
			icon(Icon.NEXT, RIGHT + WIDE - 18, y - 2, 12, spot(RIGHT + WIDE - 21, y - 4, 20, 15, "page", page + 1) ? RED : INK);
		}
	}
}
