package ru.slaviki.horror.two;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Все дела главы */
public final class Missions {
	private static final List<Mission> ALL = new ArrayList<>();

	private Missions() {
	}

	public static void add(Mission mission) {
		ALL.removeIf(old -> old.id.equals(mission.id));
		ALL.add(mission);
		ALL.sort(Comparator.comparingInt(one -> one.number == 0 ? Integer.MAX_VALUE : one.number));
	}

	/** Только для тестов */
	static void remove(String id) {
		ALL.removeIf(old -> old.id.equals(id));
	}

	public static List<Mission> all() {
		return ALL;
	}

	public static Mission get(String id) {
		return ALL.stream().filter(mission -> mission.id.equals(id)).findFirst().orElse(null);
	}
}
