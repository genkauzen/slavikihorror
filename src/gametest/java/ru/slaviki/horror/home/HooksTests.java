package ru.slaviki.horror.home;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.park.Stops;
import ru.slaviki.horror.park.build.Decor;

/** Старая одежда есть в каждом посёлке: на настоящих дворах карты, с настоящими зёрнами */
public class HooksTests implements FabricGameTest {
	@GameTest(template = EMPTY_STRUCTURE)
	public void everySettlementHasOldClothes(GameTestHelper test) {
		Map<Place, int[]> sum = new EnumMap<>(Place.class);
		List<String> bare = new ArrayList<>();
		for (Stops.Stop stop : Stops.get().all()) {
			int beds = 0, hooks = 0, wardrobes = 0;
			for (BlockState state : stop.plan().blocks.values()) {
				if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD) beds++;
				if (state.is(Decor.COAT)) hooks++;
				if (state.getBlock() instanceof WardrobeBlock) wardrobes++;
			}
			if (stop.place() != null) {
				int[] all = sum.computeIfAbsent(stop.place(), place -> new int[3]);
				all[0] += beds;
				all[1] += hooks;
				all[2] += wardrobes;
			}
			if (beds > 0 && hooks == 0) bare.add((stop.place() == null ? "дорога" : stop.place().name()) + ":" + stop.kind() + " коек " + beds + " шкафов " + wardrobes);
		}
		sum.forEach((place, all) -> org.slf4j.LoggerFactory.getLogger("hooks").info("ВЕШАЛКИ {} коек {} вешалок {} шкафов {}", place, all[0], all[1], all[2]));
		org.slf4j.LoggerFactory.getLogger("hooks").info("ВЕШАЛКИ без пальто: {}", bare);
		test.assertTrue(bare.isEmpty(), "живут, а пальто нет: " + bare);
		for (Place place : List.of(Place.KEDROVKA, Place.AUTOBASE, Place.YOLOCHKA, Place.NIZHNIE, Place.ZAOZERYE, Place.ZARYANSK)) {
			test.assertTrue(sum.containsKey(place) && sum.get(place)[1] > 0, "нет ни одной вешалки: " + place);
		}
		test.succeed();
	}
}
