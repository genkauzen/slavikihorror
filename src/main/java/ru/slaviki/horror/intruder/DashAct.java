package ru.slaviki.horror.intruder;

import net.minecraft.world.phys.Vec3;

/** Т65: силуэт перебегает от дерева к дереву на краю зрения. Полсекунды - и показалось. */
public final class DashAct extends Act {
	public static final String ID = "dash";
	private final Vec3 from;
	private final Vec3 to;
	private int stage;
	private int wait;

	private DashAct(Stage s, Vec3 from, Vec3 to) {
		super(ID, s.level(), s.target());
		this.from = from;
		this.to = to;
		wait = 30 + random.nextInt(60);
	}

	static DashAct plan(Stage s) {
		Vec3 eye = s.target().getEyePosition();
		Vec3 look = s.target().getViewVector(1).multiply(1, 0, 1).normalize();
		// начало и конец скрыты, а между ними есть просвет
		Vec3 a = Stage.spot(s.level(), s.target().position().add(look.scale(19)), 3, 13, p -> hidden(s, p) ? 1 + s.random().nextDouble() : 0);
		if (a == null) {
			return null;
		}
		Vec3 b = Stage.spot(s.level(), a, 6, 15, p -> {
			if (!hidden(s, p)) {
				return 0;
			}
			int open = 0;
			for (int i = 1; i < 8; i++) {
				if (Sight.clear(s.level(), eye, a.lerp(p, i / 8.).add(0, 2.4, 0), 1)) {
					open++;
				}
			}
			return open >= 2 && open <= 6 ? 1 + open * .1 : 0;
		});
		return b == null ? null : new DashAct(s, a, b);
	}

	private static boolean hidden(Stage s, Vec3 p) {
		return p.distanceTo(s.target().position()) > 11 && !Sight.clear(s.level(), s.target().getEyePosition(), p.add(0, 2.4, 0), 1)
				&& !Sight.clear(s.level(), s.target().getEyePosition(), p.add(0, 1.2, 0), 1);
	}

	@Override
	public Vec3 stage() {
		return from;
	}

	@Override
	protected void run() {
		me.look(me.senses().of(target).where.add(0, 1.5, 0), 20);
		if (stage == 0) {
			if (arrive(from, Intruder.WALK, 1.2)) {
				stage = 1;
				next();
			}
		} else if (stage == 1) {
			// ждёт, пока человек повернётся примерно сюда, но не в упор
			boolean around = Sight.looks(target, me.position().lerp(to, .5).add(0, 2, 0), 48);
			if (at > wait && around || at > wait + 240) {
				stage = 2;
				me.steps(Intruder.Steps.PLAYER);
				if (!me.go(to, Intruder.RUN * 1.08)) {
					fail();
				}
				next();
			}
		} else if (me.getNavigation().isDone() || at > 70) {
			leave(Intruder.CREEP);
		} else if (watcher(40) != null) {
			scared(.06f);
		}
	}
}
