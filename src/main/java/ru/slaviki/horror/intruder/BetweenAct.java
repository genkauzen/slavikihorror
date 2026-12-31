package ru.slaviki.horror.intruder;

import java.util.Comparator;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Разошлись - он встаёт на полпути между вами, лицом к одному. Его видно целиком, он не прячется и не подходит.
 * Насмотрелись - медленно поворачивает голову туда, где второй, и уходит к нему. Успеете предупредить - второй знает, откуда ждать.
 */
public final class BetweenAct extends Act {
	public static final String ID = "between";
	/** Ближе этого люди ещё вместе, дальше он не успеет никого связать */
	private static final int APART = 40, FAR = 220;
	/** Сколько ждёт взгляда и сколько стоит под ним */
	private static final int WAITS = 20 * 70, STANDS = 50;

	private enum Step { COME, WAIT, SEEN, TURN, GO }

	private final ServerPlayer friend;
	private final Vec3 place;
	private Step step = Step.COME;
	private int seen;

	private BetweenAct(Stage s, ServerPlayer friend, Vec3 place) {
		super(ID, s.level(), s.target());
		this.friend = friend;
		this.place = place;
	}

	/** Второй из разошедшихся. null - все вместе или слишком далеко */
	private static ServerPlayer other(Stage s) {
		return s.friends(FAR).stream().filter(Party::plays).filter(p -> p.distanceTo(s.target()) > APART)
				.min(Comparator.comparingDouble(p -> p.distanceToSqr(s.target()))).orElse(null);
	}

	static double weight(Stage s) {
		return s.outside() && s.light() < .5 && s.friends(24).isEmpty() && other(s) != null ? 1.2 : 0;
	}

	static BetweenAct plan(Stage s) {
		ServerPlayer friend = other(s);
		if (friend == null) {
			return null;
		}
		Vec3 eye = s.target().getEyePosition();
		Vec3 way = friend.position().subtract(s.target().position()).multiply(1, 0, 1).normalize();
		// на линии между ними, на открытом месте: фигуру должно быть видно с ног до головы, а за спиной - лес, где второй
		Vec3 place = Stage.spot(s.level(), s.target().position().add(way.scale(24)), 0, 9, p -> {
			double far = p.distanceTo(s.target().position());
			return far < 15 || far > 34 || !Sight.clear(s.level(), eye, p.add(0, .5, 0), 1) || !Sight.clear(s.level(), eye, p.add(0, 2.2, 0), 1) ? 0
					: 10 - Math.abs(far - 22) * .3 + s.random().nextDouble() * 2;
		});
		return place == null ? null : new BetweenAct(s, friend, place);
	}

	/** Выходит со стороны второго и так, чтобы самого прихода не видели */
	@Override
	public List<Vec3> entries() {
		Vec3 way = place.subtract(target.position()).multiply(1, 0, 1).normalize();
		java.util.ArrayList<Vec3> doors = new java.util.ArrayList<>();
		for (int i = 0; i < 6 && doors.size() < 3; i++) {
			Vec3 door = Stage.spot(level, place.add(way.scale(10)), 0, 12, p -> p.distanceTo(target.position()) < 20 || Sight.anyoneSees(level, p) ? 0 : 10 - p.distanceTo(place) * .3 + random.nextDouble() * 3);
			if (door != null) {
				doors.add(door);
			}
		}
		return doors;
	}

	@Override
	protected boolean posing() {
		return step != Step.COME;      // сцена ради взгляда: уходит тоже шагом, а не бежит от того, что его видят
	}

	@Override
	public Vec3 stage() {
		return place;
	}

	private Vec3 there() {
		return friend.isRemoved() ? place.add(place.subtract(target.position()).normalize().scale(20)) : friend.position();
	}

	@Override
	protected void run() {
		if (step != Step.COME && step != Step.GO && me.distanceTo(target) < 9) {
			to(Step.GO);        // идут к нему: он не дерётся, он уже выбрал другого
			return;
		}
		switch (step) {
			case COME -> {
				if (sneak(place, Intruder.WALK, .8, true)) {
					to(Step.WAIT);
				} else if (at > 20 * 40) {
					fail();
				}
			}
			case WAIT -> {
				hold(place);
				me.turnTo(target.position(), 8);
				me.look(target.getEyePosition(), 10);
				seen = Sight.looks(target, me.eyes(), 14) || Sight.looks(target, me.position().add(0, 1.4, 0), 14) ? seen + 1 : 0;
				if (seen > 6) {
					sting(target);
					scared(.4f);
					to(Step.SEEN);
				} else if (at > WAITS) {
					fail();
				}
			}
			case SEEN -> {
				hold(place);
				me.turnTo(target.position(), 8);
				me.look(target.getEyePosition(), 10);
				if (at > STANDS) {
					to(Step.TURN);
				}
			}
			case TURN -> {
				// сначала голова, тело догоняет: видно, куда он смотрит
				hold(place);
				me.look(there().add(0, 1.5, 0), 5);
				if (at > 26) {
					me.turnTo(there(), 6);
				}
				if (at > 48) {
					scared(.2f);
					to(Step.GO);
				}
			}
			case GO -> {
				boolean gone = at > 60 && !Sight.anyoneSees(level, me.position()) || at > 60 && me.distanceTo(friend) < 14 || at > 20 * 16;
				if (friend.isRemoved() || !friend.isAlive()) {
					leave(Intruder.WALK);
				} else if (gone) {
					// и правда приходит ко второму: предупредили - тот готов
					prey = friend;
					follow(random.nextBoolean() ? PeekAct.ID : FollowAct.ID);
				} else if (at % 20 == 1) {
					me.go(friend.position(), at < 60 ? Intruder.WALK * .9 : Intruder.WALK * 1.2);
				}
			}
		}
	}

	private void to(Step next) {
		step = next;
		next();
	}

	String state() {
		return step + " " + at;
	}
}
