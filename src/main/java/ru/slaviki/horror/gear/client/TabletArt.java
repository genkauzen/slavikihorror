package ru.slaviki.horror.gear.client;

import java.util.List;

import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.CamPlan;
import ru.slaviki.horror.gear.Clock;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.Navigator;
import ru.slaviki.horror.gear.Tape;

/** Как выглядит планшет и настенный монитор. Только рисование: всё, что нужно, приходит в State. */
public final class TabletArt {
	/**
	 * tab: 0 - камеры, 1 - карта, 2 - записи (только на мониторе);
	 * tapeFilter: 0 - все, 1 - смерть, 2 - сохранённые;
	 * tapeState: активное видео в плеере монитора (null - открыт список архива).
	 */
	public record State(int tab, GearNet.TabletState data, int watching, boolean live, float noise, long time, long stamp, long day, float yaw, boolean night, Wheel wheel,
			View view, int tapeFilter, int tapeScroll, TvArt.State tapeState, int mouseX, int mouseY, int frame,
			SchemeArt.Scheme scheme, float camZoom, boolean camLight) {
		public State(int tab, GearNet.TabletState data, int watching, boolean live, float noise, long time, long stamp, long day, float yaw, boolean night, Wheel wheel,
				View view, int tapeFilter, int tapeScroll, TvArt.State tapeState, int mouseX, int mouseY, int frame) {
			this(tab, data, watching, live, noise, time, stamp, day, yaw, night, wheel, view, tapeFilter, tapeScroll, tapeState, mouseX, mouseY, frame, SchemeArt.Scheme.EMPTY, 1f, false);
		}

		public State(boolean map, GearNet.TabletState data, int watching, boolean live, float noise, long time, long day, float yaw,
				View view, int mouseX, int mouseY, int frame) {
			this(map, data, watching, live, noise, time, time, day, yaw, false, null, view, mouseX, mouseY, frame);
		}

		public State(boolean map, GearNet.TabletState data, int watching, boolean live, float noise, long time, long stamp, long day, float yaw, boolean night, Wheel wheel,
				View view, int mouseX, int mouseY, int frame) {
			this(map ? 1 : 0, data, watching, live, noise, time, stamp, day, yaw, night, wheel, view, 0, 0, null, mouseX, mouseY, frame);
		}
	}

	/** Руль камеры: own - можем крутить мы; fresh - другой её только что отпустил. Вместо него null - сказать нечего */
	public record Wheel(boolean own, String driver, boolean fresh) {
	}

	/** Карта: готовая картинка на весь экран планшета, центр в блоках и сколько блоков в одном её пикселе */
	public record View(ResourceLocation picture, double x, double z, double scale) {
	}

	public static final ResourceLocation FRAME = ResourceLocation.fromNamespaceAndPath("slaviki_gear", "textures/gui/tablet.png");
	/** Толщина корпуса */
	public static final int EDGE = 16;
	public static final int BAR = 14;
	private static final int ROW = 20;
	private static final int PER_PAGE = 5;
	private static final int TAPE_ROW_H = 18;
	private static final int TAPE_TOP_H = 18;
	private static final int TAPE_BAR_H = 20;

	private static final int BLACK = 0xFF0A0D09, PANEL = 0xD00D120C, LINE = 0xFF3C4A35, DIM = 0xFF75876A, TEXT = 0xFFC2D6B0, BRIGHT = 0xFFEAF5DC;
	private static final int AMBER = 0xFFE2A548, RED = 0xFFE0523A, GREEN = 0xFF7FD982;

	/** Что под курсором */
	public static final int NOTHING = -100, TAB_CAMERAS = -10, TAB_MAP = -11, NIGHT = -12, SOUND = -13, POWER = -14, TAB_TAPES = -15;
	public static final int CAM_PREV = -16, CAM_NEXT = -17, SCHEME = -18;
	public static final int CAM_ZOOM = -40, CAM_LIGHT = -41, CAM_PING = -42;
	public static final int PTZ_LEFT = -43, PTZ_RIGHT = -44, PTZ_UP = -45, PTZ_DOWN = -46;
	public static final int FILTER_ALL = -20, FILTER_DEATH = -21, FILTER_SAVED = -22;
	public static final int TAPE_BACK = -30, TAPE_PLAY = -31, TAPE_RESTART = -32, TAPE_MUTE = -33, TAPE_SEEK = -34;
	public static final int PLAY_ROW_BASE = 1000;

	private TabletArt() {
	}

	public static void draw(Canvas c, State s) {
		int w = c.width(), h = c.height();
		int kind = s.data.kind();
		if (kind == GearNet.TabletState.LOCKED) {
			c.rect(EDGE, EDGE, w - 2 * EDGE, h - 2 * EDGE, BLACK);
			locked(c, s);
		} else if (s.tab == 1) {
			map(c, s);
			bar(c, s);
		} else if (s.tab == 2 && s.data.monitor()) {
			tapes(c, s);
			bar(c, s);
		} else {
			cameras(c, s);
			bar(c, s);
		}
		glass(c, s);
		c.frame(FRAME, w, h, 96, EDGE);
	}

	/** Экран видно и в темноте, поэтому по стеклу идёт только лёгкий снег */
	private static void glass(Canvas c, State s) {
		boolean picture = (s.live && s.tab == 0) || (s.tab == 2 && s.tapeState != null);
		if (!picture) {
			c.snow(EDGE, EDGE, c.width() - 2 * EDGE, c.height() - 2 * EDGE, .035f, s.frame);
		}
	}

	private static void bar(Canvas c, State s) {
		int x = EDGE, y = EDGE, w = c.width() - 2 * EDGE;
		c.rect(x, y, w, BAR, PANEL);
		c.rect(x, y + BAR - 1, w, 1, LINE);
		int hit = s.mouseY < EDGE + BAR ? hit(c, s) : NOTHING;
		int split = x + tabWidth(c, "cameras");
		tab(c, c.tr("screen.slaviki_gear.cameras"), x, split - x, s.tab == 0, hit == TAB_CAMERAS);
		int mapW = tabWidth(c, "map");
		tab(c, c.tr("screen.slaviki_gear.map"), split, mapW, s.tab == 1, hit == TAB_MAP);
		int tabsEnd = split + mapW;
		if (s.data.monitor()) {
			int tapeW = tabWidth(c, "tapes");
			tab(c, c.tr("screen.slaviki_gear.tapes"), tabsEnd, tapeW, s.tab == 2, hit == TAB_TAPES);
			tabsEnd += tapeW;
		}
		int right = x + w - 6;
		if (s.data.monitor()) {
			String ac = "AC";
			right -= c.textWidth(ac) + 2;
			c.text(ac, right, y + 3, s.data.monitorOn() ? GREEN : DIM);
			int[] pwr = powerBox(c, s);
			int[] snd = soundBox(c, s);
			barBtn(c, pwr, c.tr(s.data.monitorOn() ? "screen.slaviki_gear.power_on" : "screen.slaviki_gear.power_off"), s.data.monitorOn(), hit == POWER);
			barBtn(c, snd, c.tr(s.data.soundOn() ? "screen.slaviki_gear.sound_on" : "screen.slaviki_gear.sound_off"), s.data.soundOn(), hit == SOUND);
			right = snd[0] - 4;
		} else {
			right -= 18;
			battery(c, right, y + 3, s.data.charge(), s.frame);
			String percent = Battery.percent(s.data.charge()) + "%";
			right -= c.textWidth(percent) + 4;
			c.text(percent, right, y + 3, s.data.charge() < .2f ? RED : TEXT);
		}
		String clock = Clock.text(s.time);
		right -= c.textWidth(clock) + 10;
		if (right > tabsEnd + 4) {
			c.text(clock, right, y + 3, TEXT);
		}
		String day = c.tr("screen.slaviki_gear.day", s.day);
		right -= c.textWidth(day) + 8;
		if (right > tabsEnd + 6) {
			c.text(day, right, y + 3, DIM);
		}
	}

	private static void barBtn(Canvas c, int[] b, String label, boolean on, boolean hover) {
		c.rect(b[0], b[1], b[2], b[3], on ? 0xFF263320 : 0xFF141812);
		c.outline(b[0], b[1], b[2], b[3], hover ? BRIGHT : on ? TEXT : DIM);
		c.text(label, b[0] + 4, b[1] + Math.max(1, (b[3] - 8) / 2), on ? BRIGHT : hover ? TEXT : DIM);
	}

	private static int[] powerBox(Canvas c, State s) {
		String label = c.tr(s.data.monitorOn() ? "screen.slaviki_gear.power_on" : "screen.slaviki_gear.power_off");
		int w = c.textWidth(label) + 8;
		int right = c.width() - EDGE - 6 - c.textWidth("AC") - 6;
		return new int[]{right - w, EDGE + 2, w, BAR - 4};
	}

	private static int[] soundBox(Canvas c, State s) {
		int[] pwr = powerBox(c, s);
		String label = c.tr(s.data.soundOn() ? "screen.slaviki_gear.sound_on" : "screen.slaviki_gear.sound_off");
		int w = c.textWidth(label) + 8;
		return new int[]{pwr[0] - 4 - w, EDGE + 2, w, BAR - 4};
	}

	private static int tabWidth(Canvas c, String tab) {
		return c.textWidth(c.tr("screen.slaviki_gear." + tab)) + 16;
	}

	private static void tab(Canvas c, String name, int x, int w, boolean on, boolean hover) {
		if (on) {
			c.rect(x, EDGE, w, BAR - 1, 0xFF26321F);
			c.rect(x, EDGE + BAR - 2, w, 2, TEXT);
		}
		c.text(name, x + 8, EDGE + 3, on ? BRIGHT : hover ? TEXT : DIM);
		c.rect(x + w - 1, EDGE, 1, BAR - 1, LINE);
	}

	private static void battery(Canvas c, int x, int y, float part, int frame) {
		int color = part < .2f ? RED : TEXT;
		if (part < .1f && frame / 10 % 2 == 0) {
			color = 0xFF5A2A20;
		}
		c.outline(x, y, 16, 8, color);
		c.rect(x + 16, y + 2, 2, 4, color);
		c.rect(x + 2, y + 2, Math.max(part > 0 ? 1 : 0, Math.round(12 * part)), 4, color);
	}

	// ---------- записи (VHS-архив настенного монитора) ----------

	public static List<GearNet.TapeInfo> filteredTapes(GearNet.TabletState data, int filter) {
		List<GearNet.TapeInfo> all = data.tapes();
		if (filter == 1) {
			return all.stream().filter(GearNet.TapeInfo::death).toList();
		}
		if (filter == 2) {
			return all.stream().filter(t -> !t.death()).toList();
		}
		return all;
	}

	private static int[] filterBox(Canvas c, int idx) {
		String[] keys = {"filter_all", "filter_death", "filter_saved"};
		int x = EDGE + 8;
		int y = EDGE + BAR + 6;
		for (int i = 0; i < 3; i++) {
			int w = c.textWidth(c.tr("screen.slaviki_gear." + keys[i])) + 12;
			if (i == idx) {
				return new int[]{x, y, w, 14};
			}
			x += w + 4;
		}
		return new int[]{x, y, 30, 14};
	}

	private static int[] tapeListRect(Canvas c) {
		int x = EDGE + 8;
		int y = EDGE + BAR + 26;
		int w = c.width() - 2 * EDGE - 16;
		int h = c.height() - y - EDGE - 8;
		return new int[]{x, y, w, Math.max(20, h)};
	}

	private static int[] playerVideoRect(Canvas c) {
		int x = EDGE + 8;
		int y = EDGE + BAR + TAPE_TOP_H + 2;
		int maxW = c.width() - 2 * EDGE - 16;
		int maxH = c.height() - y - EDGE - TAPE_BAR_H - 4;
		float aspect = (float) Tape.WIDTH / Tape.HEIGHT;
		int vw = maxW;
		int vh = Math.round(vw / aspect);
		if (vh > maxH) {
			vh = Math.max(40, maxH);
			vw = Math.round(vh * aspect);
		}
		int vx = x + (maxW - vw) / 2;
		int vy = y + (maxH - vh) / 2;
		return new int[]{vx, vy, Math.max(40, vw), Math.max(40, vh)};
	}

	private static int[] tapeBackBox(Canvas c) {
		String label = c.tr("screen.slaviki_gear.tape_back");
		return new int[]{EDGE + 8, EDGE + BAR + 3, c.textWidth(label) + 10, 13};
	}

	private static int[] tapeMuteBox(Canvas c, TvArt.State ts) {
		String label = c.tr(ts.muted() ? "screen.slaviki_gear.tape_muted" : "screen.slaviki_gear.tape_audio");
		int w = c.textWidth(label) + 10;
		return new int[]{c.width() - EDGE - 8 - w, EDGE + BAR + 3, w, 13};
	}

	private static int[] tapePlayBox(Canvas c, TvArt.State ts) {
		int y = c.height() - EDGE - TAPE_BAR_H + 3;
		String label = c.tr(ts.playing() ? "screen.slaviki_gear.pause" : "screen.slaviki_gear.play");
		return new int[]{EDGE + 8, y, c.textWidth(label) + 12, 14};
	}

	private static int[] tapeRestartBox(Canvas c, TvArt.State ts) {
		int[] pb = tapePlayBox(c, ts);
		String label = "« R";
		return new int[]{pb[0] + pb[2] + 4, pb[1], c.textWidth(label) + 10, 14};
	}

	private static int[] tapeSeekBox(Canvas c, TvArt.State ts) {
		int[] rb = tapeRestartBox(c, ts);
		int x = rb[0] + rb[2] + 8;
		int rightReserve = c.textWidth("00:00 / 00:00") + 16;
		int w = Math.max(30, c.width() - EDGE - rightReserve - x);
		return new int[]{x, rb[1] + 5, w, 4};
	}

	public static float hitTapeSeek(Canvas c, State s) {
		if (s.tab != 2 || s.tapeState == null || s.tapeState.total() <= 0) {
			return -1f;
		}
		int[] b = tapeSeekBox(c, s.tapeState);
		if (s.mouseX >= b[0] && s.mouseX <= b[0] + b[2] && s.mouseY >= b[1] - 5 && s.mouseY <= b[1] + b[3] + 5) {
			return Math.clamp((s.mouseX - b[0]) / (float) b[2], 0f, 1f);
		}
		return -1f;
	}

	private static void tapes(Canvas c, State s) {
		int x = EDGE, y = EDGE + BAR, w = c.width() - 2 * EDGE, h = c.height() - 2 * EDGE - BAR;
		c.rect(x, y, w, h, BLACK);
		for (int row = y; row < y + h; row += 4) {
			c.rect(x, row, w, 1, 0x24000000);
		}
		if (s.tapeState != null) {
			drawTapePlayer(c, s);
			return;
		}
		int hit = hit(c, s);
		String[] fKeys = {"filter_all", "filter_death", "filter_saved"};
		int[] fIds = {FILTER_ALL, FILTER_DEATH, FILTER_SAVED};
		for (int i = 0; i < 3; i++) {
			int[] fb = filterBox(c, i);
			boolean active = s.tapeFilter == i;
			boolean hover = hit == fIds[i];
			c.rect(fb[0], fb[1], fb[2], fb[3], active ? (i == 1 ? 0xFF3E1E19 : 0xFF263320) : 0xFF141812);
			c.outline(fb[0], fb[1], fb[2], fb[3], active ? (i == 1 ? RED : BRIGHT) : hover ? TEXT : LINE);
			c.text(c.tr("screen.slaviki_gear." + fKeys[i]), fb[0] + 6, fb[1] + 3, active ? (i == 1 ? 0xFFFF9A88 : BRIGHT) : hover ? TEXT : DIM);
		}

		List<GearNet.TapeInfo> list = filteredTapes(s.data, s.tapeFilter);
		String countStr = String.valueOf(list.size());
		c.text(countStr, x + w - 10 - c.textWidth(countStr), y + 9, DIM);

		int[] area = tapeListRect(c);
		c.outline(area[0] - 1, area[1] - 1, area[2] + 2, area[3] + 2, LINE);
		if (list.isEmpty()) {
			int mid = area[0] + area[2] / 2;
			c.centered(c.tr("screen.slaviki_gear.tapes_empty"), mid, area[1] + area[3] / 2f - 16, TEXT, 1);
			paragraph(c, c.tr("screen.slaviki_gear.tapes_empty_hint"), mid, area[1] + area[3] / 2 + 2, area[2] - 24, DIM);
			return;
		}
		int maxVisible = Math.max(1, area[3] / TAPE_ROW_H);
		int scroll = Math.clamp(s.tapeScroll, 0, Math.max(0, list.size() - maxVisible));
		for (int i = 0; i < maxVisible && scroll + i < list.size(); i++) {
			GearNet.TapeInfo t = list.get(scroll + i);
			int ry = area[1] + i * TAPE_ROW_H;
			boolean hover = hit == PLAY_ROW_BASE + scroll + i;
			c.rect(area[0], ry, area[2], TAPE_ROW_H - 1, hover ? 0xFF23301D : (i % 2 == 0 ? 0xC011160F : 0xC00D110C));
			if (hover) {
				c.outline(area[0], ry, area[2], TAPE_ROW_H - 1, TEXT);
			}
			String badge = c.tr(t.death() ? "screen.slaviki_gear.tape_death" : "screen.slaviki_gear.tape_vhs");
			int bw = c.textWidth(badge) + 8;
			c.rect(area[0] + 4, ry + 3, bw, 11, t.death() ? 0xFF4F1D17 : 0xFF1D3022);
			c.text(badge, area[0] + 8, ry + 5, t.death() ? 0xFFFF9A88 : GREEN);

			int tx = area[0] + bw + 10;
			String who = t.who().isEmpty() ? "?" : t.who();
			c.text(who, tx, ry + 5, hover ? BRIGHT : TEXT);
			String when = c.tr("screen.slaviki_gear.day", t.day()) + " • " + Clock.text(t.clock());
			int wx = tx + c.textWidth(who) + 8;

			String dur = "00:%02d".formatted(Math.clamp(t.seconds(), 1, 99));
			int right = area[0] + area[2] - 8;
			right -= c.textWidth(dur);
			c.text(dur, right, ry + 5, DIM);
			if (t.hasAudio()) {
				String aud = "♪";
				right -= c.textWidth(aud) + 6;
				c.text(aud, right, ry + 5, 0xFF9FC4B8);
			}
			if (wx + c.textWidth(when) < right - 6) {
				c.text(when, wx, ry + 5, DIM);
			}
		}
		if (list.size() > maxVisible) {
			int barH = Math.max(12, area[3] * maxVisible / list.size());
			int barY = area[1] + (area[3] - barH) * scroll / Math.max(1, list.size() - maxVisible);
			c.rect(area[0] + area[2] - 3, area[1], 2, area[3], 0x403C4A35);
			c.rect(area[0] + area[2] - 3, barY, 2, barH, TEXT);
		}
	}

	private static void drawTapePlayer(Canvas c, State s) {
		TvArt.State ts = s.tapeState;
		int hit = hit(c, s);
		int topY = EDGE + BAR;
		int w = c.width() - 2 * EDGE;
		c.rect(EDGE, topY, w, TAPE_TOP_H, PANEL);
		c.rect(EDGE, topY + TAPE_TOP_H - 1, w, 1, LINE);

		int[] back = tapeBackBox(c);
		barBtn(c, back, c.tr("screen.slaviki_gear.tape_back"), false, hit == TAPE_BACK);

		int infoX = back[0] + back[2] + 8;
		String badge = c.tr(ts.death() ? "screen.slaviki_gear.tape_death" : "screen.slaviki_gear.tape_vhs");
		c.text(badge, infoX, topY + 5, ts.death() ? RED : GREEN);
		infoX += c.textWidth(badge) + 6;
		String title = ts.label().who() + "  •  " + c.tr("screen.slaviki_gear.day", ts.label().day()) + " " + Clock.text(ts.label().clock());
		int[] mute = tapeMuteBox(c, ts);
		if (infoX + c.textWidth(title) < mute[0] - 6) {
			c.text(title, infoX, topY + 5, TEXT);
		}
		barBtn(c, mute, c.tr(ts.muted() ? "screen.slaviki_gear.tape_muted" : "screen.slaviki_gear.tape_audio"), !ts.muted(), hit == TAPE_MUTE);

		int[] vr = playerVideoRect(c);
		boolean over = ts.total() > 0 && ts.shown() >= ts.total();
		boolean hasPic = ts.video() != null && !over && !ts.loading();
		TvArt.drawVideo(c, hasPic ? ts.video() : null, vr[0], vr[1], vr[2], vr[3], ts.noise(), ts.frame());
		c.outline(vr[0] - 1, vr[1] - 1, vr[2] + 2, vr[3] + 2, LINE);
		if (ts.total() == 0 && !ts.loading()) {
			c.centered(c.tr("screen.slaviki_gear.blank"), vr[0] + vr[2] / 2f, vr[1] + vr[3] / 2f - 4, AMBER, 1);
		} else if (ts.loading()) {
			c.centered(c.tr("screen.slaviki_gear.connecting"), vr[0] + vr[2] / 2f, vr[1] + vr[3] / 2f - 4, TEXT, 1);
		}

		int barY = c.height() - EDGE - TAPE_BAR_H;
		c.rect(EDGE, barY, w, TAPE_BAR_H, PANEL);
		c.rect(EDGE, barY, w, 1, LINE);
		int[] pb = tapePlayBox(c, ts);
		barBtn(c, pb, c.tr(ts.playing() ? "screen.slaviki_gear.pause" : "screen.slaviki_gear.play"), ts.playing(), hit == TAPE_PLAY);
		int[] rb = tapeRestartBox(c, ts);
		barBtn(c, rb, "« R", false, hit == TAPE_RESTART);
		int[] sb = tapeSeekBox(c, ts);
		c.rect(sb[0], sb[1], sb[2], sb[3], 0xFF222B1D);
		if (ts.total() > 0) {
			float frac = Math.clamp(ts.shown() / (float) ts.total(), 0f, 1f);
			int fill = Math.round(sb[2] * frac);
			if (fill > 0) {
				c.rect(sb[0], sb[1], fill, sb[3], ts.death() ? RED : GREEN);
			}
			c.rect(sb[0] + Math.max(0, fill - 1), sb[1] - 2, 3, sb[3] + 4, BRIGHT);
		}
		int curSec = Math.min(ts.shown(), ts.total()) / Tape.FPS;
		int totSec = Math.max(1, ts.total() / Tape.FPS);
		String timeStr = "00:%02d / 00:%02d".formatted(curSec, totSec);
		c.text(timeStr, c.width() - EDGE - 8 - c.textWidth(timeStr), barY + 6, TEXT);
	}

	// ---------- камеры ----------

	private static void cameras(Canvas c, State s) {
		int x = EDGE, y = EDGE + BAR, w = c.width() - 2 * EDGE, h = c.height() - 2 * EDGE - BAR;
		List<GearNet.CamInfo> cams = s.data.cams();
		boolean chosen = s.watching >= 0 && s.watching < cams.size();
		if (!chosen || !s.live) {
			c.rect(x, y, w, h, BLACK);
			for (int row = y; row < y + h; row += 4) {
				c.rect(x, row, w, 1, 0x30000000);
			}
		}
		int middle = x + w / 2;
		if (cams.isEmpty()) {
			c.centered(c.tr("screen.slaviki_gear.no_cameras"), middle, y + h / 2f - 20, TEXT, 2);
			paragraph(c, c.tr("screen.slaviki_gear.no_cameras_hint"), middle, y + h / 2 + 4, w - 40, DIM);
			return;
		}
		if (!chosen) {
			SchemeArt.draw(c, s);
			return;
		}
		if (!s.live) {
			GearNet.CamInfo cam = cams.get(s.watching);
			boolean waiting = cam.here() && cam.charge() > 0;
			c.snow(x, y, w, h, waiting ? .10f : .32f, s.frame);
			String text = c.tr("screen.slaviki_gear." + (waiting ? "connecting" : cam.here() ? "dead" : "no_signal"));
			int half = c.textWidth(text) + 8;
			c.rect(middle - half, y + h / 2 - 22, half * 2, 24, 0xE0080B07);
			c.centered(text, middle, y + h / 2f - 17, waiting ? TEXT : AMBER, 2);
		} else {
			osd(c, s, x, y, w, h);
		}
		List<CamPlan.Place> places = CamPlan.places(cams);
		if (places.size() > 1) {
			placeArrow(c, s, CAM_PREV, places);
			placeArrow(c, s, CAM_NEXT, places);
		}
		int[] scheme = schemeBox(c);
		boolean hover = in(scheme, s.mouseX, s.mouseY);
		boolean elsewhere = places.stream().filter(place -> !place.cams().contains(s.watching)).flatMap(place -> place.cams().stream()).anyMatch(i -> SchemeArt.alarm(cams.get(i)));
		c.rect(scheme[0], scheme[1], scheme[2], scheme[3], elsewhere && s.frame / 8 % 2 == 0 ? 0xF0593012 : PANEL);
		c.outline(scheme[0], scheme[1], scheme[2], scheme[3], elsewhere ? AMBER : hover ? BRIGHT : DIM);
		c.text(c.tr("screen.slaviki_gear.scheme"), scheme[0] + 5, scheme[1] + 6, elsewhere ? AMBER : hover ? BRIGHT : TEXT);
		List<Integer> strip = strip(s);
		for (int slot = 0; slot < strip.size(); slot++) {
			row(c, s, strip.get(slot), rowBox(c, strip.size(), slot));
		}
	}

	/** Камеры того же места, что и выбранная: не больше PER_PAGE, выбранная всегда среди них */
	private static List<Integer> strip(State s) {
		List<CamPlan.Place> places = CamPlan.places(s.data.cams());
		int place = CamPlan.of(places, s.watching);
		if (place < 0) {
			return List.of();
		}
		List<Integer> cams = places.get(place).cams();
		int start = Math.clamp(cams.indexOf(s.watching) - PER_PAGE / 2, 0, Math.max(0, cams.size() - PER_PAGE));
		return cams.subList(start, Math.min(cams.size(), start + PER_PAGE));
	}

	private static void paragraph(Canvas c, String text, int middle, int y, int width, int color) {
		for (String line : c.wrap(text, width)) {
			c.centered(line, middle, y, color, 1);
			y += 11;
		}
	}

	/** Надписи поверх живой картинки */
	private static void osd(Canvas c, State s, int x, int y, int w, int h) {
		for (int[] corner : new int[][]{{x + 8, y + 8, 1, 1}, {x + w - 9, y + 8, -1, 1}, {x + 8, y + h - ROW - 17, 1, -1}, {x + w - 9, y + h - ROW - 17, -1, -1}}) {
			c.rect(corner[2] > 0 ? corner[0] : corner[0] - 13, corner[1], 14, 1, 0xB0EAF5DC);
			c.rect(corner[0], corner[3] > 0 ? corner[1] : corner[1] - 9, 1, 10, 0xB0EAF5DC);
		}
		GearNet.CamInfo cam = s.data.cams().get(s.watching);
		List<CamPlan.Place> places = CamPlan.places(s.data.cams());
		int place = CamPlan.of(places, s.watching);
		String floor = SchemeArt.floorName(c, cam.spot().height());
		shadowed(c, (s.watching + 1) + "  " + SchemeArt.camName(c, cam), x + 14, y + 13, BRIGHT);
		shadowed(c, (place < 0 ? "" : SchemeArt.siteName(c, places.get(place))) + (floor.isEmpty() ? "" : "  " + floor), x + 14, y + 24, TEXT);
		shadowed(c, Clock.seconds(s.stamp), x + 14, y + 35, TEXT);
		String charge = Battery.percent(cam.charge()) + "%";
		shadowed(c, charge, x + w - 34 - c.textWidth(charge), y + 13, cam.charge() < .2f ? RED : TEXT);
		battery(c, x + w - 30, y + 13, cam.charge(), s.frame);
		if (s.frame / 12 % 2 == 0) {
			c.rect(x + 14, y + 48, 5, 5, RED);
		}
		compass(c, s, x + w / 2, y + 12);
		int[] b = nightBox(c);
		boolean hover = in(b, s.mouseX, s.mouseY);
		c.rect(b[0], b[1], b[2], b[3], s.night ? 0xC0263320 : 0x90080B07);
		c.outline(b[0], b[1], b[2], b[3], hover ? BRIGHT : s.night ? TEXT : DIM);
		c.text(c.tr("screen.slaviki_gear.night"), b[0] + 5, b[1] + 3, s.night ? BRIGHT : hover ? TEXT : DIM);
		controls(c, s, true);
		if (s.camZoom > 1.05f) {
			int cx = c.width() / 2, cy = c.height() / 2;
			for (int offset : new int[]{-10, 5}) {
				c.rect(cx + offset, cy, 6, 1, 0x90EAF5DC);
				c.rect(cx, cy + offset, 1, 6, 0x90EAF5DC);
			}
		}
		if (s.wheel == null) {
			return;
		}
		boolean own = s.wheel.own;
		String hint = !own ? c.tr("screen.slaviki_gear.driver", s.wheel.driver)
				: c.tr("screen.slaviki_gear." + (s.wheel.fresh ? "wheel_yours" : "turn_hint"));
		if (c.textWidth(hint) < w - 160) {
			boolean calm = own && !s.wheel.fresh;
			int half = c.textWidth(hint) / 2 + 5, row = calm ? y + h - ROW - 21 : y + 32;
			c.rect(x + w / 2 - half, row, half * 2, 12, 0x90080B07);
			c.text(hint, x + w / 2 - half + 5, row + 2, calm ? TEXT : AMBER);
		}
	}

	private static int controls(Canvas c, State s, boolean draw) {
		int right = c.width() - EDGE - 12;
		int bottom = c.height() - EDGE - ROW - 20;
		int hit = NOTHING;
		for (int id = CAM_ZOOM; id >= PTZ_DOWN; id--) {
			if (id <= PTZ_LEFT && s.wheel != null && !s.wheel.own) {
				break;
			}
			String label = switch (id) {
				case CAM_ZOOM -> c.tr("screen.slaviki_gear.cam_zoom", String.format(java.util.Locale.ROOT, "%.1fx", s.camZoom));
				case CAM_LIGHT -> c.tr("screen.slaviki_gear.cam_light");
				case CAM_PING -> c.tr("screen.slaviki_gear.cam_ping");
				case PTZ_LEFT -> "◀";
				case PTZ_RIGHT -> "▶";
				case PTZ_UP -> "▲";
				default -> "▼";
			};
			int width = id <= PTZ_LEFT ? 16 : c.textWidth(label) + 10;
			int x = right - width, y = EDGE + BAR + 40 + (CAM_ZOOM - id) * 15;
			if (id <= PTZ_LEFT) {
				x -= id == PTZ_LEFT ? 36 : id == PTZ_RIGHT ? 0 : 18;
				y = bottom - (id == PTZ_UP ? 30 : id == PTZ_DOWN ? 0 : 15);
			}
			boolean hover = in(new int[]{x, y, width, 13}, s.mouseX, s.mouseY);
			if (hover) {
				hit = id;
			}
			if (draw) {
				boolean lit = id == CAM_LIGHT && s.camLight;
				boolean zoom = id == CAM_ZOOM && s.camZoom > 1.05f;
				int color = lit ? 0xFFFFE4A3 : zoom || hover ? BRIGHT : TEXT;
				c.rect(x, y, width, 13, lit ? 0xD04F3614 : zoom || hover ? 0xD0263320 : PANEL);
				c.outline(x, y, width, 13, hover ? BRIGHT : lit || zoom ? color : DIM);
				c.centered(label, x + width / 2f, y + 3, color, 1);
			}
		}
		return hit;
	}

	private static int[] nightBox(Canvas c) {
		int w = c.textWidth(c.tr("screen.slaviki_gear.night")) + 10;
		return new int[]{c.width() - EDGE - 12 - w, EDGE + BAR + 25, w, 13};
	}

	private static void compass(Canvas c, State s, int middle, int y) {
		int half = 62;
		c.rect(middle - half, y, half * 2, 15, 0x90080B07);
		for (int degree = 0; degree < 360; degree += 15) {
			float off = ((degree - s.yaw) % 360 + 540) % 360 - 180;
			int at = middle + Math.round(off);
			if (Math.abs(at - middle) > half - 5) {
				continue;
			}
			if (degree % 90 == 0) {
				String side = c.tr("screen.slaviki_gear.side." + degree / 90);
				c.text(side, at - c.textWidth(side) / 2f, y + 2, BRIGHT);
			} else {
				c.rect(at, y + (degree % 45 == 0 ? 4 : 6), 1, degree % 45 == 0 ? 6 : 3, DIM);
			}
		}
		c.rect(middle, y + 12, 1, 4, AMBER);
		c.rect(middle - 1, y + 14, 3, 2, AMBER);
	}

	private static void shadowed(Canvas c, String text, int x, int y, int color) {
		c.text(text, x + 1, y + 1, 0xC0000000);
		c.text(text, x, y, color);
	}

	private static int[] schemeBox(Canvas c) {
		return new int[]{EDGE + 6, c.height() - EDGE - ROW - 5, c.textWidth(c.tr("screen.slaviki_gear.scheme")) + 10, ROW};
	}

	private static int[] placeBox(Canvas c, int id) {
		int[] scheme = schemeBox(c);
		return new int[]{id == CAM_PREV ? scheme[0] + scheme[2] + 4 : c.width() - EDGE - 6 - 14, scheme[1], 14, ROW};
	}

	/** Первая камера соседнего места: к ней ведут стрелки по краям полоски */
	static int neighbor(State s, int id) {
		List<CamPlan.Place> places = CamPlan.places(s.data.cams());
		int place = CamPlan.of(places, s.watching);
		return place < 0 ? -1 : places.get(Math.floorMod(place + (id == CAM_PREV ? -1 : 1), places.size())).cams().getFirst();
	}

	private static void placeArrow(Canvas c, State s, int id, List<CamPlan.Place> places) {
		int[] b = placeBox(c, id);
		int next = Math.floorMod(CamPlan.of(places, s.watching) + (id == CAM_PREV ? -1 : 1), places.size());
		boolean alarm = places.get(next).cams().stream().anyMatch(i -> SchemeArt.alarm(s.data.cams().get(i))), hover = in(b, s.mouseX, s.mouseY);
		int color = alarm ? AMBER : hover ? BRIGHT : TEXT;
		c.rect(b[0], b[1], b[2], b[3], PANEL);
		c.outline(b[0], b[1], b[2], b[3], hover ? BRIGHT : alarm ? AMBER : DIM);
		c.centered(id == CAM_PREV ? "◀" : "▶", b[0] + 7.5f, b[1] + 6, color, 1);
		if (hover) {
			String name = SchemeArt.siteName(c, places.get(next));
			int w = c.textWidth(name) + 8, x = Math.clamp(b[0] + 7 - w / 2, EDGE + 4, c.width() - EDGE - w - 4);
			c.rect(x, b[1] - 15, w, 12, 0xE0080B07);
			c.text(name, x + 4, b[1] - 13, BRIGHT);
		}
	}

	private static int[] rowBox(Canvas c, int count, int slot) {
		int left = placeBox(c, CAM_PREV)[0] + 18, right = placeBox(c, CAM_NEXT)[0] - 4;
		int gaps = (count - 1) * 4, each = Math.min(120, (right - left - gaps) / count);
		int start = left + (right - left - each * count - gaps) / 2;
		return new int[]{start + slot * (each + 4), c.height() - EDGE - ROW - 5, each, ROW};
	}

	private static void row(Canvas c, State s, int i, int[] b) {
		GearNet.CamInfo cam = s.data.cams().get(i);
		boolean on = s.watching == i, alarm = SchemeArt.alarm(cam);
		boolean blink = alarm && cam.alarmAgo() < 12 && s.frame / 8 % 2 == 0;
		c.rect(b[0], b[1], b[2], b[3], blink ? 0xF0593012 : on ? 0xF0263320 : PANEL);
		c.outline(b[0], b[1], b[2], b[3], alarm ? AMBER : on ? TEXT : in(b, s.mouseX, s.mouseY) ? DIM : LINE);
		String number = String.valueOf(i + 1);
		c.text(number, b[0] + 5, b[1] + 6, on ? BRIGHT : TEXT, 1);
		boolean dead = cam.charge() <= 0;
		int from = 9 + c.textWidth(number), room = b[2] - from - 4;
		if (room < 8) {
			return;
		}
		String state = alarm ? c.tr("screen.slaviki_gear.alarm" + (room < 90 ? "_short" : ""), cam.alarmAgo())
				: dead ? c.tr("screen.slaviki_gear.dead") : SchemeArt.camName(c, cam);
		float size = Math.clamp((float) room / c.textWidth(state), .5f, 1);
		c.text(size > .5f ? state : c.wrap(state, room * 2).getFirst(), b[0] + from, b[1] + 3 + (1 - size) * 4, alarm ? AMBER : dead ? RED : on ? BRIGHT : DIM, size);
		c.rect(b[0] + from, b[1] + 14, room, 2, 0xFF222B1D);
		c.rect(b[0] + from, b[1] + 14, Math.round(room * cam.charge()), 2, cam.charge() < .2f ? RED : TEXT);
	}

	// ---------- карта ----------

	private static void map(Canvas c, State s) {
		int x = EDGE, y = EDGE + BAR, w = c.width() - 2 * EDGE, h = c.height() - 2 * EDGE - BAR;
		if (s.view == null) {
			c.rect(x, y, w, h, BLACK);
			c.snow(x, y, w, h, .2f, s.frame);
			c.centered(c.tr("screen.slaviki_gear.no_map"), x + w / 2f, y + h / 2f - 4, AMBER, 1);
			return;
		}
		c.picture(s.view.picture, x, y, w, h, 0, 0, w, h, w, h, -1);
		for (GearNet.FriendInfo friend : s.data.friends()) {
			label(c, s, friend.name(), friend.x(), friend.z(), (int) (Navigator.RADIUS / s.view.scale) + 3, TEXT);
		}
		for (GearNet.MarkInfo mark : s.data.marks()) {
			label(c, s, mark.name().isEmpty() ? c.tr("screen.slaviki_gear.marker") : mark.name(), mark.x() + .5, mark.z() + .5, 6, 0xFF000000 | mark.color());
		}
		for (int i = 0; i < s.data.cams().size(); i++) {
			GearNet.CamInfo cam = s.data.cams().get(i);
			if (cam.here()) {
				label(c, s, String.valueOf(i + 1), cam.pos().getX() + .5, cam.pos().getZ() + .5, 5, cam.alarmAgo() >= 0 && cam.alarmAgo() < 60 ? AMBER : BRIGHT);
			}
		}
		int blocks = (int) (50 * s.view.scale);
		int length = (int) (blocks / s.view.scale);
		int bottom = y + h - 6;
		c.rect(x, bottom - 12, w, 18, PANEL);
		c.rect(x, bottom - 13, w, 1, LINE);
		c.text(c.tr("screen.slaviki_gear.scale", blocks), x + 11, bottom - 9, TEXT);
		c.rect(x + 11, bottom + 2, length, 1, TEXT);
		c.rect(x + 11, bottom, 1, 3, TEXT);
		c.rect(x + 10 + length, bottom, 1, 3, TEXT);
		String place = (int) Math.floor(s.view.x) + ", " + (int) Math.floor(s.view.z);
		c.text(place, x + w - c.textWidth(place) - 11, bottom - 7, DIM);
		c.text("N", x + w / 2f - 3, y + 4, TEXT);
		String hint = c.tr("screen.slaviki_gear.map_hint");
		int free = w - length - c.textWidth(place) - 60;
		if (c.textWidth(hint) < free) {
			c.centered(hint, x + 17 + length + 5 + free / 2f + 8, bottom - 7, DIM, 1);
		}
	}

	private static void label(Canvas c, State s, String text, double x, double z, int below, int color) {
		int w = c.width() - 2 * EDGE, h = c.height() - 2 * EDGE - BAR;
		int px = EDGE + (int) Math.round((x - s.view.x) / s.view.scale + w / 2f);
		int py = EDGE + BAR + (int) Math.round((z - s.view.z) / s.view.scale + h / 2f) + below;
		int half = c.textWidth(text) / 2 + 2;
		if (px - half < EDGE || px + half > EDGE + w || py < EDGE + BAR || py + 10 > EDGE + BAR + h - 19) {
			return;
		}
		c.rect(px - half, py - 1, half * 2, 10, 0xA0080B07);
		c.text(text, px - half + 2, py, color);
	}

	// ---------- замок ----------

	private static void locked(Canvas c, State s) {
		int mx = c.width() / 2, my = c.height() / 2 - 24;
		c.outline(mx - 9, my - 22, 18, 20, AMBER);
		c.outline(mx - 8, my - 21, 16, 20, AMBER);
		c.rect(mx - 14, my - 6, 28, 22, AMBER);
		c.rect(mx - 2, my + 1, 4, 5, BLACK);
		c.rect(mx - 1, my + 6, 2, 5, BLACK);
		c.centered(c.tr("screen.slaviki_gear.locked"), mx, my + 26, TEXT, 2);
		c.centered(c.tr("screen.slaviki_gear.owner", s.data.owner()), mx, my + 48, DIM, 1);
	}

	private static boolean in(int[] b, int x, int y) {
		return x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + b[3];
	}

	/** Номер камеры, вкладка, действие с записью или NOTHING */
	public static int hit(Canvas c, State s) {
		int x = s.mouseX, y = s.mouseY;
		if (y >= EDGE && y < EDGE + BAR && x >= EDGE) {
			if (s.data.monitor()) {
				if (in(powerBox(c, s), x, y)) {
					return POWER;
				}
				if (in(soundBox(c, s), x, y)) {
					return SOUND;
				}
			}
			int split = EDGE + tabWidth(c, "cameras");
			int mapEnd = split + tabWidth(c, "map");
			if (x < split) {
				return TAB_CAMERAS;
			}
			if (x < mapEnd) {
				return TAB_MAP;
			}
			if (s.data.monitor() && x < mapEnd + tabWidth(c, "tapes")) {
				return TAB_TAPES;
			}
			return NOTHING;
		}
		if (s.tab == 2 && s.data.monitor()) {
			if (s.tapeState != null) {
				if (in(tapeBackBox(c), x, y)) {
					return TAPE_BACK;
				}
				if (in(tapeMuteBox(c, s.tapeState), x, y)) {
					return TAPE_MUTE;
				}
				if (in(tapePlayBox(c, s.tapeState), x, y)) {
					return TAPE_PLAY;
				}
				if (in(tapeRestartBox(c, s.tapeState), x, y)) {
					return TAPE_RESTART;
				}
				int[] sb = tapeSeekBox(c, s.tapeState);
				if (x >= sb[0] && x <= sb[0] + sb[2] && y >= sb[1] - 5 && y <= sb[1] + sb[3] + 5) {
					return TAPE_SEEK;
				}
				return NOTHING;
			}
			int[] fIds = {FILTER_ALL, FILTER_DEATH, FILTER_SAVED};
			for (int i = 0; i < 3; i++) {
				if (in(filterBox(c, i), x, y)) {
					return fIds[i];
				}
			}
			List<GearNet.TapeInfo> list = filteredTapes(s.data, s.tapeFilter);
			int[] area = tapeListRect(c);
			if (x >= area[0] && x < area[0] + area[2] && y >= area[1] && y < area[1] + area[3]) {
				int maxVisible = Math.max(1, area[3] / TAPE_ROW_H);
				int scroll = Math.clamp(s.tapeScroll, 0, Math.max(0, list.size() - maxVisible));
				int idx = scroll + (y - area[1]) / TAPE_ROW_H;
				if (idx >= 0 && idx < list.size()) {
					return PLAY_ROW_BASE + idx;
				}
			}
			return NOTHING;
		}
		if (s.tab != 0) {
			return NOTHING;
		}
		if (s.data.cams().isEmpty()) {
			return NOTHING;
		}
		if (s.watching < 0 || s.watching >= s.data.cams().size()) {
			return SchemeArt.hit(c, s);
		}
		if (s.live) {
			if (in(nightBox(c), x, y)) {
				return NIGHT;
			}
			int control = controls(c, s, false);
			if (control != NOTHING) {
				return control;
			}
		}
		if (in(schemeBox(c), x, y)) {
			return SCHEME;
		}
		if (CamPlan.places(s.data.cams()).size() > 1) {
			for (int id : new int[]{CAM_PREV, CAM_NEXT}) {
				if (in(placeBox(c, id), x, y)) {
					return id;
				}
			}
		}
		List<Integer> strip = strip(s);
		for (int slot = 0; slot < strip.size(); slot++) {
			if (in(rowBox(c, strip.size(), slot), x, y)) {
				return strip.get(slot);
			}
		}
		return NOTHING;
	}
}
