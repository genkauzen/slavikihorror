package ru.slaviki.horror.park.build;

import java.util.ArrayList;
import java.util.List;

/** Все наборы построек второй главы */
public final class Kits {
	private static final List<Kit> ALL = new ArrayList<>();

	private Kits() {
	}

	public static void add(Kit kit) {
		ALL.add(kit);
	}

	public static List<Kit> all() {
		return ALL;
	}

	public static Kit.Draw draw(String kind) {
		for (Kit kit : ALL) {
			Kit.Draw draw = kit.draws().get(kind);
			if (draw != null) {
				return draw;
			}
		}
		throw new IllegalArgumentException(kind);
	}
}
