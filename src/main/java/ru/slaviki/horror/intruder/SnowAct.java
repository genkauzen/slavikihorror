package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.story.yule.SnowmanBlock;

/**
 * Ф2, Снежный: в метель впереди стоит занесённая снегом фигура, видно только лицо и руки. Стоит давно, снег на плечах лежит шапкой.
 * Отвернулись - или стала ближе, или вместо неё куча снега. Подошли вплотную - отряхивается.
 */
public final class SnowAct extends Act {
	public static final String ID = "snow";
	private static final double CLOSEST = 7;
	private final Vec3 first;
	private Vec3 place;
	/** Встал среди снеговиков: метель ему не нужна */
	private final boolean among;
	private int noticed, unseen, moves, shaken;

	SnowAct(Stage s, Vec3 at) {
		super(ID, s.level(), s.target());
		first = place = at;
		among = !SnowmanBlock.near(s.level(), at, 6).isEmpty();
	}

	static double weight(Stage s) {
		if (!s.outside() || s.depth() >= 6) {
			return 0;
		}
		return Storm.force(s.level(), 1) > .6f ? 2.2 : s.light() < .6 && SnowmanBlock.near(s.level(), s.target().position(), 40).size() > 2 ? 1.8 : 0;
	}

	static SnowAct plan(Stage s) {
		if (Storm.force(s.level(), 1) <= .6f) {
			Vec3 at = row(s);
			return at == null ? null : new SnowAct(s, at);
		}
		Vec3 eye = s.target().getEyePosition(), look = s.target().getViewVector(1).multiply(1, 0, 1).normalize();
		// в метель видно шагов на двадцать: дальше этого появиться можно и впереди
		Vec3 at = Stage.spot(s.level(), s.target().position(), 15, 26, p -> !snowy(s, p) || Sight.nearest(s.level(), p) < 14 || Sight.nearest(s.level(), p) < 21 && Sight.anyoneSees(s.level(), p)
				|| !Sight.clear(s.level(), eye, p.add(0, 2.8, 0), 1) ? 0 : 1 + p.subtract(eye).multiply(1, 0, 1).normalize().dot(look) + s.random().nextDouble() * .4);
		return at == null ? null : new SnowAct(s, at);
	}

	/** Рядом со снеговиком, будто его слепили вместе с остальными */
	private static Vec3 row(Stage s) {
		Vec3 eye = s.target().getEyePosition();
		return SnowmanBlock.near(s.level(), s.target().position(), 40).stream().filter(pos -> !pos.closerToCenterThan(s.target().position(), 10))
				.map(pos -> Stage.spot(s.level(), Vec3.atBottomCenterOf(pos), 1.6, 3.2, p -> Sight.anyoneSees(s.level(), p) || Sight.nearest(s.level(), p) < 9 || !s.level().canSeeSky(BlockPos.containing(p))
						|| !Sight.clear(s.level(), eye, p.add(0, 2.8, 0), 1) ? 0 : 1 + s.random().nextDouble()))
				.filter(java.util.Objects::nonNull).findFirst().orElse(null);
	}

	private static boolean snowy(Stage s, Vec3 p) {
		BlockPos pos = BlockPos.containing(p);
		return s.level().canSeeSky(pos) && s.level().getBiome(pos).value().coldEnoughToSnow(pos);
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return first;
	}

	@Override
	public Vec3 entry() {
		return first;
	}

	@Override
	protected void run() {
		if (shaken > 0) {
			awake();
			return;
		}
		me.guise(Intruder.Guise.SNOW);
		me.steps(Intruder.Steps.SILENT);
		hold(place);
		if (at == 1) {
			face();
		}
		// голова опущена, взгляд в снег: пока это просто сугроб странной формы
		me.look(me.position().add(Vec3.directionFromRotation(0, me.getYRot()).scale(1.6)).add(0, 1.2, 0), 30);
		double near = Sight.nearest(level, me.position());
		if (near < 4) {
			shaken = 1;
			return;
		}
		if (!among && Storm.force(level, 1) < .3f && !Sight.anyoneSees(level, me.position())) {
			heap();
			leave(Intruder.CREEP);
			return;
		}
		if (watcher(35) != null && near < 24) {
			unseen = 0;
			if (++noticed == 10) {
				scared(.12f);
			}
			return;
		}
		if (++unseen < 30 || noticed < 14 || Sight.anyoneSees(level, me.position()) && near < 21) {
			if (at > 20 * 120 && unseen > 60) {
				leave(Intruder.CREEP);
			}
			return;
		}
		if (moves >= 2 || near < CLOSEST + 2 || random.nextInt(3) == 0) {
			heap();
			scared(.3f);
			leave(Intruder.RUN);
			return;
		}
		Vec3 eye = target.getEyePosition();
		double now = me.distanceTo(target);
		Vec3 next = Stage.spot(level, me.position().lerp(target.position(), Math.min(.6, 5 / now)), 0, 5, p -> {
			double far = p.distanceTo(target.position());
			return far > now - 2.5 || far < CLOSEST || Sight.nearest(level, p) < CLOSEST || Sight.anyoneSees(level, p) || !level.canSeeSky(BlockPos.containing(p))
					|| !Sight.clear(level, eye, p.add(0, 2.8, 0), 1) ? 0 : 1 + random.nextDouble();
		});
		unseen = 0;
		if (next != null) {
			moves++;
			place = next;
			noticed = 0;
			me.moveTo(next.x, next.y, next.z);
			face();
		}
	}

	/** Снег осыпается весь разом, и под ним он */
	private void awake() {
		hold(place);
		me.look(target.getEyePosition(), shaken < 16 ? 4 : 18);
		if (shaken == 12) {
			me.guise(Intruder.Guise.NONE);
			for (int i = 0; i < 3; i++) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), me.getX(), me.getY() + 1.2 + i, me.getZ(), 70, .45, .5, .45, .08);
			}
			level.sendParticles(ParticleTypes.SNOWFLAKE, me.getX(), me.getY() + 2.6, me.getZ(), 60, .5, 1, .5, .06);
			level.playSound(null, me.blockPosition(), SoundEvents.SNOW_BREAK, SoundSource.HOSTILE, 1.4f, .6f);
			sting(target);
			scared(.5f);
		}
		if (++shaken > 30) {
			if (Memory.of(level).phase(level) > 2 && Sight.nearest(level, me.position()) < 12) {
				follow(HuntAct.ID);
			} else {
				leave(Intruder.RUN);
			}
		}
	}

	/** Здесь он стоял: горка снега и пусто внутри */
	private void heap() {
		BlockPos pos = me.blockPosition();
		var state = level.getBlockState(pos);
		var pile = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 6);
		if ((state.isAir() || state.is(Blocks.SNOW)) && pile.canSurvive(level, pos)) {
			level.setBlock(pos, pile, 3);
		}
	}

	private void face() {
		Vec3 to = target.position().subtract(me.position());
		float yaw = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90;
		me.setYRot(yaw);
		me.setYBodyRot(yaw);
		me.setYHeadRot(yaw);
	}
}
