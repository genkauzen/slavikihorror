package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.story.yule.Feast;
import ru.slaviki.horror.story.yule.TreeBlock;
import ru.slaviki.horror.story.yule.Yule;
import ru.slaviki.horror.track.Tracks;

/**
 * Ф3, Дед Мороз: один раз, в ночь на 31-е или на 1-е. У вашей ёлки кто-то в красной шубе и шапке, спиной к вам, поправляет игрушки. Мешок шевелится.
 * Подошли - шуба не двигается, а голова поворачивается назад целиком. Гирлянда гаснет, у ёлки остаётся свёрток без бирки.
 * С 12-го дня в снегопад, метель или туман изредка стоит вдали у елей; отвернулись или зашли за стволы - осыпался сугробом, не трогая встречу на 31-е.
 */
public final class SantaAct extends Act {
	public static final String ID = "santa";
	private static final int FROM = 30, GLIMPSE_FROM = 12;
	private final BlockPos tree;
	private final Vec3 place;
	private final boolean glimpse;
	private int noticed, turned, spotted, away;
	private boolean recorded;

	SantaAct(Stage s, BlockPos tree, Vec3 at) {
		this(s, tree, at, false);
	}

	SantaAct(Stage s, BlockPos tree, Vec3 at, boolean glimpse) {
		super(ID, s.level(), s.target());
		this.tree = tree;
		place = at;
		this.glimpse = glimpse;
	}

	private static boolean climaxReady(Stage s) {
		return Night.day(s.level().getDayTime()) >= FROM && s.night() && !Yule.of(s.level().getServer()).met() && tree(s) != null;
	}

	private static boolean glimpseReady(Stage s) {
		return !climaxReady(s) && s.outside() && s.night() && Night.day(s.level().getDayTime()) >= GLIMPSE_FROM
				&& Storm.snowyOrFoggy(s.level(), s.target().blockPosition().above())
				&& Feast.of(s.level().getServer()).echo.canGlimpse(s.level());
	}

	static double weight(Stage s) {
		if (climaxReady(s)) {
			return 9;
		}
		return glimpseReady(s) && pineSpot(s) != null ? .65 : 0;
	}

	private static BlockPos tree(Stage s) {
		return TreeBlock.near(s.level(), s.target().blockPosition(), 36);
	}

	private static Vec3 pineSpot(Stage s) {
		ServerLevel level = s.level();
		Vec3 eye = s.target().getEyePosition();
		return Stage.spot(level, s.target().position(), 22, 38, p -> {
			BlockPos feet = BlockPos.containing(p);
			if (Sight.anyoneSees(level, p) || Sight.nearest(level, p) < 20 || !level.canSeeSky(feet) || !besidePine(level, feet)
					|| !level.noCollision(new AABB(p.x - .5, p.y + .1, p.z - .5, p.x + .5, p.y + 3.9, p.z + .5))
					|| !Sight.clear(level, eye, p.add(0, 2.4, 0), 1)) {
				return 0;
			}
			return 1 + s.random().nextDouble() * .5;
		});
	}

	private static boolean besidePine(ServerLevel level, BlockPos pos) {
		for (BlockPos near : BlockPos.betweenClosed(pos.offset(-3, 0, -3), pos.offset(3, 2, 3))) {
			var state = level.getBlockState(near);
			if (state.is(Blocks.SPRUCE_LOG) || state.is(Blocks.SPRUCE_LEAVES)) {
				return true;
			}
		}
		return false;
	}

	static SantaAct plan(Stage s) {
		if (climaxReady(s)) {
			BlockPos tree = tree(s);
			if (tree == null) {
				return null;
			}
			Vec3 middle = Vec3.atBottomCenterOf(tree), eye = s.target().getEyePosition();
			// между ёлкой и человеком: видна спина и мешок
			Vec3 side = eye.subtract(middle).multiply(1, 0, 1).normalize();
			Vec3 at = Stage.spot(s.level(), middle, 1.5, 3, p -> Sight.anyoneSees(s.level(), p) || Sight.nearest(s.level(), p) < 9 || Math.abs(p.y - middle.y) > 1.1
					|| !s.level().noCollision(new AABB(p.x - .5, p.y + .1, p.z - .5, p.x + .5, p.y + 3.9, p.z + .5)) ? 0 : 1.2 + p.subtract(middle).multiply(1, 0, 1).normalize().dot(side));
			return at == null ? null : new SantaAct(s, tree, at, false);
		}
		if (glimpseReady(s)) {
			Vec3 at = pineSpot(s);
			return at == null ? null : new SantaAct(s, null, at, true);
		}
		return null;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return place;
	}

	@Override
	public Vec3 entry() {
		return place;
	}

	@Override
	protected void run() {
		if (glimpse) {
			runGlimpse();
			return;
		}
		me.steps(Intruder.Steps.SILENT);
		hold(place);
		if (turned > 0) {
			// тело как стояло, так и стоит
			me.look(target.getEyePosition(), turned < 26 ? 4.5f : 20);
			me.face(turned > 26 ? .6f : 0, turned > 14 ? .25f : 0);
			if (turned == 26) {
				sting(target);
				scared(.6f);
				Towers towers = Towers.of(level);
				Towers.Tower tower = towers.near(tree, 48);
				if (tower != null && tower.alive()) {
					towers.blow(level, tower);
				}
			}
			if (++turned > 44) {
				Yule.leave(level, tree, true);
				leave(Intruder.RUN);
			}
			return;
		}
		me.guise(Intruder.Guise.SANTA);
		me.turnTo(tree.getCenter(), at < 3 ? 180 : 6);
		me.look(tree.getCenter().add(0, .4 + .5 * Math.sin(at * .05), 0), 4);
		// рука тянется к ветке, вешает и опускается
		int work = at % 90;
		me.raiseHand(work < 50 ? Math.min(1, work / 12f) : Math.max(0, 1 - (work - 50) / 12f));
		if (watcher(35) != null && ++noticed == 12) {
			Yule.of(level.getServer()).meet(true);
			scared(.1f);
		}
		if (Sight.nearest(level, me.position()) < 4.2) {
			me.raiseHand(0);
			turned = 1;
		} else if (at > 20 * 100 && !Sight.anyoneSees(level, me.position())) {
			// никто не подошёл: гость ушёл, а подарок остался
			Yule.of(level.getServer()).meet(true);
			Yule.leave(level, tree, true);
			leave(Intruder.CREEP);
		}
	}

	private void runGlimpse() {
		me.guise(Intruder.Guise.SANTA);
		me.steps(Intruder.Steps.SILENT);
		hold(place);
		if (!recorded) {
			recorded = true;
			Feast.of(level.getServer()).echo.recordGlimpse(level);
			me.turnTo(target.position(), 180);
			me.look(target.getEyePosition(), 180);
		}
		double near = Sight.nearest(level, me.position());
		boolean seen = Sight.anyoneSees(level, me.position());
		if (watcher(30) != null && near < 44) {
			spotted++;
			away = 0;
		} else if (!seen) {
			away++;
		}
		if (!seen && (spotted >= 8 && away >= 20 || near < 14 || at > 20 * 75) || near < 4.5) {
			collapse();
		}
	}

	/** Бесшумно осыпается сугробом, оставив один босой след. Встречу на 31-е не засчитывает. */
	private void collapse() {
		BlockPos pos = me.blockPosition();
		var state = level.getBlockState(pos);
		var pile = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 6);
		if ((state.isAir() || state.is(Blocks.SNOW)) && pile.canSurvive(level, pos)) {
			level.setBlock(pos, pile, 3);
		}
		Vec3 from = Vec3.atBottomCenterOf(pos);
		Vec3 dir = me.position().subtract(target.position()).multiply(1, 0, 1);
		dir = dir.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : dir.normalize();
		Tracks.of(level).lay(level, from, from.add(dir.scale(.4)), Tracks.Shape.BARE, 1.0);
		level.sendParticles(ParticleTypes.SNOWFLAKE, me.getX(), me.getY() + 1.2, me.getZ(), 24, .35, .7, .35, .02);
		me.discard();
	}
}
