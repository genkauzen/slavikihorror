package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.phys.Vec3;

/** Идёт следом и ступает только вместе с человеком. Тот остановился - ещё один лишний шаг. Обернулся - никого или тёмная фигура далеко. */
public final class FollowAct extends Act {
	public static final String ID = "follow";
	/** Дальше тринадцати блоков шагов не слышно, а ступать в такт вслепую нельзя */
	private static final double GAP = 13;
	/** Столько тиков без звука и вида - человек встал или затаился; после стольких же вчетверо он его потерял */
	private static final int LOST = 60;
	private final Vec3 start;
	private boolean near;
	private int extra;
	private int still;
	/** Куда и как человек шёл, когда его было видно */
	private Vec3 way = Vec3.ZERO;
	private boolean runs;
	private final int length;

	private FollowAct(Stage s, Vec3 start) {
		super(ID, s.level(), s.target());
		this.start = start;
		length = 20 * (25 + random.nextInt(40));
	}

	static FollowAct plan(Stage s) {
		Vec3 back = s.target().getViewVector(1).multiply(1, 0, 1).normalize().scale(-18);
		Vec3 at = Stage.spot(s.level(), s.target().position().add(back), 0, 8, p -> Sight.anyoneSees(s.level(), p) ? 0 : 1);
		return at == null ? null : new FollowAct(s, at);
	}

	@Override
	public Vec3 stage() {
		return start;
	}

	/** Выходит из-за спины и недалеко: пока шёл бы полсотни блоков, человек давно ушёл бы, а подсказать ему некому */
	@Override
	public List<Vec3> entries() {
		List<Vec3> doors = new ArrayList<>();
		Vec3 view = target.getViewVector(1).multiply(1, 0, 1).normalize();
		for (int i = 0; i < 3; i++) {
			Vec3 at = Stage.spot(level, target.position(), 20, 30, p -> Sight.nearest(level, p) < 18 || Sight.anyoneSees(level, p) ? 0
					: 2 - p.subtract(target.position()).normalize().dot(view) + random.nextDouble() * .5);
			if (at != null) {
				doors.add(at);
			}
		}
		return doors;
	}

	@Override
	protected double rough() {
		return 6;
	}

	@Override
	protected void run() {
		Senses.Trace trace = me.senses().of(target);
		Vec3 where = trace.where;
		if (!near) {
			if (stared(20)) {
				return;
			}
			// не нашёл дорогу за шесть секунд: не топчется, а появляется за спиной, пока ни то ни другое место не видят
			if (at > 20 * 6 && at % 20 == 0 && !Sight.anyoneSees(level, me.position()) && !Sight.anyoneSees(level, start)) {
				me.getNavigation().stop();
				me.moveTo(start.x, start.y, start.z);
				near = true;
				next();
				return;
			}
			if (sneak(start, Intruder.WALK, 2) || trace.heard > 0 && level.getGameTime() - trace.when < 10 && me.position().distanceTo(where) < GAP * 1.3) {
				near = true;
				next();
			}
			return;
		}
		me.manner(Gait.Manner.YOURS);
		me.look(where.add(0, 1.4, 0), 14);
		if (cornered(6)) {
			scared(.4f);
			leave(Intruder.RUN);
			return;
		}
		if (stared(20)) {
			return;
		}
		Vec3 trail = trail(trace);
		long silent = level.getGameTime() - trace.when;
		if (silent > LOST) {
			// след остыл: молча идёт туда, где слышал, и дальше, куда человек обычно ходит
			me.steps(Intruder.Steps.SILENT);
			if (silent > LOST * 5) {
				ends("потерял человека");
				leave(Intruder.CREEP);
			} else if (at % 10 == 0) {
				me.go(trail, Intruder.WALK);
			}
			return;
		}
		// идёт ли человек, знает по глазам и ушам: присел и затаился в темноте - и он тоже замрёт
		boolean sees = me.senses().sees(target);
		boolean walks = sees ? target.getKnownMovement().horizontalDistanceSqr() > .002 : level.getGameTime() - trace.heard < 12;
		me.steps(sees && target.isShiftKeyDown() ? Intruder.Steps.SILENT : Intruder.Steps.PLAYER);
		if (sees && walks) {
			way = target.getKnownMovement().multiply(1, 0, 1).normalize();
			runs = target.isSprinting();
		}
		if (walks) {
			still = 0;
			extra = 8 + random.nextInt(3);     // после остановки ровно один лишний шаг
		} else {
			still++;
		}
		if ((walks || still < extra) && me.position().distanceTo(where) > GAP * .6) {
			if (at % 6 == 0) {
				Vec3 behind = where.subtract(way.scale(GAP * .8));
				Vec3 to = ground(behind);
				me.go(to == null ? where : to, runs ? Intruder.WALK * 1.25 : Intruder.WALK);
			}
			if (at % 60 == 0 && walks) {
				scared(.05f);
			}
		} else {
			me.getNavigation().stop();
		}
		if (at > length) {
			leave(Intruder.CREEP);
		}
	}
}
