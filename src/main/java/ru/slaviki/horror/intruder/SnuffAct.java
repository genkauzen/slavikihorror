package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Костёр оставили без присмотра. Приседает, накрывает огонь рукой и ждёт в темноте того, кто придёт разжигать.
 * Пока у костра кто-то есть, не подходит: огонь держит, только когда рядом люди.
 */
public final class SnuffAct extends Act {
	public static final String ID = "snuff";
	/** Ближе этого к огню люди - значит, за ним присматривают */
	private static final double WATCHED = 9;

	private enum Step { GO, WORK, HIDE, WAIT }

	private final BlockPos fire;
	private final Vec3 stand;
	private Step step = Step.GO;
	private Vec3 lair;
	private ServerPlayer prey;

	private SnuffAct(Stage s, BlockPos fire, Vec3 stand) {
		super(ID, s.level(), s.target());
		this.fire = fire;
		this.stand = stand;
	}

	/** Горящий костёр, у которого никого нет. null - такого рядом нет */
	private static BlockPos left(Stage s) {
		return BlockPos.findClosestMatch(s.target().blockPosition(), 26, 8, pos -> CampfireBlock.isLitCampfire(s.level().getBlockState(pos)) && alone(s.level(), pos)).orElse(null);
	}

	private static boolean alone(ServerLevel level, BlockPos pos) {
		return Sight.nearest(level, Vec3.atCenterOf(pos)) > WATCHED;
	}

	static double weight(Stage s) {
		return s.light() < .45f && !s.underground() && left(s) != null ? 1.1 : 0;
	}

	static SnuffAct plan(Stage s) {
		BlockPos fire = left(s);
		if (fire == null) {
			return null;
		}
		for (int i = 0, from = s.random().nextInt(8); i < 8; i++) {
			double angle = Math.PI * (from + i) / 4;
			Vec3 at = new Vec3(fire.getX() + .5 + Math.cos(angle) * 1.9, fire.getY(), fire.getZ() + .5 + Math.sin(angle) * 1.9);
			if (Sight.standable(s.level(), BlockPos.containing(at))) {
				return new SnuffAct(s, fire.immutable(), at);
			}
		}
		return null;
	}

	@Override
	public Vec3 stage() {
		return stand;
	}

	@Override
	public ServerPlayer prey() {
		return prey == null ? super.prey() : prey;
	}

	@Override
	protected void run() {
		Vec3 flame = Vec3.atCenterOf(fire);
		switch (step) {
			case GO -> {
				if (!CampfireBlock.isLitCampfire(level.getBlockState(fire))) {
					fail();
				} else if (cornered(WATCHED - 1)) {
					scared(.25f);
					leave(Intruder.WALK);
				} else if (sneak(stand, me.position().distanceTo(stand) < 12 ? Intruder.CREEP : Intruder.WALK, .9)) {
					to(Step.WORK);
				} else if (at > 20 * 60) {
					fail();
				}
			}
			case WORK -> {
				me.shuffle(stand, .09);
				me.turnTo(flame, 9);
				me.look(flame, 9);
				me.bend(Math.min(1, at / 22f));
				if (at == 18) {
					me.gesture(Gesture.WORK, (float) (flame.y + .1 - me.getY()));
				}
				if (at == 40) {
					BlockState state = level.getBlockState(fire);
					if (!CampfireBlock.isLitCampfire(state)) {
						fail();
						return;
					}
					CampfireBlock.dowse(null, level, fire, state);
					level.setBlock(fire, state.setValue(CampfireBlock.LIT, false), 3);
					level.levelEvent(null, 1009, fire, 0);
					scared(.3f);
				}
				if (at == 58) {
					me.gesture(Gesture.NONE);
				}
				if (at > 70) {
					me.bend(0);
					lair = PowerAct.hidden(level, target.getEyePosition(), flame);
					if (lair == null) {
						leave(Intruder.CREEP);
					} else {
						to(Step.HIDE);
					}
				}
			}
			case HIDE -> {
				if (!comes(flame) && arriveSoft(lair, Intruder.WALK, 1.2)) {
					to(Step.WAIT);
				} else if (at > 400) {
					leave(Intruder.CREEP);
				}
			}
			case WAIT -> {
				hold(lair);
				me.turnTo(flame, 6);
				count(flame);
				if (!comes(flame) && at > 20 * 80) {
					leave(Intruder.CREEP);
				}
			}
		}
	}

	private boolean comes(Vec3 flame) {
		prey = PowerAct.comer(level, me, flame, 7);
		if (prey == null) {
			return false;
		}
		scared(.2f);
		follow(PowerAct.ambush(level));
		return true;
	}

	private void to(Step next) {
		step = next;
		next();
	}
}
