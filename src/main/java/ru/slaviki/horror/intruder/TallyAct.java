package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;

/**
 * Медленно ведёт пальцем вдоль окна и останавливается напротив каждого, по одному стуку ногтем. И ещё раз там, где никого нет.
 * Приёмы: почти правильно; ненадёжное знакомое.
 */
public final class TallyAct extends WindowAct {
	public static final String ID = "tally";

	/** who == null - пустое место */
	private record Stop(ServerPlayer who, double side) {
	}

	private final List<Stop> stops = new ArrayList<>();
	private int stop = -1, stays;
	private boolean noticed;

	private TallyAct(Stage s, House.Opening place) {
		super(ID, s, place);
	}

	static double weight(Stage s) {
		if (!s.inside() || !s.night() || window(s, 9, o -> EchoAct.clear(s, o)) == null) {
			return 0;
		}
		long people = s.friends(12).stream().filter(p -> s.house().contains(p.blockPosition())).count();
		return (people > 0 ? 1 : .3) * s.drawn();
	}

	static TallyAct plan(Stage s) {
		House.Opening place = window(s, 12, o -> EchoAct.clear(s, o));
		return place == null ? null : new TallyAct(s, place);
	}

	/** Место, дальше всего от занятых: там он и насчитает лишнего. from, to - края окна */
	static double empty(List<Double> taken, double from, double to) {
		double best = to, far = -1;
		for (int i = 0; i <= 12; i++) {
			double at = from + (to - from) * i / 12, near = taken.stream().mapToDouble(x -> Math.abs(x - at)).min().orElse(9);
			if (near > far + 1e-6) {
				far = near;
				best = at;
			}
		}
		return best;
	}

	private double fit(double side) {
		return Math.max(-left, Math.min(right, side));
	}

	@Override
	protected boolean cue() {
		return at > 30 && (!watched(50) || at > 20 * 6);
	}

	/** Считает тех, кого видит или только что слышал. Кто затих в шкафу, на того палец не покажет */
	private boolean knows(ServerPlayer player) {
		Senses.Trace trace = me.senses().of(player);
		return Hiding.of(player) == null ? Sight.clear(level, me.eyes(), player.getEyePosition()) || Sight.figure(level, place.center(), player.position()) || level.getGameTime() - Math.max(trace.heard, trace.seen) < 200
				: level.getGameTime() - trace.heard < 200;
	}

	@Override
	protected void play() {
		float high = (float) (place.pos().getY() + .5 - me.getY());
		if (at == 1) {
			List<Double> taken = new ArrayList<>();
			level.players().stream().filter(p -> !p.isSpectator() && p.isAlive() && house.contains(p.blockPosition()) && knows(p))
					.sorted(Comparator.comparingDouble(p -> side(p.position()))).forEach(p -> {
						stops.add(new Stop(p, fit(side(p.position()))));
						taken.add(fit(side(p.position())));
					});
			stops.add(new Stop(null, empty(taken, -left, right)));
		}
		if (stop < 0) {
			// встаёт у края и ждёт, пока на него посмотрят: считать в пустоту незачем
			me.look(target.getEyePosition(), 6);
			front(-left, .06);
			noticed |= at > 14 && watcher(24) != null;
			if (noticed && ++stays > 16 || at > 20 * 12) {
				sting(watcher(24));
				scared(.2f);
				stop = 0;
				stays = 0;
				me.raiseHand(high);
			}
			return;
		}
		Stop now = stops.get(stop);
		// палец ложится чуть сбоку от середины тела
		boolean there = front(now.side + .2, .035);
		Vec3 empty = place.center().add(along.scale(now.side)).add(in.scale(2.4)).add(0, .7, 0);
		me.look(now.who == null ? empty : now.who.getEyePosition(), 5);
		me.raiseHand(high);
		if (!there && stays == 0) {
			return;
		}
		nail(stays - 8, .8f);
		int holds = now.who == null ? 70 : 28;
		if (now.who == null) {
			me.face(0, .18f * Math.min(1, stays / 30f));
			if (stays == 20) {
				me.pleased();       // этому, которого нет, он улыбается
				scared(.4f);
			}
		}
		if (++stays > holds) {
			stays = 0;
			if (++stop >= stops.size()) {
				off();
			}
		}
	}
}
