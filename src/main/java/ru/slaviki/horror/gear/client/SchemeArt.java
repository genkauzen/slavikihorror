package ru.slaviki.horror.gear.client;

import java.util.ArrayList;
import java.util.List;

import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.CamPlan;
import ru.slaviki.horror.gear.GearNet;

/**
 * Схема участка: слева чертёж с камерами, справа они же списком по местам и ярусам. Пока камера не выбрана, это и есть вкладка «Камеры»;
 * под живой картинкой остаётся полоска с камерами того же места.
 */
public final class SchemeArt {
	/** tier - какой ярус показан (CamPlan); scroll - сколько строк списка прокручено; view - чертёж под список камер, null - карты нет; editing - какой камере сейчас пишут имя, -1 - никакой */
	public record Scheme(int tier, int scroll, TabletArt.View view, int editing) {
		public static final Scheme EMPTY = new Scheme(CamPlan.ALL, 0, null, -1);
	}

	/** Что под курсором, сверх номеров камер */
	static final int TIERS = -60, RENAME = 200, PLACE = 300;
	private static final int[] ORDER = {CamPlan.ALL, CamPlan.UP, CamPlan.GROUND, CamPlan.DOWN};
	private static final String[] TIER_KEYS = {"all", "up", "ground", "down"};
	private static final int TOP = 15, HEAD = 13, ROW = 13, FOOT = 13;

	private static final int BLACK = 0xFF0A0D09, PANEL = 0xF00D120C, LINE = 0xFF3C4A35, DIM = 0xFF75876A, TEXT = 0xFFC2D6B0, BRIGHT = 0xFFEAF5DC;
	private static final int AMBER = 0xFFE2A548, RED = 0xFFE0523A;

	private SchemeArt() {
	}

	/** Ярус, который показывает кнопка с таким кодом */
	static int tier(int hit) {
		return ORDER[hit - TIERS];
	}

	static int listWidth(Canvas c) {
		return listWidth(c.width());
	}

	private static int listWidth(int width) {
		return Math.clamp(Math.round((width - 2 * TabletArt.EDGE) * .40f), 136, 190);
	}

	/** Чертёж: x, y, ширина, высота. Картинку под него готовит экран */
	static int[] plan(int width, int height) {
		int y = TabletArt.EDGE + TabletArt.BAR;
		return new int[]{TabletArt.EDGE, y, width - 2 * TabletArt.EDGE - listWidth(width), height - TabletArt.EDGE - y};
	}

	/** Строка списка: место (place) или камера в нём (cam, -1 - это заголовок места) */
	private record Line(int place, int cam, int y, int h) {
	}

	private static boolean shown(GearNet.CamInfo cam, int tier) {
		return tier == CamPlan.ALL || CamPlan.tier(cam.spot().height()) == tier;
	}

	private static List<Line> lines(TabletArt.State s, List<CamPlan.Place> places) {
		List<Line> lines = new ArrayList<>();
		int y = 0;
		for (int p = 0; p < places.size(); p++) {
			List<Integer> cams = places.get(p).cams().stream().filter(i -> shown(s.data().cams().get(i), s.scheme().tier())).toList();
			if (cams.isEmpty()) {
				continue;
			}
			lines.add(new Line(p, -1, y, HEAD));
			y += HEAD;
			for (int cam : cams) {
				lines.add(new Line(p, cam, y, ROW));
				y += ROW;
			}
			y += 3;
		}
		return lines;
	}

	private static int[] list(Canvas c) {
		int w = listWidth(c), y = TabletArt.EDGE + TabletArt.BAR + TOP + 2;
		return new int[]{c.width() - TabletArt.EDGE - w, y, w, c.height() - TabletArt.EDGE - y - FOOT};
	}

	/** Сколько точек список не помещается */
	static int overflow(Canvas c, TabletArt.State s) {
		List<Line> lines = lines(s, CamPlan.places(s.data().cams()));
		return lines.isEmpty() ? 0 : Math.max(0, lines.getLast().y + lines.getLast().h + 2 - list(c)[3]);
	}

	private static int[] tierBox(Canvas c, int i) {
		int w = listWidth(c) - 1, x = c.width() - TabletArt.EDGE - w, all = c.textWidth(c.tr("screen.slaviki_gear.tier.all")) + 10;
		int each = (w - all) / 3;
		return new int[]{i == 0 ? x : x + all + (i - 1) * each, TabletArt.EDGE + TabletArt.BAR, i == 0 ? all : i == 3 ? w - all - 2 * each : each, TOP};
	}

	static String siteName(Canvas c, CamPlan.Place place) {
		String site = place.site();
		String name = site.isEmpty() ? c.tr("screen.slaviki_gear.site.yard") : site.startsWith("#") ? c.tr("screen.slaviki_gear.site." + site.substring(1)) : site;
		if (place.side() >= 0) {
			name += " · " + c.tr("screen.slaviki_gear.toward." + place.side());
		}
		return place.repeat() > 0 ? name + " " + place.repeat() : name;
	}

	static String camName(Canvas c, GearNet.CamInfo cam) {
		return !cam.name().isEmpty() ? cam.name() : c.tr("screen.slaviki_gear.spot." + (cam.spot().kind().isEmpty() ? "none" : cam.spot().kind()));
	}

	/** «Верх-2», «Низ-1»; на земле пусто */
	static String floorName(Canvas c, int height) {
		int tier = CamPlan.tier(height);
		return tier == CamPlan.GROUND ? "" : c.tr("screen.slaviki_gear.tier." + (tier == CamPlan.UP ? "up" : "down") + "_n", CamPlan.floor(height));
	}

	private static String signed(Canvas c, int height) {
		return c.tr("screen.slaviki_gear.metres", (height > 0 ? "+" : height < 0 ? "−" : "") + Math.abs(height));
	}

	static boolean alarm(GearNet.CamInfo cam) {
		return cam.alarmAgo() >= 0 && cam.alarmAgo() < 60;
	}

	private static String cut(Canvas c, String text, int width) {
		if (c.textWidth(text) <= width) {
			return text;
		}
		while (!text.isEmpty() && c.textWidth(text + "…") > width) {
			text = text.substring(0, text.length() - 1);
		}
		return text.stripTrailing() + "…";
	}

	private static boolean in(int[] b, int x, int y) {
		return x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + b[3];
	}

	private static boolean cross(int[] a, int[] b) {
		return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
	}

	static void draw(Canvas c, TabletArt.State s) {
		List<CamPlan.Place> places = CamPlan.places(s.data().cams());
		int hit = hit(c, s), aimed = hit >= RENAME && hit < PLACE ? hit - RENAME : hit >= 0 && hit < RENAME ? hit : -1;
		int[] plan = plan(c.width(), c.height());
		if (s.scheme().view() != null) {
			c.picture(s.scheme().view().picture(), plan[0], plan[1], plan[2], plan[3], 0, 0, plan[2], plan[3], plan[2], plan[3], -1);
			pins(c, s, places, plan, aimed, hit >= PLACE ? hit - PLACE : -1);
			ruler(c, s, plan);
		} else {
			c.rect(plan[0], plan[1], plan[2], plan[3], BLACK);
			c.snow(plan[0], plan[1], plan[2], plan[3], .2f, s.frame());
			c.centered(c.tr("screen.slaviki_gear.no_map"), plan[0] + plan[2] / 2f, plan[1] + plan[3] / 2f - 4, AMBER, 1);
		}
		side(c, s, places, hit, aimed);
	}

	// ---------- чертёж ----------

	private static int[] at(TabletArt.State s, int[] plan, double x, double z) {
		TabletArt.View view = s.scheme().view();
		return new int[]{plan[0] + (int) Math.round((x - view.x()) / view.scale() + plan[2] / 2f), plan[1] + (int) Math.round((z - view.z()) / view.scale() + plan[3] / 2f)};
	}

	/** Где на чертеже стоят номера. Камеры друг над другом расходятся лесенкой, дальние прижимаются к краю */
	private static int[][] spread(TabletArt.State s, int[] plan) {
		List<GearNet.CamInfo> cams = s.data().cams();
		int[][] out = new int[cams.size()][];
		List<int[]> taken = new ArrayList<>();
		for (int i = 0; i < out.length; i++) {
			GearNet.CamInfo cam = cams.get(i);
			if (!cam.here() || !shown(cam, s.scheme().tier())) {
				continue;
			}
			int[] p = at(s, plan, cam.pos().getX() + .5, cam.pos().getZ() + .5);
			int x = Math.clamp(p[0], plan[0] + 8, plan[0] + plan[2] - 9), y = Math.clamp(p[1], plan[1] + 8, plan[1] + plan[3] - 22);
			int[] best = {x, y};
			for (int ring = 0; ring < 40; ring++) {
				double angle = ring * 2.4, far = 4.2 * Math.sqrt(ring);
				int tx = Math.clamp(x + (int) Math.round(Math.cos(angle) * far), plan[0] + 8, plan[0] + plan[2] - 9);
				int ty = Math.clamp(y + (int) Math.round(Math.sin(angle) * far), plan[1] + 8, plan[1] + plan[3] - 22);
				if (taken.stream().noneMatch(t -> Math.abs(t[0] - tx) < 13 && Math.abs(t[1] - ty) < 12)) {
					best = new int[]{tx, ty};
					break;
				}
			}
			taken.add(best);
			out[i] = new int[]{best[0], best[1], p[0], p[1]};
		}
		return out;
	}

	private static void pins(Canvas c, TabletArt.State s, List<CamPlan.Place> places, int[] plan, int aimed, int place) {
		int[][] pins = spread(s, plan);
		for (int i = 0; i < pins.length; i++) {
			if (pins[i] != null && in(plan, pins[i][2], pins[i][3])) {
				c.rect(pins[i][2] - 1, pins[i][3] - 1, 2, 2, BRIGHT);
			}
		}
		List<int[]> names = new ArrayList<>();
		for (int p = 0; p < places.size(); p++) {
			int top = Integer.MAX_VALUE, bottom = Integer.MIN_VALUE, left = Integer.MAX_VALUE, right = Integer.MIN_VALUE;
			for (int i : places.get(p).cams()) {
				if (pins[i] != null) {
					top = Math.min(top, pins[i][1]);
					bottom = Math.max(bottom, pins[i][1]);
					left = Math.min(left, pins[i][0]);
					right = Math.max(right, pins[i][0]);
				}
			}
			if (right == Integer.MIN_VALUE) {
				continue;
			}
			String name = cut(c, siteName(c, places.get(p)), plan[2] - 12);
			int width = c.textWidth(name), x = Math.clamp((left + right) / 2 - width / 2, plan[0] + 4, plan[0] + plan[2] - width - 4);
			for (int y : new int[]{top - 17, bottom + 9}) {      // над камерами, а если там чужие номера - под ними
				int[] box = {x - 2, y, width + 4, 10};
				if (y < plan[1] + 1 || y + 10 > plan[1] + plan[3] || names.stream().anyMatch(other -> cross(other, box))
						|| java.util.Arrays.stream(pins).anyMatch(pin -> pin != null && cross(new int[]{pin[0] - 7, pin[1] - 6, 14, 13}, box))) {
					continue;
				}
				names.add(box);
				c.rect(box[0], y, box[2], 10, p == place ? 0xE0263320 : 0xA0080B07);
				c.text(name, x, y + 1, p == place ? BRIGHT : TEXT);
				break;
			}
		}
		for (int i = 0; i < pins.length; i++) {
			if (pins[i] != null && i != aimed) {
				pin(c, s, i, pins[i], false);
			}
		}
		if (aimed >= 0 && aimed < pins.length && pins[aimed] != null) {
			pin(c, s, aimed, pins[aimed], true);
		}
	}

	private static void pin(Canvas c, TabletArt.State s, int i, int[] at, boolean aimed) {
		GearNet.CamInfo cam = s.data().cams().get(i);
		boolean alarm = alarm(cam), dead = cam.charge() <= 0;
		int tier = CamPlan.tier(cam.spot().height());
		String number = String.valueOf(i + 1);
		int w = Math.max(11, c.textWidth(number) + 5), x = at[0] - w / 2, y = at[1] - 5;
		int edge = alarm ? AMBER : dead ? RED : aimed ? BRIGHT : TEXT;
		c.rect(x - 1, y - 1, w + 2, 13, 0xC0080B07);
		c.rect(x, y, w, 11, alarm && s.frame() / 8 % 2 == 0 ? 0xFF7A4315 : aimed ? 0xFF3C5032 : 0xFF161D14);
		c.outline(x, y, w, 11, edge);
		c.text(number, x + (w - c.textWidth(number) + 1) / 2f, y + 2, dead ? RED : alarm || aimed ? BRIGHT : TEXT);
		if (tier != CamPlan.GROUND) {      // черта сверху - выше земли, снизу - под землёй
			c.rect(x + 2, tier == CamPlan.UP ? y - 2 : y + 12, w - 4, 1, edge);
		}
	}

	private static void ruler(Canvas c, TabletArt.State s, int[] plan) {
		double scale = s.scheme().view().scale();
		int blocks = scale <= .5 ? 10 : scale <= 1.5 ? 25 : scale <= 4 ? 50 : 100, length = (int) Math.round(blocks / scale);
		int bottom = plan[1] + plan[3] - 4, x = plan[0] + 6;
		c.rect(x, bottom, length, 1, DIM);
		c.rect(x, bottom - 2, 1, 3, DIM);
		c.rect(x + length, bottom - 2, 1, 3, DIM);
		c.text(c.tr("screen.slaviki_gear.scale", blocks), x + 3, bottom - 10, DIM);
		c.text(c.tr("screen.slaviki_gear.side.2"), plan[0] + plan[2] - 11, plan[1] + 5, TEXT);
		c.rect(plan[0] + plan[2] - 9, plan[1] + 14, 1, 7, DIM);
	}

	// ---------- список ----------

	private static void side(Canvas c, TabletArt.State s, List<CamPlan.Place> places, int hit, int aimed) {
		int[] area = list(c);
		int x = area[0], top = TabletArt.EDGE + TabletArt.BAR;
		List<GearNet.CamInfo> cams = s.data().cams();
		int from = -Math.clamp(s.scheme().scroll(), 0, overflow(c, s));
		c.rect(x, top, area[2], c.height() - TabletArt.EDGE - top, PANEL);
		for (Line line : lines(s, places)) {
			int y = area[1] + line.y + from;
			if (y < area[1] || y + line.h > area[1] + area[3]) {
				continue;
			}
			if (line.cam < 0) {
				boolean on = hit == PLACE + line.place;
				String name = cut(c, siteName(c, places.get(line.place)), area[2] - 14);
				c.text(name, x + 6, y + 3, on ? BRIGHT : 0xFFD8E6C4);
				int end = x + 10 + c.textWidth(name);
				c.rect(end, y + 7, Math.max(0, x + area[2] - 6 - end), 1, LINE);
			} else {
				row(c, s, line.cam, x + 3, y, area[2] - 6, line.cam == aimed, hit == RENAME + line.cam);
			}
		}
		for (int i = 0; i < 4; i++) {
			int[] b = tierBox(c, i);
			int tier = ORDER[i];
			boolean on = s.scheme().tier() == tier, hover = hit == TIERS + i;
			long count = cams.stream().filter(cam -> shown(cam, tier)).count();
			boolean alarm = i > 0 && !on && cams.stream().anyMatch(cam -> shown(cam, tier) && alarm(cam));
			c.rect(b[0], b[1], b[2], b[3], alarm && s.frame() / 8 % 2 == 0 ? 0xFF593012 : on ? 0xFF26321F : 0xFF10160F);
			c.rect(b[0] + b[2] - 1, b[1], 1, b[3], LINE);
			c.rect(b[0], b[1] + b[3] - 1, b[2], 1, on ? TEXT : LINE);
			c.centered(c.tr("screen.slaviki_gear.tier." + TIER_KEYS[i]), b[0] + b[2] / 2f, b[1] + 4, alarm ? AMBER : count == 0 ? LINE : on ? BRIGHT : hover ? TEXT : DIM, 1);
		}
		c.rect(x, top, 1, c.height() - TabletArt.EDGE - top, LINE);
		int foot = c.height() - TabletArt.EDGE - FOOT;
		c.rect(x + 1, foot, area[2] - 1, FOOT, PANEL);
		c.rect(x + 1, foot, area[2] - 1, 1, LINE);
		String hint = aimed >= 0 ? about(c, cams.get(aimed)) : c.tr("screen.slaviki_gear.scheme_hint");
		float size = Math.min(1, (area[2] - 10f) / Math.max(1, c.textWidth(hint)));
		c.text(hint, x + 5, foot + 3, aimed >= 0 ? TEXT : DIM, size);
		if (overflow(c, s) > 0) {
			int total = area[3] + overflow(c, s), bar = Math.max(10, area[3] * area[3] / total);
			c.rect(x + area[2] - 2, area[1] + (area[3] - bar) * -from / overflow(c, s), 1, bar, TEXT);
		}
	}

	/** «Низ-2, −14 м, движение 7 с назад» */
	private static String about(Canvas c, GearNet.CamInfo cam) {
		if (!cam.here()) {
			return c.tr("screen.slaviki_gear.site.away");
		}
		String floor = floorName(c, cam.spot().height());
		String text = floor.isEmpty() ? c.tr("screen.slaviki_gear.tier.ground_full") : floor + "  " + signed(c, cam.spot().height());
		return text + " · " + (alarm(cam) ? c.tr("screen.slaviki_gear.alarm", cam.alarmAgo()) : cam.charge() <= 0 ? c.tr("screen.slaviki_gear.dead") : Battery.percent(cam.charge()) + "%");
	}

	private static void row(Canvas c, TabletArt.State s, int i, int x, int y, int w, boolean aimed, boolean pencil) {
		GearNet.CamInfo cam = s.data().cams().get(i);
		boolean alarm = alarm(cam), dead = cam.charge() <= 0 || !cam.here(), on = s.watching() == i;
		boolean blink = alarm && cam.alarmAgo() < 12 && s.frame() / 8 % 2 == 0;
		if (blink || aimed || on) {
			c.rect(x, y, w, ROW - 1, blink ? 0xFF593012 : on ? 0xFF2F4027 : 0xFF202B1B);
		}
		String number = String.valueOf(i + 1);
		c.text(number, x + 14 - c.textWidth(number), y + 2, alarm ? AMBER : BRIGHT);
		tierMark(c, x + 19, y + 3, CamPlan.tier(cam.spot().height()), dead ? RED : alarm ? AMBER : DIM);
		int right = x + w - 3;
		c.outline(right - 14, y + 3, 14, 6, dead ? RED : LINE);
		c.rect(right - 13, y + 4, Math.round(12 * cam.charge()), 4, cam.charge() < .2f ? RED : TEXT);
		right -= 18;
		if (aimed) {
			c.text("✎", right - c.textWidth("✎"), y + 2, pencil ? BRIGHT : DIM);
			right -= 12;
		} else if (alarm) {
			c.text("!", right - 4, y + 2, AMBER);
			right -= 9;
		} else if (cam.here() && CamPlan.tier(cam.spot().height()) != CamPlan.GROUND) {
			String height = (cam.spot().height() > 0 ? "+" : "−") + Math.abs(cam.spot().height());
			c.text(height, right - c.textWidth(height), y + 2, DIM);
			right -= c.textWidth(height) + 4;
		}
		if (s.scheme().editing() != i) {      // поверх этой строки экран ставит поле для имени
			c.text(cut(c, camName(c, cam), right - x - 30), x + 29, y + 2, dead ? RED : alarm ? AMBER : aimed || on ? BRIGHT : TEXT);
		}
	}

	/** Стрелка вверх, вниз или точка на земле */
	private static void tierMark(Canvas c, int x, int y, int tier, int color) {
		if (tier == CamPlan.GROUND) {
			c.rect(x + 2, y + 2, 2, 2, color);
			return;
		}
		for (int i = 0; i < 3; i++) {
			c.rect(x + 2 - i, tier == CamPlan.UP ? y + 1 + i : y + 4 - i, 2 + 2 * i, 1, color);
		}
	}

	/** Где писать имя этой камеры: x, y, ширина. null - строки сейчас не видно */
	static int[] nameBox(Canvas c, TabletArt.State s, int cam) {
		int[] area = list(c);
		int from = -Math.clamp(s.scheme().scroll(), 0, overflow(c, s));
		for (Line line : lines(s, CamPlan.places(s.data().cams()))) {
			int y = area[1] + line.y + from;
			if (line.cam == cam && y >= area[1] && y + line.h <= area[1] + area[3]) {
				return new int[]{area[0] + 3 + 29, y + 2, area[2] - 6 - 29 - 20};
			}
		}
		return null;
	}

	static int hit(Canvas c, TabletArt.State s) {
		int x = s.mouseX(), y = s.mouseY();
		for (int i = 0; i < 4; i++) {
			if (in(tierBox(c, i), x, y)) {
				return TIERS + i;
			}
		}
		int[] area = list(c), plan = plan(c.width(), c.height());
		if (in(area, x, y)) {
			int from = -Math.clamp(s.scheme().scroll(), 0, overflow(c, s));
			for (Line line : lines(s, CamPlan.places(s.data().cams()))) {
				int top = area[1] + line.y + from;
				if (y >= top && y < top + line.h && top >= area[1] && top + line.h <= area[1] + area[3]) {
					int pencil = area[0] + area[2] - 3 - 3 - 18;
					return line.cam < 0 ? PLACE + line.place : x >= pencil - 9 && x < pencil + 2 ? RENAME + line.cam : line.cam;
				}
			}
			return TabletArt.NOTHING;
		}
		if (s.scheme().view() != null && in(plan, x, y)) {
			int[][] pins = spread(s, plan);
			for (int i = pins.length - 1; i >= 0; i--) {
				if (pins[i] != null && Math.abs(pins[i][0] - x) <= 7 && Math.abs(pins[i][1] - y) <= 6) {
					return i;
				}
			}
		}
		return TabletArt.NOTHING;
	}
}
