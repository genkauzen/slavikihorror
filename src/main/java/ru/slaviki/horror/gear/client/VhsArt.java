package ru.slaviki.horror.gear.client;

import java.util.Locale;

import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.Clock;

/** Надписи видоискателя поверх игры: мелко и по углам, чтобы не мешать */
public final class VhsArt {
	/** saved - 0..1, насколько ярко показать «сохранено», anomaly - 0..1, локальные помехи в кадре без направления */
	public record State(float charge, long time, long day, float noise, float saved, int frame, float anomaly) {
		public State(float charge, long time, long day, float noise, float saved, int frame) {
			this(charge, time, day, noise, saved, frame, 0f);
		}
	}

	private static final int WHITE = 0xD8EFE9DC, DIM = 0x98EFE9DC, BRACKET = 0x98EFE9DC;
	private static final int SHADOW = 0x90000000, AMBER = 0xFFE09A34, RED = 0xFFE0402C;

	private VhsArt() {
	}

	public static void draw(Canvas c, State s) {
		int w = c.width(), h = c.height();
		int m = 10;
		// аккуратные угловые рамки видоискателя
		for (int[] corner : new int[][]{{m, m, 1, 1}, {w - m - 1, m, -1, 1}, {m, h - m - 1, 1, -1}, {w - m - 1, h - m - 1, -1, -1}}) {
			int hx = corner[2] > 0 ? corner[0] : corner[0] - 15;
			int vy = corner[3] > 0 ? corner[1] : corner[1] - 11;
			c.rect(hx + 1, corner[1] + 1, 16, 1, SHADOW);
			c.rect(corner[0] + 1, vy + 1, 1, 12, SHADOW);
			c.rect(hx, corner[1], 16, 1, BRACKET);
			c.rect(corner[0], vy, 1, 12, BRACKET);
		}

		// справа сверху: VHS-C SP + мигающая точка и REC, ниже заряд батареи и индикатор сохранения кассеты
		int right = w - m - 8;
		String rec = c.tr("screen.slaviki_gear.rec");
		int recX = right - c.textWidth(rec);
		text(c, rec, recX, m + 7, WHITE);
		int dotX = recX - 10, dotY = m + 8;
		if (s.frame / 12 % 2 == 0) {
			c.rect(dotX + 1, dotY, 4, 6, SHADOW);
			c.rect(dotX, dotY + 1, 6, 4, SHADOW);
			c.rect(dotX, dotY - 1, 4, 6, RED);
			c.rect(dotX - 1, dotY, 6, 4, RED);
		}
		text(c, "VHS-C  SP", dotX - 6 - c.textWidth("VHS-C  SP"), m + 7, DIM);

		int bx = right - 20, by = m + 20;
		int batColor = s.charge < .2f ? RED : s.charge < .35f ? AMBER : WHITE;
		c.rect(bx + 1, by + 1, 18, 7, 0x55000000);
		c.outline(bx, by, 18, 7, batColor);
		c.rect(bx + 18, by + 2, 2, 3, batColor);
		int fill = Math.max(0, Math.min(14, Math.round(14 * s.charge)));
		if (fill > 0) {
			c.rect(bx + 2, by + 2, fill, 3, batColor);
		}
		String percent = Battery.percent(s.charge) + "%";
		text(c, percent, bx - 4 - c.textWidth(percent), by, batColor);
		if (s.saved > 0) {
			int a = (int) (Math.min(1, s.saved) * 255);
			if (a > 8) {
				c.text("> 00:20", right - c.textWidth("> 00:20"), m + 33, a << 24 | 0xEFE9DC);
			}
		}

		// слева снизу: неброская подсказка о записи и микрофоне
		text(c, "MIC ON  •  [J] 20s", m + 8, h - m - 14, DIM);

		// справа снизу: счётчик ленты, день и часы
		int sec = Math.max(0, s.frame / 20);
		String counter = String.format(Locale.ROOT, "%02d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60);
		String clock = Clock.seconds(s.time), day = c.tr("screen.slaviki_gear.day", s.day);
		text(c, clock, right - c.textWidth(clock), h - m - 14, WHITE);
		text(c, day, right - c.textWidth(day), h - m - 24, WHITE);
		text(c, counter, right - c.textWidth(counter), h - m - 34, DIM);
	}

	private static void text(Canvas c, String text, int x, int y, int color) {
		c.text(text, x + 1, y + 1, SHADOW);
		c.text(text, x, y, color);
	}
}
