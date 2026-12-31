package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.drist.cam.api.DristCamServer;

/**
 * Т64: сидит в кроне над дорогой и падает рядом. Низкий удар, потом тишина - или погоня.
 * Или стряхивает снег перед человеком и, пока тот смотрит на снег, спрыгивает ему за спину.
 */
public final class DropAct extends Act {
	public static final String ID = "drop";
	private final Vec3 foot;
	private final Vec3 perch;
	private int stage;
	/** Отвлечёт снегом и окажется за спиной, а не упадёт рядом */
	private final boolean behind;

	private DropAct(Stage s, Vec3 foot, Vec3 perch) {
		super(ID, s.level(), s.target());
		this.foot = foot;
		this.perch = perch;
		behind = random.nextBoolean();
	}

	/** Уже в кроне: для тестов и съёмки */
	DropAct(ServerLevel level, ServerPlayer target, Vec3 perch, boolean behind) {
		super(ID, level, target);
		foot = this.perch = perch;
		this.behind = behind;
		stage = 2;
	}

	static DropAct plan(Stage s) {
		// дерево там, куда человек идёт
		Vec3 ahead = s.target().position().add(s.person().heading(s.target()).scale(20));
		Vec3 foot = Stage.spot(s.level(), ahead, 0, 12, p -> {
			BlockPos feet = BlockPos.containing(p);
			for (int up = 4; up < 10; up++) {
				if (s.level().getBlockState(feet.above(up)).is(BlockTags.LEAVES) && s.level().getBlockState(feet.above(up + 1)).is(BlockTags.LEAVES)) {
					return Sight.anyoneSees(s.level(), p) ? 0 : 2 - p.distanceTo(ahead) * .1 + 1;
				}
			}
			return 0;
		});
		if (foot == null) {
			return null;
		}
		BlockPos up = BlockPos.containing(foot).above(4);
		while (!s.level().getBlockState(up).is(BlockTags.LEAVES) || !s.level().getBlockState(up.above()).is(BlockTags.LEAVES)) {
			up = up.above();
		}
		return new DropAct(s, foot, Vec3.atBottomCenterOf(up));
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return foot;
	}

	@Override
	protected void run() {
		switch (stage) {
			case 0 -> {
				if (arrive(foot, Intruder.WALK, 1)) {
					stage = 1;
					next();
				}
			}
			case 1 -> {
				if (me.climb(perch)) {
					stage = 2;
					next();
				} else if (at > 160) {
					fail();
				}
			}
			case 2 -> {
				me.perch(true);
				me.bend(1);
				me.look(target.getEyePosition(), 6);
				if (behind && me.position().subtract(target.position()).horizontalDistance() < 6 && canopy(level, target.position()) && target.getY() < me.getY() - 2) {
					stage = 5;
					next();
					return;
				}
				double aside = me.position().subtract(target.position()).horizontalDistance();
				if (!level.getBlockState(BlockPos.containing(perch)).is(BlockTags.LEAVES) || aside < 3.4 && target.getY() < me.getY() - 2 || watcher(7) != null && aside < 9) {
					me.perch(false);
					stage = 3;
					next();
				} else if (at > 20 * 60 || at > 20 * 20 && aside > 30) {
					// не дождался. Ушёл далеко - слезает молча, ещё рядом - с ветки падает снег, а потом кто-то идёт следом
					me.perch(false);
					if (aside > 30) {
						leave(Intruder.CREEP);
					} else {
						shed(me.position());
						scared(.15f);
						follow(FollowAct.ID);
					}
				}
			}
			case 3 -> {
				if (me.onGround() && at > 2) {
					me.slam(2);
					DristCamServer.shake(level, me.position(), .9f, 14, .7f);
					scared(.7f);
					stage = 4;
					next();
				} else if (at > 60) {
					leave(Intruder.RUN);      // упал в воду или паутину
				}
			}
			case 5 -> {
				me.look(target.getEyePosition(), 6);
				if (at == 1) {
					// снег сыплется перед лицом: смотрят на него, а не назад
					shed(target.getEyePosition().add(target.getViewVector(1).multiply(1, 0, 1).normalize().scale(2)));
				}
				Vec3 back = at < 14 ? null : back(level, target, me.position());
				if (back != null) {
					me.perch(false);
					me.leap(back);
					stage = 3;
					next();
				} else if (at > 50) {
					me.perch(false);      // за спиной тесно или обернулся: просто падает
					stage = 3;
					next();
				}
			}
			default -> {
				me.bend(Math.max(0, 1 - at * .05f));
				me.look(target.getEyePosition(), 30);
				me.face(.8f, 0);
				if (at == 12) {
					if (random.nextInt(3) != 0) {
						follow(HuntAct.ID);
					} else {
						leave(Intruder.RUN);
					}
				}
			}
		}
	}

	/** Снег с ветки: сыплется и глухо шлёпает */
	private void shed(Vec3 at) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), at.x, at.y + 2.2, at.z, 90, .5, .7, .5, .02);
		level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y + 1.6, at.z, 40, .6, .9, .6, .01);
		level.playSound(null, at.x, at.y - 1.4, at.z, SoundEvents.SNOW_BREAK, SoundSource.BLOCKS, 1.4f, .6f);
	}

	private static boolean branch(BlockState state) {
		return state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS);
	}

	private static boolean canopy(Level level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at);
		for (int up = 4; up < 9; up++) {
			if (branch(level.getBlockState(pos.above(up)))) {
				return true;
			}
		}
		return false;
	}

	/** Место за спиной, куда можно спрыгнуть с ветки: пол ровный, дуга свободна, и ни один человек туда не смотрит */
	static Vec3 back(ServerLevel level, ServerPlayer target, Vec3 from) {
		Vec3 view = target.getViewVector(1).multiply(1, 0, 1).normalize();
		for (double far : new double[]{2.4, 3, 1.9}) {
			for (int turn = 0; turn < 5; turn++) {
				Vec3 at = target.position().subtract(view.yRot((turn + 1) / 2 * (turn % 2 == 0 ? .4f : -.4f)).scale(far));
				BlockPos feet = BlockPos.containing(at);
				for (int down = 0; down < 3 && !Sight.standable(level, feet); down++) {
					feet = down == 0 ? feet.above() : feet.below();
				}
				Vec3 spot = new Vec3(at.x, feet.getY(), at.z);
				if (Sight.standable(level, feet) && Math.abs(spot.y - target.getY()) < 1.6 && !Sight.anyoneSees(level, spot) && Intruder.clearArc(level, from, spot)) {
					return spot;
				}
			}
		}
		return null;
	}
}
