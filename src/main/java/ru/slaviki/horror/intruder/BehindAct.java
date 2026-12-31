package ru.slaviki.horror.intruder;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Т69: друг оборачивается, а за твоей спиной кто-то стоит. Обернёшься и ты - схватит. */
public final class BehindAct extends Act {
	public static final String ID = "behind";
	private final ServerPlayer witness;
	private boolean there;
	private int seen, spotted;

	private BehindAct(Stage s, ServerPlayer witness) {
		super(ID, s.level(), s.target());
		this.witness = witness;
	}

	static BehindAct plan(Stage s) {
		if (s.friends(9).isEmpty()) {
			return null;
		}
		ServerPlayer friend = s.friends(9).getFirst();
		Vec3 back = back(s.target());
		return Sight.standable(s.level(), net.minecraft.core.BlockPos.containing(back)) && !Sight.anyoneSees(s.level(), back) ? new BehindAct(s, friend) : null;
	}

	private static Vec3 back(ServerPlayer player) {
		return player.position().subtract(Vec3.directionFromRotation(0, player.getYHeadRot()).scale(1.9));
	}

	@Override
	protected boolean posing() {
		return there;
	}

	@Override
	public Vec3 stage() {
		// сначала подходит на 12 блоков со спины
		return target.position().subtract(Vec3.directionFromRotation(0, target.getYHeadRot()).scale(11));
	}

	@Override
	protected void run() {
		Vec3 back = back(target);
		me.look(target.getEyePosition(), 16);
		if (!witness.isAlive() || witness.isRemoved() || witness.isSpectator() || witness.level() != level || witness.distanceToSqr(target) > 14 * 14) {
			leave(Intruder.CREEP);
			return;
		}
		boolean victim = Sight.looks(target, me.eyes(), 55);
		boolean friend = Sight.looks(witness, me.eyes(), 42);
		if (!there) {
			// подходит, только пока оба смотрят не сюда
			if (victim || friend) {
				me.getNavigation().stop();
				if (++spotted > 18 || me.distanceTo(target) < 9 || at > 20 * 40) {
					scared(.2f);
					leave(Intruder.RUN);
				}
				return;
			}
			spotted = 0;
			if (at % 4 == 0) {
				me.go(back, me.distanceTo(target) > 7 ? Intruder.WALK : Intruder.CREEP * 1.15);
			}
			if (me.position().distanceTo(back) < 1) {
				there = true;
				sound(random.nextInt(3) == 0 ? IntruderSounds.BEHIND_RUN : IntruderSounds.BEHIND_STEP, me.position(), 1, 1);
				me.getNavigation().stop();
				next();
			} else if (at > 20 * 40) {
				leave(Intruder.CREEP);
			}
			return;
		}
		// стоит вплотную, наклонился над плечом и двигается вместе с человеком
		me.turnTo(target.position(), 20);
		if (Sight.standable(level, net.minecraft.core.BlockPos.containing(back))) {
			me.shuffle(back, .2);      // человек встал спиной к стене или обрыву: он туда не лезет
		}
		me.bend(.42f);
		me.face(friend ? .5f : .1f, .25f);
		if (friend) {
			seen++;
		}
		if (victim) {
			scared(.8f);
			if (Memory.of(level).phase(level) > 1 || seen > 0) {
				grab(target);
			} else {
				sting(target);
				leave(Intruder.RUN);
			}
		} else if (seen > 45 || at > 20 * 14) {
			if (seen > 0) {
				scared(.5f);
			}
			leave(Intruder.RUN);
		}
	}
}
