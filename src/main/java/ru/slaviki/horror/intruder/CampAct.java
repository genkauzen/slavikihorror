package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;

/** Третий у костра: греетесь вдвоём, порыв снега в глаза - и у огня сидит ещё кто-то. Заметили - молча встаёт и уходит. */
public final class CampAct extends Act {
	public static final String ID = "camp";
	private static final int BLINK = 26, SWAP = 12;
	/** Столько его надо видеть, чтобы понять, что он лишний, и столько он встаёт */
	private static final int DOUBT = 24, RISES = 34;
	private static final int SITS = 20 * 25;
	private static final double AROUND = 7;

	private enum Part { COME, BLINK, SIT, RISE }

	private final BlockPos fire;
	private final Vec3 seat;
	/** В треть случаев снег сдуло, а у огня никого: только угли треснули */
	private final boolean nothing;
	private Part part = Part.COME;
	private int noticed;

	private CampAct(Stage s, BlockPos fire, Vec3 seat) {
		super(ID, s.level(), s.target());
		this.fire = fire;
		this.seat = seat;
		nothing = !s.force() && random.nextInt(3) == 0;
	}

	static double weight(Stage s) {
		return s.night() && s.outside() && s.friends(AROUND).size() > 0 && fire(s) != null ? 1.6 : 0;
	}

	private static BlockPos fire(Stage s) {
		return BlockPos.findClosestMatch(s.target().blockPosition(), 5, 2, pos -> CampfireBlock.isLitCampfire(s.level().getBlockState(pos))).orElse(null);
	}

	static CampAct plan(Stage s) {
		BlockPos fire = fire(s);
		if (fire == null || s.friends(AROUND).isEmpty()) {
			return null;
		}
		Vec3 best = null;
		double most = 1.6;
		for (int i = 0; i < 16; i++) {
			double angle = Math.PI * i / 8;
			Vec3 at = new Vec3(fire.getX() + .5 + Math.cos(angle) * 2.3, fire.getY(), fire.getZ() + .5 + Math.sin(angle) * 2.3);
			if (!Sight.standable(s.level(), BlockPos.containing(at))) {
				continue;
			}
			// в самом широком просвете между людьми
			double near = s.level().players().stream().filter(p -> !p.isSpectator()).mapToDouble(p -> p.position().distanceTo(at)).min().orElse(9);
			if (near > most) {
				most = near;
				best = at;
			}
		}
		return best == null ? null : new CampAct(s, fire, best);
	}

	private List<ServerPlayer> around() {
		return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && p.position().closerThan(fire.getCenter(), 14)).toList();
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
		return seat;
	}

	@Override
	protected void run() {
		List<ServerPlayer> people = around();
		if (people.isEmpty() || !CampfireBlock.isLitCampfire(level.getBlockState(fire))) {
			leave(Intruder.CREEP);
			return;
		}
		switch (part) {
			case COME -> {
				me.look(fire.getCenter(), 14);
				// ждёт за светом, ближе его увидели бы раньше времени
				if (me.position().distanceTo(seat) < 17 || sneak(seat, Intruder.WALK, 16, true)) {
					me.getNavigation().stop();
					people.forEach(p -> Veils.show(p, Veils.Kind.SNOW, null, BLINK));
					part = Part.BLINK;
					next();
				} else if (at > 20 * 40) {
					leave(Intruder.CREEP);
				}
			}
			case BLINK -> {
				if (at == SWAP) {
					if (nothing) {
						level.playSound(null, fire, SoundEvents.CAMPFIRE_CRACKLE, net.minecraft.sounds.SoundSource.BLOCKS, 1.6f, .7f);
						scared(.08f);
						leave(Intruder.CREEP);
						return;
					}
					me.moveTo(seat.x, seat.y, seat.z);
					me.turnTo(fire.getCenter(), 360);
					me.stoop(1);
				} else if (at > BLINK) {
					part = Part.SIT;
					next();
				}
			}
			case SIT -> {
				me.bend(1);
				me.turnTo(fire.getCenter(), 30);
				me.look(fire.getCenter().add(0, -.2, 0), 8);
				boolean seen = people.stream().anyMatch(p -> Sight.looks(p, me.position().add(0, .9, 0), 28));
				boolean close = people.stream().anyMatch(p -> p.distanceTo(me) < 1.5);
				noticed = seen ? noticed + 1 : Math.max(0, noticed - 1);
				if (noticed > DOUBT || close) {
					people.stream().filter(p -> Sight.looks(p, me.position().add(0, .9, 0), 50)).forEach(this::sting);
					scared(.55f);
					part = Part.RISE;
					next();
				} else if (at > SITS) {
					leave(Intruder.CREEP);       // так никто и не посчитал, сколько их у костра
				}
			}
			case RISE -> {
				me.bend(Math.max(0, 1 - at / (float) RISES));
				ServerPlayer nearest = people.stream().min((a, b) -> Double.compare(a.distanceToSqr(me), b.distanceToSqr(me))).orElse(target);
				me.look(nearest.getEyePosition(), 6);
				if (at > RISES + 14) {
					leave(Intruder.WALK);
				}
			}
		}
	}

	/** Для тестов: сидит и встаёт */
	boolean sits() {
		return part == Part.SIT;
	}

	boolean rises() {
		return part == Part.RISE;
	}
}
