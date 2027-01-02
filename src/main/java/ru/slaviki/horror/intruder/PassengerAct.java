package ru.slaviki.horror.intruder;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Пассажир: машину оставили, ушли, а он сел сзади и ждёт. Снаружи видно силуэт в стекле и горку снега у двери, которую он смахнул с сиденья.
 * Посветили - выходит с другой стороны. Сели не глядя - едет с вами молча.
 * Приёмы: знают все, кроме водителя; ненадёжное знакомое.
 */
public final class PassengerAct extends Act {
	public static final String ID = "passenger";
	/** Отойти надо на столько */
	static final double GAP = 20;
	private static final int WAITS = 20 * 60 * 3, RIDES = 20 * 15, BEAM = 7;

	private enum Part { COME, SIT, RIDE }

	private final Wheels.Car car;
	private final Vec3 door;
	private Part part = Part.COME;
	private int lit, noticed;

	private PassengerAct(Stage s, Wheels.Car car, Vec3 door) {
		super(ID, s.level(), s.target());
		this.car = car;
		this.door = door;
	}

	/** В кабине сидит, сложившись под крышу. За водителем снегохода - почти прямо, иначе его голова входит в чужую */
	private float stoop() {
		return car.cab() ? 1 : .55f;
	}

	private static Wheels.Car free(Stage s) {
		Wheels.Car car = Roadbook.of(s.level()).parked(s.level(), s.target(), s.force() ? 12 : GAP, s.force());
		return car != null && car.seats() > 1 ? car : null;
	}

	static double weight(Stage s) {
		return s.night() && Wheels.ridden(s.target()) == null && free(s) != null ? 1.9 : 0;
	}

	static PassengerAct plan(Stage s) {
		Wheels.Car car = free(s);
		Vec3 door = car == null ? null : Wheels.door(s.level(), car, 1);
		return door == null ? null : new PassengerAct(s, car, door);
	}

	@Override
	protected boolean posing() {
		return part != Part.COME;
	}

	@Override
	protected boolean shared() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return door;
	}

	boolean seated() {
		return part != Part.COME;
	}

	@Override
	protected void run() {
		Entity body = car.body();
		if (body.isRemoved()) {
			leave(Intruder.RUN);
			return;
		}
		switch (part) {
			case COME -> {
				if (!body.getPassengers().isEmpty() || Sight.nearest(level, door) < 9) {
					ends("вернулись раньше");
					leave(Intruder.CREEP);
					return;
				}
				if (sneak(door, Intruder.WALK, 1.2, true)) {
					if (Sight.anyoneSees(level, me.position())) {
						hold(me.position());
						if (at > 20 * 40) {
							leave(Intruder.CREEP);
						}
						return;
					}
					Props.brush(level, door);
					if (!me.board(body, car.seat())) {
						fail();
						return;
					}
					scared(.1f);
					part = Part.SIT;
					next();
				} else if (at > 20 * 60) {
					leave(Intruder.CREEP);
				}
			}
			case SIT -> {
				if (gone()) {
					return;
				}
				me.bend(stoop());
				ServerPlayer near = nearest();
				if (near != null && near.distanceTo(body) < 30) {
					me.look(near.getEyePosition(), 3);       // голова медленно поворачивается за тем, кто ходит снаружи
				}
				if (body.getPassengers().stream().anyMatch(Player.class::isInstance)) {
					scared(.2f);
					part = Part.RIDE;
					next();
				} else if (beam()) {
					out("посветили в окно", .4f);
				} else if (at > WAITS) {
					out("не дождался", 0);
				}
			}
			case RIDE -> {
				if (gone()) {
					return;
				}
				me.bend(stoop());
				ServerPlayer driver = body.getPassengers().stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).findFirst().orElse(null);
				if (driver == null) {
					out("вышли, не заметив", .3f);
					return;
				}
				me.look(driver.getEyePosition(), 2);
				if (at % 90 == 60) {
					me.breathe(level);      // пар изо рта за затылком
				}
				boolean looks = level.players().stream().anyMatch(p -> !p.isSpectator() && Sight.looks(p, me.eyes(), 24) && p.distanceTo(me) < 14);
				noticed = looks ? noticed + 1 : Math.max(0, noticed - 1);
				if (noticed > 8) {
					sting(driver);
					me.face(.45f, .2f);
					out("обернулись", .6f);
				} else if (at > RIDES) {
					// довёз себя, куда хотел. Человек узнаёт об этом по хлопнувшей двери
					out("доехал молча", .5f);
				}
			}
		}
	}

	private boolean gone() {
		if (me.getVehicle() == car.body()) {
			return false;
		}
		leave(Intruder.RUN);
		return true;
	}

	private ServerPlayer nearest() {
		return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(me))).orElse(null);
	}

	/** Луч фонарика держат на нём */
	private boolean beam() {
		boolean now = level.players().stream().anyMatch(p -> !p.isSpectator() && Flicker.lit(p) && p.distanceTo(me) < 26 && (Sight.looks(p, me.eyes(), 16) || Sight.looks(p, car.inside(), 16)));
		lit = now ? lit + 1 : 0;
		return lit > BEAM;
	}

	/** Выходит с той стороны, где никого нет */
	private void out(String how, float fear) {
		ends(how);
		scared(fear);
		ServerPlayer near = nearest();
		Vec3 left = Wheels.door(level, car, -1), right = Wheels.door(level, car, 1);
		Vec3 to = left == null ? right : right == null || near == null ? left : near.position().distanceTo(left) > near.position().distanceTo(right) ? left : right;
		stand(to);
		level.playSound(null, me.blockPosition(), IntruderSounds.SEAT, net.minecraft.sounds.SoundSource.HOSTILE, .8f, 1);
		boolean hunts = Memory.of(level).phase(level) >= 3 && Memory.of(level).evening(level) == Evening.HUNT && !Memory.of(level).peaceful(level);
		if (hunts && fear > .4f && near != null && near.distanceTo(me) < 16) {
			prey = near;
			follow(HuntAct.ID);
			return;
		}
		leave(fear > .3f ? Intruder.RUN : Intruder.CREEP);
	}

	private void stand(Vec3 to) {
		if (me.isPassenger()) {
			me.stopRiding();
			if (to != null) {
				me.moveTo(to.x, to.y, to.z, me.getYRot(), 0);
			}
		}
	}

	/** Что бы ни прервало сцену, на сиденье он не остаётся */
	@Override
	protected void leave(double pace) {
		stand(Wheels.door(level, car, -1));
		super.leave(pace);
	}

	@Override
	protected void undo() {
		if (me != null && me.isPassenger()) {
			me.stopRiding();
		}
	}
}
