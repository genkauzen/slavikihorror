package ru.slaviki.horror.park.build;

import java.util.List;
import java.util.Map;


import ru.slaviki.horror.park.Place;

import static net.minecraft.world.level.block.Rotation.CLOCKWISE_180;
import static net.minecraft.world.level.block.Rotation.NONE;

/** Хутора на краю парка: своих чертежей нет, стоят те же дома, что в деревнях, но по два-три и в глуши */
public final class FarmKit implements Kit {
	@Override
	public Map<String, Draw> draws() {
		return Map.of();
	}

	private static List<Lot> farm(String north, String south, String yard) {
		return List.of(new Lot(north, -9, -15, NONE), new Lot(south, 10, 16, CLOCKWISE_180), new Lot(yard, 14, -13, NONE));
	}

	@Override
	public Map<Place, List<Lot>> lots() {
		return Map.of(
				Place.HUTOR_BOR, farm("fir_guard", "ked_watch", "ked_well"),
				Place.HUTOR_KLYUCH, farm("ked_veranda", "fir_empty", "ked_well"),
				Place.HUTOR_DALNIY, farm("fir_twins", "ked_tailor", "ked_well"),
				Place.HUTOR_LOG, farm("fir_bellman", "fir_reader", "ked_well"),
				Place.HUTOR_GAR, farm("fir_silent", "ked_driver", "ked_well"),
				Place.HUTOR_TIHIY, farm("ked_teacher", "ked_postman", "ked_well"));
	}

	@Override
	public Map<Place, List<Street>> streets() {
		List<Street> lane = List.of(new Street(-24, 0, 24, 0, 3, false));
		return Map.of(Place.HUTOR_BOR, lane, Place.HUTOR_KLYUCH, lane, Place.HUTOR_DALNIY, lane, Place.HUTOR_LOG, lane, Place.HUTOR_GAR, lane, Place.HUTOR_TIHIY, lane);
	}
}
