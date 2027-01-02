package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Лыжня: идёт за снегоходом ровно в его колее. Из седла его не видно, а на повороте, когда своя колея оказывается сбоку, видно.
 * Остановились и обернулись - стоит в колее, не прячась. Поехали навстречу - сходит в лес.
 * Приёмы: угроза, которую видно только с одного места.
 */
public final class TrackAct extends Act {
	public static final String ID = "track";
	/** Сколько блоков колеи держит между собой и машиной */
	private static final double GAP = 42, LOST = 110;
	private static final int LASTS = 20 * 75;
	/** Быстрее своего бега он движется, только пока его никто не видит: по готовой колее ноги не вязнут */
	private static final double DASH = .62;

	private final Vec3 start;
	private final Wheels.Meter meter = new Wheels.Meter();
	private int seen, glimpses, still;
	private boolean shown;

	private TrackAct(Stage s, Vec3 start) {
		super(ID, s.level(), s.target());
		this.start = start;
	}

	/** Точка колеи в far блоках позади машины; null - колея короче */
	static Vec3 back(List<Vec3> trail, Vec3 from, double far) {
		double gone = 0;
		Vec3 last = from;
		for (int i = trail.size() - 1; i >= 0; i--) {
			gone += trail.get(i).distanceTo(last);
			last = trail.get(i);
			if (gone >= far) {
				return last;
			}
		}
		return null;
	}

	static double weight(Stage s) {
		return s.light() < .6 && Wheels.ridden(s.target()) != null && back(Roadbook.of(s.level()).trail(s.target()), s.target().position(), GAP) != null ? 1.3 : 0;
	}

	static TrackAct plan(Stage s) {
		List<Vec3> trail = Roadbook.of(s.level()).trail(s.target());
		for (double far : new double[]{GAP, GAP + 12, GAP + 24, GAP - 10}) {
			Vec3 at = back(trail, s.target().position(), far), feet = at == null ? null : Ways.ground(s.level(), at);
			if (feet != null && !Sight.anyoneSees(s.level(), feet)) {
				return new TrackAct(s, feet);
			}
		}
		return null;
	}

	@Override
	public Vec3 stage() {
		return start;
	}

	@Override
	public Vec3 entry() {
		return start;
	}

	/** На него и должны посмотреть */
	@Override
	protected boolean posing() {
		return Sight.nearest(level, me.position()) > 8;
	}

	@Override
	protected void run() {
		meter.tick(target.position());
		List<Vec3> trail = Roadbook.of(level).trail(target);
		double far = me.distanceTo(target);
		me.look(target.getEyePosition(), 9);
		me.steps(Intruder.Steps.PLAYER);
		if (far > LOST) {
			ends("уехали");
			leave(Intruder.WALK);
			return;
		}
		if (cornered(13)) {
			scared(.35f);
			ends("повернули к нему");
			leave(Intruder.RUN);
			return;
		}
		Player who = watcher(28);
		if (who != null) {
			if (++seen == 5) {
				glimpses++;
				shown = true;
				scared(glimpses == 1 ? .35f : .15f);
				sting(who);
			}
		} else {
			seen = 0;
		}
		// стоят - и он стоит, где застали: в колее, руки вниз
		still = meter.still() > 8 ? still + 1 : 0;
		if (still > 0) {
			me.getNavigation().stop();
			me.turnTo(target.position(), 7);
			if (still > 20 * 14) {
				ends("стоял в колее");
				leave(Intruder.CREEP);
			}
			return;
		}
		Vec3 to = back(trail, target.position(), GAP);
		Vec3 feet = to == null ? null : ground(to);
		// ближе GAP не подбирается: ждёт в колее, пока машина отъедет
		if (feet != null && nearest(trail, me.position()) < nearest(trail, to)) {
			boolean hidden = !Sight.anyoneSees(level, me.position());
			if (hidden) {
				slide(trail);
			} else if (at % 5 == 0) {
				Vec3 next = ahead(trail, 9);
				me.go(next == null ? feet : next, Intruder.RUN);
			}
		}
		if (at > LASTS && !Sight.anyoneSees(level, me.position())) {
			ends(shown ? "отстал" : "не оглянулись");
			leave(Intruder.WALK);
		}
	}

	/** Ближайшая точка колеи */
	private static int nearest(List<Vec3> trail, Vec3 from) {
		int best = -1;
		for (int i = 0; i < trail.size(); i++) {
			if (best < 0 || trail.get(i).distanceToSqr(from) < trail.get(best).distanceToSqr(from)) {
				best = i;
			}
		}
		return best;
	}

	private Vec3 ahead(List<Vec3> trail, double far) {
		double gone = 0;
		for (int i = Math.max(0, nearest(trail, me.position())) + 1; i < trail.size(); i++) {
			gone += trail.get(i).distanceTo(trail.get(i - 1));
			if (gone >= far) {
				return ground(trail.get(i));
			}
		}
		return null;
	}

	/** Пока не видят, бежит от точки к точке колеи, не срезая: на снегу его следы ложатся в неё же */
	private void slide(List<Vec3> trail) {
		int now = nearest(trail, me.position());
		if (now < 0 || now + 1 >= trail.size()) {
			return;
		}
		Vec3 next = trail.get(now).distanceTo(me.position()) > 1.2 && now > 0 && trail.get(now).subtract(me.position()).dot(trail.get(now + 1).subtract(trail.get(now))) > 0 ? trail.get(now) : trail.get(now + 1);
		Vec3 step = next.subtract(me.position()).multiply(1, 0, 1);
		if (step.lengthSqr() < 1e-4) {
			return;
		}
		Vec3 to = me.position().add(step.normalize().scale(Math.min(DASH, step.length())));
		Vec3 feet = ground(to);
		if (feet == null || Math.abs(feet.y - me.getY()) > 2.2 || Sight.anyoneSees(level, feet)) {
			return;
		}
		me.getNavigation().stop();
		me.turnTo(next, 30);
		me.setPos(to.x, feet.y, to.z);
	}

	int glimpses() {
		return glimpses;
	}
}
