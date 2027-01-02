package ru.slaviki.horror.park.build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Клетки чертежей, которыми пользуется сюжет (two/**: Spots.local, local, shop и соседние с ними).
 * Координаты чертежа до поворота; обстановка обходит каждую коробку ещё на клетку. Метки marks добавлять не надо.
 * Добавил в сюжете новую точку - впиши сюда.
 */
final class Reserved {
	/** Коробка x1, y1, z1, x2, y2, z2 */
	private static final Map<String, List<int[]>> BOXES = new HashMap<>();

	private Reserved() {
	}

	static List<int[]> of(String kind) {
		return BOXES.getOrDefault(kind, List.of());
	}

	private static void box(String kind, int x1, int y1, int z1, int x2, int y2, int z2) {
		BOXES.computeIfAbsent(kind, k -> new ArrayList<>()).add(new int[]{Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
				Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2)});
	}

	private static void cell(String kind, int x, int y, int z) {
		box(kind, x, y, z, x, y, z);
	}

	static {
		// Buran: машины и выезды из боксов, сани на привязи, дыра в перегородке, стул диспетчера
		for (int x : new int[]{-7, 7}) box("site_shop", x - 2, 1, -1, x + 2, 3, 9);
		cell("site_shop", -7, 0, 12);
		cell("site_shop", -3, 0, 14);
		box("site_boxes", -2, 1, -1, 2, 2, 10);
		box("site_boxes", 3, 1, -3, 5, 2, -3);
		cell("site_boxes", 9, 0, 10);
		box("site_boxes", 0, 0, 9, 0, 0, 16);
		box("site_dispatch", -3, 1, -3, -3, 2, -1);
		cell("site_dispatch", 0, 0, 7);
		// Fuel, листы
		cell("site_fuel", 0, 1, 11);
		cell("site_fuel", -14, 0, 9);
		cell("site_fuel", -3, 1, -7);
		cell("site_clerk", -4, 1, -3);
		cell("site_radio", -6, 1, -4);
		cell("site_diesel", -2, 2, 0);
		cell("site_hall", -13, 1, -5);
		cell("site_points", -4, 1, 14);
		// Train: фонарь у навеса и платформа, по которой идут люди
		cell("site_train", 4, 3, 14);
		box("site_train", -20, 2, 12, 20, 3, 14);
		cell("site_mill", 0, 3, -1);
		cell("site_mill", -15, 2, -1);
		cell("site_mill", -16, 1, 4);
		for (int[] g : new int[][]{{-4, 13, -16}, {-6, 8, -6}, {-2, 5, 4}, {-6, 2, 12}, {-4, 1, 19}}) cell("site_lift", g[0], g[1], g[2]);

		// Зарянск: кино, радиоузел, почта, горисполком, КПП
		cell("city_zarya", 0, 1, -6);
		cell("city_zarya", 8, 1, 8);
		box("city_zarya", -3, 1, 0, -3, 1, 0);
		cell("city_zarya", 3, 1, 0);
		cell("city_zarya", -10, 1, 5);
		cell("city_zarya", 0, 1, 2);
		box("city_zarya", 0, 2, -9, 0, 6, 7);
		for (int x : new int[]{-8, 8}) cell("city_radio", x, 2, -3);
		cell("city_post", 0, 1, -3);
		cell("city_council", 0, 1, 0);
		for (int z = -6; z <= 6; z++) cell("city_gate", -3, 1, z);
		cell("city_gate", 1, 0, 6);

		// Census: квартиры. В каждой дверь, пальто, кружки, щётки, койка, вторая чашка и окно
		for (String kind : new String[]{"city_panel", "city_house"}) {
			int wide = kind.equals("city_panel") ? 16 : 12, floors = kind.equals("city_panel") ? 5 : 2;
			for (int f = 0; f < floors; f++) {
				for (int s : new int[]{-1, 1}) {
					int y = f * 4;
					box(kind, s * 3, y + 1, 1, s * 4, y + 2, 4);
					box(kind, s * (wide - 2), y + 1, 1, s * (wide - 2), y + 2, 4);
					box(kind, s * (wide - 4), y + 1, -6, s * (wide - 2), y + 2, -6);
					box(kind, s * 8, y + 2, 9, s * 8, y + 2, 10);
					box(kind, s * 3, y, 0, s * 4, y + 1, 1);
				}
			}
		}

		// Roll: кружки в корпусах лагеря; сбор у флага
		for (String hut : new String[]{"camp_red", "camp_blue", "camp_gold"}) {
			for (int x : new int[]{-9, 9}) {
				for (int k = 0; k < 4; k++) cell(hut, x, 2, -4 + 3 * k);
			}
			cell(hut, 0, 1, 0);
		}
		cell("camp_flag", 0, 1, 0);
		cell("camp_flag", 3, 0, 3);

		// Баня: печь, дрова, вода, лавки
		cell("ked_bath", 4, 1, -4);
		cell("ked_bath", -4, 1, 2);
		cell("ked_bath", 2, 1, -4);
		box("ked_bath", -4, 2, -4, -4, 2, -1);
		box("ked_bath", -3, 1, 4, 3, 1, 4);
		cell("ked_bath", 0, 2, -2);

		// Costume, Letters, Numbers
		for (int i = 0; i < 3; i++) cell("ked_tailor", i * 2, 1, 8);
		cell("ked_teacher", -2, 1, -2);
		cell("ked_veranda", 3, 1, 0);
		cell("ked_baker", 3, 1, 5);
		cell("ked_watch", -2, 1, 5);
		cell("ked_twins", 6, 1, 5);
		cell("ked_teacher", 4, 1, 5);
		cell("ked_driver", -4, 1, 4);
		cell("ked_mezzanine", 3, 1, 5);
		cell("ked_veranda", -4, 1, 4);
		cell("ked_tailor", -4, 1, 4);
		cell("ked_postman", -2, 1, 5);
		cell("frost_mail", 5, 1, 3);
		cell("fir_reader", -2, 1, -2);
		box("fir_reader", -3, 2, -3, 0, 2, -3);
		cell("ked_well", 0, 0, 2);
	}
}
