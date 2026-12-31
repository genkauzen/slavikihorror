package ru.slaviki.horror.gear.client;

import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.client.Paper.Icon;

import static ru.slaviki.horror.gear.client.Paper.*;

/** Инструкция: по развороту на прибор. Слева рисунок с номерами, справа несколько коротких правил, перед каждым значок. */
public final class ManualArt {
	private static final ResourceLocation BOOK = Paper.id("manual");
	/** Вкладка темы и значки её правил; правил в переводе должно быть столько же */
	private static final Icon[][] TOPICS = {
			{Icon.POWER, Icon.COAL, Icon.POWER, Icon.FUSE, Icon.CLOCK, Icon.WARN},
			{Icon.RADIO, Icon.RADIO, Icon.MIC, Icon.PEOPLE, Icon.CASE, Icon.BATTERY},
			{Icon.STATION, Icon.STATION, Icon.WARN, Icon.PEOPLE, Icon.WORDS, Icon.CLOCK},
			{Icon.BATTERY, Icon.BATTERY, Icon.CAMERA, Icon.CLOCK, Icon.TABLET, Icon.WARN},
			{Icon.CAMERA, Icon.TABLET, Icon.AIM, Icon.MIC, Icon.WARN},
			{Icon.TABLET, Icon.KEYS, Icon.PIN, Icon.WORDS, Icon.KEY, Icon.WARN},
			{Icon.SENSOR, Icon.EYE, Icon.BEEP, Icon.COUNT, Icon.SOUND},
			{Icon.NOISE, Icon.NOISE, Icon.CAMERA, Icon.WARN},
			{Icon.PIN, Icon.PIN, Icon.PEOPLE, Icon.TABLET, Icon.MARK},
			{Icon.TAPE, Icon.KEY, Icon.WARN, Icon.TAPE, Icon.CLOCK},
			{Icon.LAMP, Icon.LAMP, Icon.WORDS, Icon.CRAWL, Icon.AIM, Icon.COUNT},
			{Icon.SNOWSHOE, Icon.SNOWSHOE, Icon.SOUND, Icon.WHISTLE, Icon.ROPE},
			{Icon.RULES, Icon.RULES, Icon.SNOWSHOE, Icon.PEOPLE, Icon.POWER, Icon.COUNT},
	};
	public static final int PAGES = TOPICS.length;
	private static final Icon[] TABS = new Icon[PAGES];
	private static final int[] TINTS = new int[PAGES];

	static {
		for (int i = 0; i < PAGES; i++) {
			TABS[i] = TOPICS[i][0];
			TINTS[i] = i % 2 == 0 ? 0xFFB4B79A : 0xFFC4BC98;
		}
	}

	/** Клавиши - какие стоят у этого игрока; мышь - в единицах книги */
	public record State(int page, String save, String talk, String crawl, int mouseX, int mouseY) {
	}

	private ManualArt() {
	}

	public static Paper draw(Canvas c, State s) {
		Paper p = new Paper(c, s.mouseX, s.mouseY);
		String key = "manual.slaviki_gear." + s.page;
		p.tabs(TABS, null, TINTS, s.page);
		p.picture(BOOK, 0, TOP, W, H - TOP, -1);
		int y = p.head(c.tr(key + ".title"), LEFT, HEAD, WIDE, RED);
		p.picture(ResourceLocation.fromNamespaceAndPath("slaviki_gear", "textures/gui/manual/" + s.page + ".png"), LEFT - 3, y + 1, 132, 106, -1);
		// подписи к номерам на рисунке: каждая со своей строки
		y += 112;
		for (String line : c.tr(key + ".lead").split("  ")) {
			y = p.write(line, LEFT, y, WIDE, FADED) + 1;
		}
		String[] rules = c.tr(key, s.save, s.talk, s.crawl).split("\n");
		int rows = 0;
		for (String rule : rules) {
			rows += p.lines(rule, WIDE - 17);
		}
		int gap = Math.clamp((FOOT - 12 - HEAD - rows * 9) / Math.max(1, rules.length), 2, 9);
		y = HEAD;
		for (int i = 0; i < rules.length; i++) {
			p.icon(TOPICS[s.page][Math.min(i + 1, TOPICS[s.page].length - 1)], RIGHT - 2, y - 2, 14, BLUE);
			y = p.write(rules[i], RIGHT + 16, y, WIDE - 17, INK) + gap;
		}
		p.over = Math.max(p.over, y - gap - (FOOT - 8));
		p.turn(s.page, PAGES);
		return p;
	}

	/** Правил и значков поровну? Проверяет tools/papers */
	public static boolean even(Canvas c, int page) {
		return c.tr("manual.slaviki_gear." + page, "", "", "").split("\n").length == TOPICS[page].length - 1;
	}
}
