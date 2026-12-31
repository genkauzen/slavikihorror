package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.signal.Decoy;

/** Обманка: приходит к стойке в вашей куртке, долго стоит, обнимает. Если вы рядом - поворачивается к вам. Потом рвёт её и уходит. */
public final class DecoyAct extends Act {
	public static final String ID = "decoy";
	private static final int STARES = 70, HUGS = 90, TURNS = 46;
	private static final double WATCHERS = 18;

	/** После стольких обманок он понял: больше не обнимает, а разворачивает её к вашей двери и уходит */
	private static final int LEARNT = 1, AIMS = 70;

	private enum Part { COME, STARE, HUG, TURN, AIM }

	private final ArmorStand stand;
	private final Vec3 place;
	private Part part = Part.COME;
	/** Куда развернёт чучело: ваша дверь, а без дома вы сами */
	private final Vec3 door;

	private DecoyAct(Stage s, ArmorStand stand, Vec3 place) {
		super(ID, s.level(), s.target());
		door = s.house() == null ? s.target().position() : s.house().openings.stream().filter(o -> s.level().getBlockState(o.pos()).getBlock() instanceof net.minecraft.world.level.block.DoorBlock)
				.map(o -> Vec3.atCenterOf(o.pos())).min(java.util.Comparator.comparingDouble(at -> at.distanceToSqr(place))).orElse(s.target().position());
		this.stand = stand;
		this.place = place;
	}

	static DecoyAct plan(Stage s) {
		ArmorStand stand = Decoy.near(s.level(), s.target().position());
		if (stand == null) {
			return null;
		}
		// вплотную, лучше лицом к лицу
		float yaw = stand.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD;
		for (int i = 0; i < 8; i++) {
			double angle = yaw + Math.PI * (i % 2 == 0 ? i / 2 : -(i + 1) / 2) / 4;
			Vec3 at = stand.position().add(-Math.sin(angle) * .95, 0, Math.cos(angle) * .95);
			if (Sight.standable(s.level(), BlockPos.containing(at))) {
				return new DecoyAct(s, stand, at);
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
	protected void run() {
		if (!Decoy.is(stand)) {
			leave(Intruder.WALK);      // убрали из-под носа
			return;
		}
		Vec3 face = stand.position().add(0, 1.6, 0);
		switch (part) {
			case COME -> {
				if (arriveSoft(place, Intruder.WALK, .8)) {
					part = Part.STARE;
					next();
				} else if (at > 20 * 60) {
					fail();
				}
			}
			case STARE -> {
				hold(place);
				me.turnTo(stand.position(), 14);
				me.look(face, 8);
				me.face(0, at > STARES / 2 ? .5f : 0);       // склонил голову: пахнет вами, а не дышит
				if (at > STARES) {
					scared(.25f);
					Memory memory = Memory.of(level);
					part = memory.decoys++ >= LEARNT ? Part.AIM : Part.HUG;
					memory.setDirty();
					next();
				}
			}
			case AIM -> {
				// медленно поворачивает её за плечо. Утром она стоит лицом к вашей двери
				hold(place);
				me.look(face, 6);
				me.raiseHand((float) (stand.getY() + 1.35 - me.getY()));
				Vec3 way = door.subtract(stand.position());
				float want = (float) Math.toDegrees(net.minecraft.util.Mth.atan2(way.z, way.x)) - 90;
				if (at > 14) {
					stand.setYRot(net.minecraft.util.Mth.approachDegrees(stand.getYRot(), want, 4));
					stand.setYBodyRot(stand.getYRot());
				}
				if (at > AIMS) {
					me.raiseHand(0);
					scared(.2f);
					leave(Intruder.CREEP);
				}
			}
			case HUG -> {
				hold(place);
				me.turnTo(stand.position(), 14);
				me.hold(true);
				me.look(face, 4);
				if (at > HUGS) {
					part = Part.TURN;
					next();
				}
			}
			case TURN -> {
				ServerPlayer near = watcher();
				if (near != null && at < TURNS) {
					me.look(near.getEyePosition(), 7);
					if (at == TURNS / 2 && Sight.looks(near, me.eyes(), 40)) {
						sting(near);
						scared(.25f);
					}
					return;
				}
				me.hold(false);
				Decoy.tear(level, stand);
				scared(.2f);
				leave(Intruder.RUN);
			}
		}
	}

	private ServerPlayer watcher() {
		List<ServerPlayer> near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && p.distanceTo(me) < WATCHERS && Sight.clear(level, me.eyes(), p.getEyePosition())).toList();
		return near.stream().min((a, b) -> Double.compare(a.distanceToSqr(me), b.distanceToSqr(me))).orElse(null);
	}

	/** Для тестов */
	boolean hugs() {
		return part == Part.HUG;
	}
}
