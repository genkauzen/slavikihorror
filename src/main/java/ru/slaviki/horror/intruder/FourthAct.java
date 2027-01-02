package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/**
 * Друг стоит вдалеке у деревьев и смотрит. А он же - рядом с тобой. Идёт вровень с компанией и встаёт, когда встают все.
 * Разглядели - поднимает руку, как поднял бы тот. Близко не подпускает: пойдёшь к нему, и за деревом никого. Ночью стоит ближе: дальше туман, и его не разглядеть.
 */
public final class FourthAct extends Act {
	public static final String ID = "fourth";
	private static final double CLOSE = 7.5;
	private static final int LASTS = 20 * 70, WAVES = 26, ENOUGH = 20 * 5;
	/** Настоящий должен быть на глазах: иначе это просто друг вдалеке */
	private static final double BESIDE = 9;

	private final ServerPlayer friend;
	private final Vec3 spot;
	private Vec3 off;
	private int seen, turned;

	private FourthAct(Stage s, ServerPlayer friend, Vec3 spot) {
		super(ID, s.level(), s.target());
		this.friend = friend;
		this.spot = spot;
		off = spot.subtract(s.target().position());
	}

	private static ServerPlayer friend(Stage s) {
		return s.friends(BESIDE).stream().filter(Party::plays).filter(p -> ru.slaviki.horror.two.Chapter.copies(s.level().getServer(), p.getUUID())).filter(p -> Sight.clear(s.level(), s.target().getEyePosition(), p.getEyePosition())).findFirst().orElse(null);
	}

	static double weight(Stage s) {
		return s.outside() && s.light() < .65f && friend(s) != null ? .9 + .6 * s.person().paranoia : 0;
	}

	static FourthAct plan(Stage s) {
		ServerPlayer friend = friend(s);
		if (friend == null) {
			return null;
		}
		Vec3 eye = s.target().getEyePosition();
		Vec3 at = Stage.spot(s.level(), s.target().position(), s.light() > .35f ? 17 : 12, s.light() > .35f ? 25 : 17, p -> {
			if (Sight.anyoneSees(s.level(), p) || !Sight.clear(s.level(), eye, p.add(0, 1.5, 0), 1) || !Sight.clear(s.level(), eye, p.add(0, .6, 0), 1)) {
				return 0;
			}
			int trees = 0;
			for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				trees += s.level().getBlockState(BlockPos.containing(p.add(side.getStepX() * 2, 1.5, side.getStepZ() * 2))).isAir() ? 0 : 1;
			}
			return 1 + Math.min(2, trees) * .6 + s.random().nextDouble() * .5;
		});
		return at == null ? null : new FourthAct(s, friend, at);
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return spot;
	}

	/** Он уже там: место выбрано так, что туда никто не смотрит */
	@Override
	public Vec3 entry() {
		return spot;
	}

	@Override
	public void begin(Intruder body) {
		super.begin(body);
		me.disguise(friend);
		me.steps(Intruder.Steps.PLAYER);
		me.turnTo(target.position(), 360);
	}

	/** Сколько тиков его разглядывали: для тестов */
	int seen() {
		return seen;
	}

	@Override
	protected void run() {
		boolean watched = Sight.anyoneSees(level, me.position());
		if (at > LASTS || cornered(CLOSE) || seen > ENOUGH || friend.isRemoved() || friend.distanceTo(target) > BESIDE * 2) {
			if (seen > 0 && cornered(CLOSE)) {
				scared(.2f);
			}
			leave(DoubleAct.PACE);
			return;
		}
		if (seen > WAVES && !watched && ++turned > 10) {
			ends("отвернулись");
			me.discard();
			return;
		}
		Vec3 goal = ground(target.position().add(off));
		boolean walks = target.getKnownMovement().horizontalDistanceSqr() > .0025;
		if (walks && goal != null && me.position().distanceTo(goal) > 2.5) {
			if (at % 10 == 0) {
				me.go(goal, DoubleAct.PACE);
			}
			me.look(null, 10);
		} else {
			if (!walks) {
				me.getNavigation().stop();
				off = me.position().subtract(target.position());
			}
			me.turnTo(target.position(), 8);
			me.look(target.getEyePosition(), 8);
		}
		if (watched && Sight.looks(target, me.position().add(0, 1.4, 0), 14)) {
			turned = 0;
			if (++seen == WAVES) {
				me.swing(InteractionHand.MAIN_HAND);
				scared(.35f);
			} else if (seen == WAVES + 12) {
				me.swing(InteractionHand.MAIN_HAND);
			}
		}
	}
}
