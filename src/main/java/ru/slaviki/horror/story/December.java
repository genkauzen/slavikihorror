package ru.slaviki.horror.story;

import java.util.Map;

/** Декабрь по дням: какое дело когда приходит, чтобы два дня подряд не было без нового. Второй раз то же дело приходит с подвохом. Весь месяц словами - в tz/декабрь.md */
final class December {
	private static final Map<Integer, Errand> PLAN = Map.ofEntries(
			Map.entry(1, Errand.LIGHT_LAMPS), Map.entry(2, Errand.FIRES), Map.entry(3, Errand.SKIER), Map.entry(4, Errand.CHECK_TOWER), Map.entry(5, Errand.ROLL_CALL), Map.entry(6, Errand.PHOTO),
			Map.entry(7, Errand.LINE), Map.entry(8, Errand.SNOWMEN), Map.entry(9, Errand.HOT_MEAL), Map.entry(10, Errand.SUPPER), Map.entry(11, Errand.FIREWOOD), Map.entry(12, Errand.MUSIC),
			Map.entry(13, Errand.TWO_TOWERS), Map.entry(14, Errand.GRAVE), Map.entry(15, Errand.WRITE_LINE), Map.entry(16, Errand.BOOK), Map.entry(17, Errand.CLOSE_SHUTTERS), Map.entry(18, Errand.FIRES),
			Map.entry(19, Errand.ROLL_CALL), Map.entry(20, Errand.SKIER), Map.entry(21, Errand.PHOTO), Map.entry(22, Errand.SUPPER), Map.entry(23, Errand.FIREWOOD), Map.entry(24, Errand.HOT_MEAL),
			Map.entry(25, Errand.SNOWMEN), Map.entry(26, Errand.LINE), Map.entry(27, Errand.MUSIC), Map.entry(28, Errand.GRAVE), Map.entry(29, Errand.BOOK), Map.entry(30, Errand.CLOSE_SHUTTERS), Map.entry(31, Errand.LIGHT_LAMPS));

	private December() {
	}

	/** null - день без назначенного дела */
	static Errand plan(long day) {
		return PLAN.get((int) Math.min(day, 99));
	}
}
