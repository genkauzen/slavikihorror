package ru.slaviki.horror.park.build;

import java.util.List;
import java.util.Map;

import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.build.Plan;

/** Набор чертежей и планировок. Каждый набор живёт в своём классе, общий список - в {@link Kits}. */
public interface Kit {
	/** Чертёж: y = 0 - первый свободный блок над землёй, вход смотрит на юг. Звать join не нужно. */
	interface Draw {
		void draw(Plan plan, Plan.Ground ground);
	}

	/** Чертежи по имени; имя одно на весь парк */
	Map<String, Draw> draws();

	/** Что стоит в каждом посёлке */
	Map<Place, List<Lot>> lots();

	/** Улицы посёлков */
	Map<Place, List<Street>> streets();

	/** Чертежи, которые карта сама ставит вдоль дорог, входом к дороге */
	default List<String> roadside() {
		return List.of();
	}
}
