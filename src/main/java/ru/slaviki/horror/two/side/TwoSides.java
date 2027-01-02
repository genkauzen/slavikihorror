package ru.slaviki.horror.two.side;

import java.util.List;

import ru.slaviki.horror.frost.HeatSources;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Missions;

/** Побочные дела второй главы. Порядок - тот, в котором они предлагаются */
public final class TwoSides {
	private static final List<Mission> ALL = List.of(new Letters(), new Fuel(), new Sawmill(), new Zond(), new Fir(), new Bite(), new Numbers(), new Ski(), new Bath(), new Cinema(), new Fort(), new Halt(), new Driver(), new Costume(), new Lights());
	private static boolean done;

	private TwoSides() {
	}

	public static List<Mission> all() {
		return ALL;
	}

	public static void init() {
		if (done) {
			return;
		}
		done = true;
		all().forEach(Missions::add);
		HeatSources.register(player -> Bath.warms(player.serverLevel(), player.blockPosition()) ? 1 : 0);
	}
}
