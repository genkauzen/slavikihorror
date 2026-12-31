package ru.slaviki.horror.story;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Дела четырёх актов. Отметки ставятся сами, порядок внутри акта любой. */
public enum Task {
	FIND_TOWER(1, 1, true), READ_NOTE(1, 1, true), START_GENERATOR(1, 1, true),
	THREE_TOWERS(2, 3, true), LEAVE_LINE(2, 1, true), SEARCH_CAMP(2, 1, true),
	HEAR_SECTOR(3, 1, true), FIND_CASTLE(3, 1, true), THREE_THINGS(3, 3, true),
	LAY_THINGS(4, 3, true), SEE_DAWN(4, 1, true),
	// дополнительные и эпилоговые дела (1.3.0): не тормозят переход акта
	READ_MAP(1, 1, false),
	ANSWER_SHIFT(2, 1, false), THREE_PLACES(2, 3, false),
	KNOW_RULES(3, 1, false),
	TRUSTED(4, 1, false),
	LAST_LINE(5, 1, false), HEAR_ECHO(5, 1, false), FOREIGN_POST(5, 1, false), OWN_NAMES(5, 1, false);

	public static final int ACTS = 4;
	/** Раньше этого дня акт не начнётся, даже если всё сделано (план, Т81) */
	private static final int[] FIRST_DAY = {1, 7, 15, 23};
	/** Через столько дней акт сменится и сам: жить можно где угодно, вышки - удобство, а не обязанность */
	public static final int PATIENCE = 3;

	public final int act;
	public final int goal;
	public final boolean needed;

	Task(int act, int goal, boolean needed) {
		this.act = act;
		this.goal = goal;
		this.needed = needed;
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static List<Task> of(int act) {
		return Arrays.stream(values()).filter(task -> task.act == act).toList();
	}

	public static List<Task> needed(int act) {
		return Arrays.stream(values()).filter(task -> task.act == act && task.needed).toList();
	}

	public static int firstDay(int act) {
		return FIRST_DAY[Math.clamp(act, 1, ACTS) - 1];
	}
}
