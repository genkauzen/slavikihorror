package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.track.Tracks;

/**
 * Попутчик: ночью у обочины стоит человек с поднятой рукой. Остановились - никого, следы кончаются у пассажирской двери.
 * Проехали - позже он стоит впереди ещё раз, ближе к полотну, а в третий раз посреди дороги.
 * Приёмы: повтор с нарастанием; почти правильно.
 */
public final class HitchAct extends Act {
	public static final String ID = "hitch";
	static final int TURNS = 3;
	/** Через сколько он окажется впереди снова */
	private static final int AGAIN = 20 * 35;
	private static final int STANDS = 20 * 80;

	private enum Part { COME, STAND, DOOR, PASSED }

	private final Vec3 place;
	/** Которое это появление за ночь, с единицы */
	private final int turn;
	private final Wheels.Meter meter = new Wheels.Meter();
	private Part part = Part.COME;
	private double least = Double.MAX_VALUE;
	private int seen;
	private Wheels.Car car;
	private Vec3 door, behind;

	private HitchAct(Stage s, Vec3 place, int turn) {
		super(ID, s.level(), s.target());
		this.place = place;
		this.turn = turn;
	}

	static double weight(Stage s) {
		if (!s.night() || Wheels.ridden(s.target()) == null) {
			return 0;
		}
		Ways.Lane lane = Ways.lane(s.target().position(), 3);
		return lane != null && lane.drives() && Roadbook.of(s.level()).hitch(s.level()) < TURNS ? 1.8 : 0;
	}

	static HitchAct plan(Stage s) {
		Roadbook book = Roadbook.of(s.level());
		int turn = Math.min(TURNS, book.hitch(s.level()) + 1);
		Vec3 way = book.heading(s.target());
		// чем дальше, тем лучше: его должны увидеть в свете фар издалека
		for (double far : s.force() ? new double[]{84, 70, 58, 46, 34, 24} : new double[]{100, 88, 76, 64, 52}) {
			Ways.Lane lane = Ways.ahead(s.target().position(), way, far);
			if (lane == null) {
				continue;
			}
			for (int side : new int[]{1, -1}) {
				Vec3 at = Ways.ground(s.level(), turn == TURNS ? lane.axis() : lane.beside(side, turn == 1 ? 1.9 : .3));
				if (at != null && !Ways.edges(s.level(), at, s.force() ? 14 : 34).isEmpty()) {
					return new HitchAct(s, at, turn);
				}
			}
		}
		return null;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	protected boolean shared() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return place;
	}

	@Override
	public List<Vec3> entries() {
		return Ways.edges(level, place, 14);
	}

	int turn() {
		return turn;
	}

	@Override
	protected void run() {
		me.steps(Intruder.Steps.SILENT);
		if (target.isRemoved() || target.level() != level) {
			leave(Intruder.CREEP);
			return;
		}
		meter.tick(target.position());
		double far = target.position().distanceTo(me.position());
		least = Math.min(least, far);
		boolean looks = level.players().stream().anyMatch(p -> !p.isSpectator() && p.isAlive() && Sight.looks(p, me.position().add(0, 2, 0), 40));
		if (looks && ++seen == 6) {
			scared(.15f + .1f * turn);
		}
		switch (part) {
			case COME -> {
				if (arriveSoft(place, Intruder.WALK, 1)) {
					part = Part.STAND;
					next();
				} else if (at > 20 * 15) {
					fail();
				}
			}
			case STAND -> stand(far);
			case DOOR -> door(looks);
			case PASSED -> {
				// смотрит вслед, пока его видно в зеркале
				me.raiseHand(0);
				hold(place);
				me.turnTo(target.position(), 4);
				me.look(target.getEyePosition(), 6);
				if (at > 20 && !Sight.anyoneSees(level, me.position())) {
					again("проехали мимо");
				} else if (at > 20 * 15) {
					again("проехали мимо");
					leave(Intruder.CREEP);
				}
			}
		}
	}

	private void stand(double far) {
		hold(place);
		me.turnTo(target.position(), 12);
		me.look(target.getEyePosition(), 12);
		me.raiseHand(turn == TURNS ? 0 : 2.3f);
		if (turn == TURNS && meter.speed() > .15 && far < 11) {
			// не отошёл до последнего: бросок вбок перед самым капотом
			settled();
			sting(target);
			scared(.5f);
			ends("едва не сбили");
			Roadbook.of(level).hitched(level, turn);
			sound(IntruderSounds.RUSH, me.position(), 1.4f, .8f);
			if (!leapAway(true)) {
				leapAway(false);
			}
			leave(Intruder.RUN);
			return;
		}
		if (far > least + 14 && least < 45) {
			part = Part.PASSED;
			next();
			return;
		}
		if (meter.still() > 16 && far < 28 && at > 20) {
			car = Wheels.ridden(target) != null ? Wheels.ridden(target) : Wheels.near(level, target.position(), 12).stream().findFirst().orElse(null);
			door = car == null ? ground(target.position().add(target.getViewVector(1).multiply(1, 0, 1).normalize().scale(-3))) : Wheels.door(level, car, 1);
			behind = car == null ? door : ground(car.at().subtract(car.forward().scale(car.body().getBbWidth() / 2 + 3)).add(car.right().scale(1.5)));
			me.raiseHand(0);
			part = Part.DOOR;
			next();
			return;
		}
		if (at > STANDS) {
			leave(Intruder.CREEP);
		}
	}

	/** Остановились. Как только на него никто не смотрит, его нет, а следы доходят до двери */
	private void door(boolean looks) {
		if (door == null) {
			door = me.position();
		}
		me.look(target.getEyePosition(), 8);
		if (!looks && !Sight.anyoneSees(level, me.position())) {
			if (me.position().distanceTo(door) > 1.2) {
				Tracks.of(level).lay(level, me.position(), door, Tracks.Shape.BARE, 1.2);
			}
			scared(.35f);
			again("остановились, а его нет");
			return;
		}
		// смотрят - спокойно идёт, как подошёл бы любой попутчик: сперва назад, за машину
		Vec3 to = behind != null && at < 20 * 7 ? behind : door;
		if (arriveSoft(to, Intruder.CREEP * 1.2, 1) && to == door) {
			me.turnTo(target.position(), 8);
			me.bend(.45f);      // заглядывает в окно
			if (at > 20 * 10) {
				sting(target);
				scared(.4f);
				boolean hunts = turn == TURNS && Memory.of(level).phase(level) >= 3 && !Memory.of(level).peaceful(level);
				Roadbook.of(level).hitched(level, TURNS);
				if (hunts) {
					follow(HuntAct.ID);
				} else {
					leave(Intruder.RUN);
				}
			}
		} else if (at > 20 * 25) {
			Roadbook.of(level).hitched(level, turn);
			leave(Intruder.CREEP);
		}
	}

	/** Пропал. До третьего раза окажется впереди снова */
	private void again(String how) {
		ends(how);
		Roadbook.of(level).hitched(level, turn);
		if (turn < TURNS) {
			encore(AGAIN + random.nextInt(20 * 30));
		}
		if (!leaves() && !Sight.anyoneSees(level, me.position())) {
			me.discard();
		}
	}
}
