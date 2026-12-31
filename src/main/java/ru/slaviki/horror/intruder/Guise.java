package ru.slaviki.horror.intruder;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.path.Reach;

/** Общее для сцен в чужом облике: откуда выйти, чтобы дойти, и как давно его так не видели */
final class Guise {
	/** Столько лестниц и коридоров он готов пройти в чужом лице */
	private static final int FAR = 90;
	private static final int DOORS = 5;
	/** Час игры без двойника - и он берётся за него охотнее, к полутора часам почти наверняка */
	private static final long HOUR = 72000;

	private Guise() {
	}

	static boolean wears(String trick) {
		return trick.equals(DoubleAct.ID) || trick.equals(MimicAct.ID);
	}

	/** Во сколько раз охотнее: за вечер вдвоём и больше его должны встретить хотя бы раз */
	static double due(Memory memory, long now, int people) {
		if (people < 2) {
			return 1;
		}
		long last = memory.people().stream().flatMap(p -> p.shown.entrySet().stream()).filter(e -> wears(e.getKey())).mapToLong(java.util.Map.Entry::getValue).max().orElse(now - HOUR);
		return 1 + 4 * Math.clamp((now - last) / (double) HOUR - .35, 0, 1);
	}

	/** Откуда выйти и куда подойти. doors - по порядку, лучшее первым */
	record Way(List<Vec3> doors, Vec3 near) {
	}

	/** Дорога к человеку, на которой его появления никто не увидит. toward - с какой стороны его ждут. null - ногами сюда не дойти */
	static Way way(Stage s, Vec3 toward) {
		ServerPlayer target = s.target();
		boolean daytime = s.light() > .5f;
		List<Reach.Spot> all = Reach.around(s.level(), target.blockPosition(), FAR);
		Vec3 near = all.stream().filter(p -> p.steps() >= 2 && p.steps() <= 5 && p.at().distanceTo(target.position()) >= 1.8)
				.filter(p -> !daytime || !s.level().canSeeSky(BlockPos.containing(p.at())))
				.min(Comparator.comparingDouble(p -> Math.abs(p.at().y - target.getY()) * 3 + s.random().nextDouble())).map(Reach.Spot::at).orElse(null);
		if (near == null) {
			return null;
		}
		record Rated(Vec3 at, double value) {
		}
		Vec3 way = toward.subtract(target.position()).multiply(1, 0, 1).normalize();
		// взгляды проверяются только у лучших: луч к каждой из тысяч клеток стоил бы дорого
		List<Rated> rated = all.stream().filter(p -> p.steps() >= 14 && s.level().isPositionEntityTicking(BlockPos.containing(p.at())))
				.filter(p -> !daytime || !s.level().canSeeSky(BlockPos.containing(p.at())))
				.filter(p -> p.at().distanceTo(target.position()) >= 11 && Sight.nearest(s.level(), p.at()) >= 9)
				.map(p -> new Rated(p.at(), p.at().subtract(target.position()).multiply(1, 0, 1).normalize().dot(way) * 12 - Math.abs(p.steps() - 30) * .25 + s.random().nextDouble() * 6))
				.sorted(Comparator.comparingDouble(p -> -p.value())).toList();
		Predicate<Vec3> hidden = p -> !Sight.anyoneSees(s.level(), p);
		List<Vec3> doors = new java.util.ArrayList<>();
		int looks = 0;
		for (Rated spot : rated) {
			if (doors.size() >= DOORS || looks >= 160) {
				break;
			}
			if (doors.stream().anyMatch(d -> d.distanceTo(spot.at) < 4)) {
				continue;
			}
			looks++;
			if (hidden.test(spot.at)) {
				doors.add(spot.at);
			}
		}
		return doors.isEmpty() ? null : new Way(doors, near);
	}
}
