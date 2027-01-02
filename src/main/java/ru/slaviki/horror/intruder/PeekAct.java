package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Т63: стоит за деревом ещё до того, как туда посмотрят, и ждёт одним глазом. Заметили - убрался за ствол, а за стволом уже никого,
 * и следов на снегу нет. Целиком не показывается никогда.
 */
public final class PeekAct extends Act {
	public static final String ID = "peek";
	/** От середины ствола до него: ближе нос проткнул бы дерево */
	private static final double BEHIND = 1.5;

	/** Голова высунута ровно на один глаз */
	private static final float EYE = .6f;

	/** Столько ждёт, пока его заметят, и за столько тиков успевает убраться целиком */
	private static final int WAITS = 20 * 10, WAITS_MORE = 20 * 5, GONE = 9;

	private enum Stage { HIDE, PEEK, BACK }

	/** Тики сглаживания движения на экране и немного сети */
	private static final int LEAD = 4;

	private Vec3 trunk;
	private final boolean bold;
	private Stage stage = Stage.HIDE;
	private float side = 1;
	private float want = EYE;
	private int wait = 16;
	private int looked;
	private int patience;
	private int times, bare;
	private boolean met;

	private PeekAct(ServerLevel level, ServerPlayer target, Vec3 trunk, boolean bold) {
		super(ID, level, target);
		this.trunk = trunk;
		this.bold = bold;
	}

	/** null - рядом нет подходящих деревьев */
	public static PeekAct plan(ServerLevel level, ServerPlayer target, boolean bold) {
		Vec3 tree = findTrunk(level, target.position(), target.getYRot(), null);
		return tree == null ? null : new PeekAct(level, target, tree, bold);
	}

	/** Одиночный ствол в 9-17 блоках, лучше на краю зрения */
	private static Vec3 findTrunk(ServerLevel level, Vec3 player, float yaw, Vec3 except) {
		Vec3 best = null;
		double score = 0;
		for (int i = 0; i < 260; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2;
			double distance = 9 + level.random.nextDouble() * 8;
			BlockPos column = BlockPos.containing(player.x + Math.cos(angle) * distance, player.y, player.z + Math.sin(angle) * distance);
			if (!ru.slaviki.horror.park.Atlas.live(level, column)) {
				continue;
			}
			BlockPos base = trunkBase(level, column);
			if (base == null || Math.abs(base.getY() - player.y) > 6) {
				continue;
			}
			Vec3 tree = Vec3.atBottomCenterOf(base);
			if (except != null && tree.distanceTo(except) < 3 || !Sight.standable(level, BlockPos.containing(behind(tree, player)))
					|| !shows(level, tree, player, 1) && !shows(level, tree, player, -1) || !hides(level, tree, player)) {
				continue;
			}
			double off = Math.abs(Mth.wrapDegrees(Math.toDegrees(Mth.atan2(tree.z - player.z, tree.x - player.x)) - 90 - yaw));
			double value = (off > 15 && off < 70 ? 2 : off < 110 ? 1 : .4) + level.random.nextDouble() * .6;
			if (value > score) {
				score = value;
				best = tree;
			}
		}
		return best;
	}

	/** Закроет ли ствол его целиком и от цели, и от остальных: двоих, смотрящих с разных сторон, одно дерево не обманет */
	private static boolean hides(ServerLevel level, Vec3 trunk, Vec3 player) {
		Vec3 spot = behind(trunk, player);
		for (ServerPlayer other : level.players()) {
			if (other.isSpectator() || !other.isAlive() || other.position().distanceTo(spot) > 40) {
				continue;
			}
			boolean target = other.position().distanceTo(player) < 1.5;
			// сам ствол вплотную к цели уже проверен замером, здесь важны рельеф и высота: с вышки видно поверх
			if (target ? Sight.clear(level, other.getEyePosition(), spot.add(0, 3.3, 0), 1) || Sight.clear(level, other.getEyePosition(), spot.add(0, 1.6, 0), 1)
					: Sight.figure(level, other.getEyePosition(), spot)) {
				return false;
			}
		}
		return true;
	}

	/** Увидит ли игрок лицо, если он выглянет с этой стороны: голова не должна тонуть в кроне или за соседним деревом */
	private static boolean shows(ServerLevel level, Vec3 trunk, Vec3 player, float side) {
		Vec3 left = left(trunk, player);
		Vec3 face = behind(trunk, player).add(left.scale(side * (.85 + corner(trunk, player)))).add(0, 3.24, 0);
		// не щель между деревьями: открыто рядом с лицом, ниже и над головой, пышная крона свисает на полблока
		for (Vec3 at : new Vec3[]{face, face.add(left.scale(side * .9)), face.add(0, -1, 0), face.add(0, .75, 0)}) {
			if (!level.getBlockState(BlockPos.containing(at)).isAir() || !Sight.clear(level, player.add(0, 1.62, 0), at, 1)) {
				return false;
			}
		}
		return true;
	}

	private static BlockPos trunkBase(ServerLevel level, BlockPos column) {
		// карта высот без листвы упирается в верх ствола, спускаемся по брёвнам
		BlockPos.MutableBlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).mutable().move(0, -1, 0);
		int logs = 0;
		while (level.getBlockState(pos).is(BlockTags.LOGS) && logs < 40) {
			pos.move(0, -1, 0);
			logs++;
		}
		BlockPos base = pos.above();
		if (logs < 4) {
			return null;
		}
		for (int y = 1; y < 4; y++) {
			for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				if (!level.getBlockState(base.above(y).relative(dir)).getCollisionShape(level, base.above(y).relative(dir)).isEmpty()
						&& !level.getBlockState(base.above(y).relative(dir)).is(BlockTags.LEAVES)) {
					return null;        // толстое дерево или стена: из-за такого не выглянуть
				}
			}
		}
		return base;
	}

	private static Vec3 behind(Vec3 trunk, Vec3 player) {
		return behind(trunk, player, BEHIND);
	}

	private static Vec3 behind(Vec3 trunk, Vec3 player, double far) {
		return trunk.add(trunk.subtract(player).multiply(1, 0, 1).normalize().scale(far));
	}

	/** Дерево с угла шире, чем анфас: на столько же дальше нужно высунуться */
	public static double corner(Vec3 trunk, Vec3 player) {
		Vec3 to = trunk.subtract(player).multiply(1, 0, 1).normalize();
		return (Math.abs(to.x) + Math.abs(to.z) - 1) / 2;
	}

	/** Его левая сторона, когда он стоит лицом к игроку */
	public static Vec3 left(Vec3 trunk, Vec3 player) {
		Vec3 away = trunk.subtract(player).multiply(1, 0, 1).normalize();
		return new Vec3(-away.z, 0, away.x);
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return behind(trunk, target.position());
	}

	/** Приходить незачем: он уже там. Место выбрано так, что ствол закрывает его от всех */
	@Override
	public Vec3 entry() {
		return stage();
	}

	@Override
	public void begin(Intruder body) {
		super.begin(body);
		me.steps(Intruder.Steps.SILENT);
		me.traceless = true;
		me.hide(true);
		side = pickSide();
	}

	@Override
	protected void run() {
		Vec3 spot = behind(trunk, anchor());
		if (stage != Stage.BACK && me.distanceTo(target) < 6.5) {
			// идут проверять дерево
			met |= looked > 0;
			to(Stage.BACK, GONE);
		}
		// кто-то зашёл сбоку, и ствол уже не прячет
		bare = stage != Stage.PEEK && seen() ? bare + 1 : 0;
		if (bare > 16) {
			scared(.35f);
			if (!leapAway(true)) {
				leave(Intruder.RUN);
			}
			return;
		}
		switch (stage) {
			case HIDE -> {
				me.peek(side * .01f);
				keepBehind(spot);
				if (at > wait) {
					me.peek(side * want);
					patience = 3 + random.nextInt(6);
					looked = 0;
					to(Stage.PEEK, WAITS + random.nextInt(WAITS_MORE));
				}
			}
			case PEEK -> {
				keepBehind(spot);
				if (at > 14 && watcher(9) != null) {
					looked++;
				} else if (looked == 0 && at == 110 && random.nextInt(3) == 0) {
					sound(IntruderSounds.FAR, me.position(), 2.2f, .95f + random.nextFloat() * .1f);
				}
				if (looked > patience || at > wait) {
					if (looked > patience) {
						met = true;
						scared(want > .8f ? .5f : .3f);
					}
					to(Stage.BACK, GONE);
				}
			}
			case BACK -> {
				me.peek(side * .01f);
				keepBehind(spot);
				if (at > wait) {
					decide();
				}
			}
		}
	}

	/** Видна ли хоть часть его с места кого-то из людей */
	private boolean seen() {
		return level.players().stream().anyMatch(p -> !p.isSpectator() && p.isAlive() && p.distanceToSqr(me) < 48 * 48 && Sight.looks(p, me.position().add(0, 1.6, 0), 60)
				&& Sight.figure(level, p.getEyePosition(), me.position()));
	}

	/** Убрался. Заметили - его уже нет, а если нет - попробует ещё раз из-за другого ствола, тоже заранее */
	private void decide() {
		if (seen()) {
			return;      // на виду не исчезает: bare решит
		}
		if (!met && ++times < 3) {
			Vec3 other = findTrunk(level, target.position(), target.getYRot(), trunk);
			if (other != null && !Sight.anyoneSees(level, behind(other, target.position()))) {
				trunk = other;
				Vec3 there = behind(trunk, target.position());
				me.peek(0);
				me.teleportTo(there.x, there.y, there.z);
				side = pickSide();
				want = bold && random.nextInt(4) == 0 ? 1 : EYE;
				me.face(want == 1 ? .35f : 0, 0);
				looked = 0;
				to(Stage.HIDE, 30 + random.nextInt(50));
				return;
			}
		}
		me.discard();
	}

	/** Игрок обходит дерево - он переступает вокруг ствола и остаётся за ним */
	private void keepBehind(Vec3 spot) {
		me.hide(true);
		Vec3 player = anchor();
		me.turnTo(player, 14);
		me.look(player.add(0, 1.5, 0), 14);
		double out = stage == Stage.PEEK ? corner(trunk, player) * side : 0;
		// человек видит его с опозданием на несколько тиков, поэтому обходит ствол чуть раньше самого человека
		Vec3 soon = player.add(target.getKnownMovement().multiply(1, 0, 1).scale(LEAD));
		Vec3 place = behind(trunk, soon).add(left(trunk, soon).scale(out));
		Vec3 from = me.position().subtract(trunk).multiply(1, 0, 1), to = place.subtract(trunk).multiply(1, 0, 1);
		if (from.normalize().dot(to.normalize()) < .85) {
			// далеко вокруг ствола: по дуге, а не сквозь него
			double turn = Math.signum(from.x * to.z - from.z * to.x) * -.4;
			place = trunk.add(from.normalize().yRot((float) turn).scale(BEHIND));
		}
		me.cling(place, stage == Stage.PEEK && out != 0 && target.getKnownMovement().horizontalDistanceSqr() < .001 ? .05 : .24);
	}

	/** Где игрок относительно ствола. За деревом он подглядывает краем глаза, поэтому сторону знает точно: иначе спина торчала бы наружу. */
	private Vec3 anchor() {
		return target.position();
	}

	private float pickSide() {
		float side = random.nextBoolean() ? 1 : -1;
		return shows(level, trunk, target.position(), side) ? side : -side;
	}

	private void to(Stage stage, int wait) {
		this.stage = stage;
		this.wait = wait;
		next();
	}
}
