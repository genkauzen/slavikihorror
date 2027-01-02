package ru.slaviki.horror.story.build;

import net.minecraft.util.RandomSource;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.Sites;

/** Все чертежи по имени. variant - канал раций группы вышек, size - высота настила вышки, для остальных не важна. */
public final class Builds {
	private Builds() {
	}

	public static Plan make(String kind, int variant, int size, long seed, Plan.Ground ground) {
		Plan plan = new Plan(RandomSource.create(seed));
		switch (kind) {
			case Sites.TOWERS -> Lookouts.build(plan, size, RadioBlock.wave(variant), ground);
			case Sites.CASTLE -> Castle.build(plan, ground);
			case Sites.CAMP -> Places.camp(plan, ground);
			case Sites.CRYPT -> Places.crypt(plan, ground);
			case Sites.HUT -> Places.hut(plan, ground);
			case Sites.WELL -> Places.well(plan, ground);
			case Sites.VILLAGE -> Village.build(plan, ground);
			case Sites.PERCH -> ParkPlaces.perch(plan, ground);
			case Sites.GATE -> ParkPlaces.gate(plan, ground);
			case Sites.PIER -> ParkPlaces.pier(plan, ground);
			case Sites.HALT -> ParkPlaces.halt(plan, ground);
			case Sites.HIS -> HisLookout.build(plan, size, ground);
			case Sites.RIDGE -> ParkPlaces.ridge(plan, ground);
			case Sites.RINK -> WinterPlaces.rink(plan, ground);
			case Sites.BUS -> WinterPlaces.bus(plan, ground);
			case Sites.RELAY -> WinterPlaces.relay(plan, ground);
			case Sites.POST -> WinterPlaces.post(plan, ground);
			default -> ru.slaviki.horror.park.build.Kits.draw(kind).draw(plan, ground);
		}
		return plan.join();
	}
}
