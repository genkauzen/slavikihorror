package ru.slaviki.horror.intruder;

import java.util.ArrayDeque;

import net.minecraft.world.phys.Vec3;

/**
 * Стоит за стеклом и повторяет человека, как зеркало, только с опозданием в полсекунды. А потом поворачивает голову раньше него.
 * Приёмы: почти правильно; правило, потом его нарушение.
 */
public final class EchoAct extends WindowAct {
	public static final String ID = "echo";
	/** Полсекунды */
	static final int LATE = 10;

	private record Pose(double side, Vec3 view, boolean low, boolean swings) {
	}

	private final ArrayDeque<Pose> past = new ArrayDeque<>();
	private int copied, still, hand, first, tapped;
	private Vec3 was = Vec3.ZERO;
	private boolean ahead;

	private EchoAct(Stage s, House.Opening place) {
		super(ID, s, place);
	}

	static double weight(Stage s) {
		return s.inside() && s.night() && s.house().glow(s.level()) > 0 && window(s, 8, o -> clear(s, o)) != null ? .75 * s.drawn() : 0;
	}

	static boolean clear(Stage s, House.Opening o) {
		return !ru.slaviki.horror.night.Frost.on(s.level(), o.pos(), s.level().getBlockState(o.pos()));
	}

	static EchoAct plan(Stage s) {
		House.Opening place = window(s, 12, o -> clear(s, o));
		return place == null ? null : new EchoAct(s, place);
	}

	/** Взгляд, отражённый в стекле: out - наружу */
	static Vec3 mirrored(Vec3 view, Vec3 out) {
		return view.subtract(out.scale(2 * view.dot(out)));
	}

	@Override
	protected boolean cue() {
		return at > 30 && (!watched(50) || at > 20 * 8);
	}

	@Override
	protected void play() {
		Vec3 view = target.getViewVector(1);
		past.addLast(new Pose(side(target.position()), view, target.isCrouching(), target.swinging));
		if (past.size() <= LATE) {
			front(side(target.position()), .06);
			return;
		}
		Pose then = past.removeFirst();
		still = view.dot(was) > .9995 ? still + 1 : 0;
		was = view;
		boolean watches = looks(target, 40);
		if (copied == 0 && !watches) {
			// ещё не заметили: стоит и ждёт, потом один раз стукнет ногтем
			front(then.side * .8, .06);
			me.look(target.getEyePosition(), 6);
			if (++first >= 20 * 14) {
				if (tapped == 0) {
					me.raiseHand((float) (place.pos().getY() + .5 - me.getY()));
				}
				nail(++tapped - 16, .8f);
				if (tapped > 24) {
					me.raiseHand(0);
					first = 0;
					tapped = -1000;
				}
			}
			if (at > 20 * 34) {
				off();
			}
			return;
		}
		if (ahead) {
			// человек ещё смотрит на него, а он уже смотрит ему за спину
			front(then.side * .8, .04);
			me.look(target.getEyePosition().add(in.scale(5)).add(along.scale(target.getEyePosition().subtract(house.bounds.getCenter()).dot(along) > 0 ? -4 : 4)), 16);
			me.face(0, .1f);
			if (at > 46 || at > 12 && !looks(target, 65)) {
				scared(.5f);
				off();
			}
			return;
		}
		if (++copied == 6) {
			sting(target);
			scared(.2f);
		}
		front(then.side * .8, .13);
		me.bend(then.low ? Math.min(1, bend + .35f) : bend);
		me.look(me.eyes().add(mirrored(then.view, in.scale(-1)).scale(6)), 30);
		if (then.swings && hand == 0) {
			hand = 14;
			me.tap();
		}
		hand = Math.max(0, hand - 1);
		me.raiseHand(hand > 0 ? (float) (place.pos().getY() + .45 - me.getY()) : 0);
		// повторял достаточно, и человек замер: пора ошибиться
		if (copied > 130 && still > 14 || copied > 20 * 15) {
			ahead = true;
			me.raiseHand(0);
			next();
		}
	}
}
