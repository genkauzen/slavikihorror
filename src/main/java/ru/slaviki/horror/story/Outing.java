package ru.slaviki.horror.story;

import java.util.Locale;

/**
 * Полевые вылазки доски поручений («На сегодня»).
 * Не меняют enum Errand и декабрьский календарь.
 */
public enum Outing {
	// дальние (к постройкам)
	WELL_LIGHT(1, true, 1, 53, Sites.WELL),
	CAMP_PIT(1, true, 1, 54, Sites.CAMP),
	ZIP_RIDE(1, true, 1, 55, Sites.RIDGE),
	SCRATCHED(1, true, 1, 62, null),
	CAMP_FIRE(2, true, 120, 56, Sites.CAMP),
	HUT_NIGHT(2, true, 60, 57, Sites.HUT),
	VILLAGE_PLATES(2, true, 5, 58, Sites.VILLAGE),
	CRYPT_CANDLES(3, true, 2, 63, Sites.CRYPT),
	VILLAGE_LAMP(3, true, 1, 64, Sites.VILLAGE),
	HIS_TOWER(3, true, 1, 43, Sites.HIS),
	CASTLE_LAMPS(4, true, 1, 66, Sites.CASTLE),

	// ближние (сеть, техника, лес)
	ZIP_RIG(1, false, 1, -1, null),
	TWO_HALVES(1, false, 1, 59, null),
	MONITOR(1, false, 90, -1, null),
	DEAD_AIR(2, false, 1, 60, null),
	ECHO_LINE(2, false, 2, 61, null),

	// зимние места, 1.4.0. Только в конец: имена лежат в сохранениях
	RINK_LIGHTS(1, true, 1, -1, Sites.RINK),
	BUS_SHEET(1, true, 1, -1, Sites.BUS),
	RELAY_ON(2, true, 1, -1, Sites.RELAY),
	POST_LETTER(2, true, 1, -1, Sites.POST);

	public final int act;
	public final boolean far;
	public final int goal;
	/** Записка, которая выдаётся за выполнение; -1 - без записки */
	public final int note;
	/** Тип структуры, если нужен; null - выбирается иначе */
	public final String site;

	Outing(int act, boolean far, int goal, int note, String site) {
		this.act = act;
		this.far = far;
		this.goal = goal;
		this.note = note;
		this.site = site;
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static Outing byName(String name) {
		for (Outing o : values()) {
			if (o.name().equals(name)) {
				return o;
			}
		}
		return null;
	}
}
