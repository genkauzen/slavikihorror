package ru.slaviki.horror.gear.client;

import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.Clock;
import ru.slaviki.horror.gear.Tape;

/** Старый телевизор и общий рендер VHS-видео с мягким хрома-сдвигом, строкой головок и полосой прогресса */
public final class TvArt {
	/** video - картинка кадра, null - её нет; shown, total - кадры; noise - помехи в этом кадре 0..1; frame - счётчик для снега */
	public record State(Tape.Label label, ResourceLocation video, boolean loading, boolean playing, int shown, int total,
			float noise, int frame, boolean death, boolean hasAudio, boolean muted) {
		public State(Tape.Label label, ResourceLocation video, boolean loading, boolean playing, int shown, int total, float noise, int frame) {
			this(label, video, loading, playing, shown, total, noise, frame, false, false, false);
		}
	}

	public static final ResourceLocation TV = ResourceLocation.fromNamespaceAndPath("slaviki_gear", "textures/gui/tv.png");
	private static final int W = 320, H = 200, SX = 18, SY = 20, SW = 232, SH = 150;
	private static final int WHITE = 0xFFEFE9DC, GLOW = 0xFF9FC4B8, RED = 0xFFE0523A, DIM = 0xFF9EA89A;

	private TvArt() {
	}

	private static int[] screenRect(int w, int h) {
		float k = Math.max(.5f, (float) Math.floor(Math.min((w - 8f) / W, (h - 14f) / H) * 8) / 8);
		int x0 = Math.round((w - W * k) / 2), y0 = Math.round((h - 14 - H * k) / 2);
		int x = x0 + Math.round(SX * k), y = y0 + Math.round(SY * k), sw = Math.round(SW * k), sh = Math.round(SH * k);
		return new int[]{x0, y0, Math.round(W * k), Math.round(H * k), x, y, sw, sh, Math.round(12 * k)};
	}

	/** Если клик попал в полосу прогресса телевизора, возвращает долю 0..1, иначе -1 */
	public static float hitProgress(int w, int h, int mx, int my) {
		int[] r = screenRect(w, h);
		int bx = r[4] + r[8], bw = r[6] - 2 * r[8], by = r[5] + r[7] - Math.max(6, r[8] / 2) - 4;
		if (bw > 20 && mx >= bx && mx <= bx + bw && my >= by - 4 && my <= by + 8) {
			return Math.clamp((mx - bx) / (float) bw, 0f, 1f);
		}
		return -1f;
	}

	public static void draw(Canvas c, State s) {
		int w = c.width(), h = c.height();
		c.rect(0, 0, w, h, 0xD0050406);
		int[] r = screenRect(w, h);
		int x0 = r[0], y0 = r[1], cw = r[2], ch = r[3];
		int x = r[4], y = r[5], sw = r[6], sh = r[7], m = r[8];

		boolean over = s.total > 0 && s.shown >= s.total;
		boolean hasPic = s.video != null && !over && !s.loading;
		drawVideo(c, hasPic ? s.video : null, x, y, sw, sh, s.noise, s.frame);

		if (s.total == 0 && !s.loading) {
			tag(c, c.tr("screen.slaviki_gear.blank"), x + m, y + m, WHITE);
		} else {
			String mode = c.tr("screen.slaviki_gear." + (over ? "stop" : s.playing ? "play" : "pause"));
			tag(c, mode, x + m, y + m, WHITE);
			if (s.death) {
				String badge = c.tr("screen.slaviki_gear.tape_death");
				tag(c, badge, x + m + c.textWidth(mode) + 6, y + m, RED);
			}
			String who = s.label.who();
			int rightX = x + sw - m - c.textWidth(who);
			tag(c, who, rightX, y + m, WHITE);
			if (s.hasAudio) {
				String aud = s.muted ? "×" : "♪";
				tag(c, aud, rightX - c.textWidth(aud) - 6, y + m, s.muted ? RED : GLOW);
			}
			if (!s.loading) {
				int second = Math.min(s.shown, s.total) / Tape.FPS;
				int totalSec = Math.max(1, s.total / Tape.FPS);
				tag(c, "00:%02d / 00:%02d".formatted(second, totalSec), x + m, y + sh - m - 10, WHITE);
			}
			String when = c.tr("screen.slaviki_gear.day", s.label.day()) + "  " + Clock.text(s.label.clock());
			tag(c, when, x + sw - m - c.textWidth(when), y + sh - m - 10, WHITE);
			// полоса прогресса
			if (s.total > 0) {
				int bx = x + m, bw = sw - 2 * m, by = y + sh - Math.max(6, m / 2) - 4;
				c.rect(bx, by, bw, 2, 0x60FFFFFF);
				int fill = Math.round(bw * Math.clamp(s.shown / (float) s.total, 0f, 1f));
				if (fill > 0) {
					c.rect(bx, by, fill, 2, s.death ? RED : 0xFFEFE9DC);
				}
			}
		}
		c.picture(TV, x0, y0, cw, ch, 0, 0, W, H, W, H, 0xFFFFFFFF);
		c.centered(c.tr("screen.slaviki_gear.tape_hint"), w / 2f, h - 11, 0xFF7D7466, 1);
	}

	/** Сбалансированный аналоговый VHS-рендер внутри любого прямоугольника (для телевизора и настенного монитора) */
	public static void drawVideo(Canvas c, ResourceLocation video, int x, int y, int w, int h, float noise, int frame) {
		c.rect(x, y, w, h, 0xFF07090A);
		if (video == null) {
			c.rect(x, y, w, h, 0xFF14181A);
			c.snow(x, y, w, h, .58f, frame);
		} else {
			int tw = Tape.WIDTH, th = Tape.HEIGHT;
			c.picture(video, x, y, w, h, 0, 0, tw, th, tw, th, 0xFFF2ECE4);
			// мягкий аналоговый хрома-призрак вместо резких цветных коробок
			int shiftPx = noise > 0.35f ? 2 : 1;
			if (w > shiftPx + 2) {
				int rAlpha = Math.min(0x38, 0x10 + Math.round(noise * 0x24));
				int bAlpha = Math.min(0x30, 0x0C + Math.round(noise * 0x20));
				c.picture(video, x + shiftPx, y, w - shiftPx, h, 0, 0, tw - shiftPx, th, tw, th, (rAlpha << 24) | 0xFF6A4A);
				c.picture(video, x, y, w - shiftPx, h, shiftPx, 0, tw - shiftPx, th, tw, th, (bAlpha << 24) | 0x48A8FF);
			}
			// деликатное зерно только по шуму
			float snowAmt = 0.025f + noise * 0.22f;
			c.snow(x, y, w, h, snowAmt, frame);

			// нижняя полоса переключения видеоголовок (аутентичная, узкая 3..5 px)
			int headH = Math.min(h / 12, 3 + Math.round(noise * 4));
			if (headH > 0) {
				int jitter = 1 + Math.abs((frame * 37) % (2 + Math.round(noise * 12)));
				int top = y + h - headH;
				int v = Math.max(0, (h - headH) * th / h);
				int vh = Math.max(1, headH * th / h);
				c.picture(video, x + jitter, top, Math.max(1, w - jitter), headH, 0, v, Math.max(1, tw * (w - jitter) / w), vh, tw, th, 0xFFD8D2CA);
				c.snow(x, top, w, headH, 0.14f + noise * 0.42f, frame + 17);
			}

			// срыв строк в середине кадра — только когда реально были помехи
			if (noise > 0.15f) {
				int strips = 1 + Math.round((noise - 0.15f) * 6);
				for (int i = 0; i < strips; i++) {
					int r = (frame / 2 * 7919 + i * 104729) >>> 3;
					int stripH = 2 + r % (2 + Math.round(noise * 6));
					int top = r / 16 % Math.max(1, h - stripH - headH - 2);
					int shift = 2 + r / 512 % (3 + Math.round(noise * 18));
					int v = top * th / h, vh = Math.max(1, stripH * th / h);
					c.picture(video, x + shift, y + top, Math.max(1, w - shift), stripH, 0, v, Math.max(1, tw * (w - shift) / w), vh, tw, th, -1);
					c.snow(x, y + top, w, stripH, 0.16f + noise * 0.35f, frame + i + 3);
				}
			}
		}

		// мягкие строки развёртки и едва заметная ползущая полоса синхронизации
		for (int row = y; row < y + h; row += 2) {
			c.rect(x, row, w, 1, 0x1C000000);
		}
		int roll = y + (frame * 2) % (h + 44) - 44;
		int from = Math.max(y, roll), to = Math.min(y + h, roll + 22);
		if (to > from) {
			c.rect(x, from, w, to - from, 0x0AFFFFFF);
		}
		// лёгкое затемнение по краям (кинескоп)
		c.rect(x, y, w, 1, 0x40000000);
		c.rect(x, y + h - 1, w, 1, 0x40000000);
		c.rect(x, y, 1, h, 0x40000000);
		c.rect(x + w - 1, y, 1, h, 0x40000000);
	}

	/** Яркость камера уже подобрала при съёмке; здесь мягкий плёночный тональный отклик */
	public static void gain(int[] argb) {
		int[] curve = new int[256];
		for (int i = 0; i < 256; i++) {
			float x = i / 255f;
			float lifted = (float) Math.pow(x, 0.90) * 0.98f + 0.02f;
			float rolled = lifted / (1f + Math.max(0f, lifted - 0.72f) * 0.25f);
			curve[i] = Math.clamp(Math.round(rolled * 255f), 0, 255);
		}
		for (int i = 0; i < argb.length; i++) {
			int c = argb[i];
			argb[i] = 0xFF000000 | curve[c >> 16 & 255] << 16 | curve[c >> 8 & 255] << 8 | curve[c & 255];
		}
	}

	private static void tag(Canvas c, String text, int x, int y, int color) {
		c.text(text, x + 1, y + 1, 0xC8000000);
		c.text(text, x, y, text.isEmpty() ? GLOW : color);
	}
}
