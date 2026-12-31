package ru.slaviki.horror.home.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.client.intruder.GrabView;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderInit;

/**
 * Очнулся после того, как его съели. Темно и волокут. Первый взгляд: он склонился над самым лицом и молча смотрит. Второй: он уходит
 * к двери, не оборачиваясь. На третий раз никого, только грязь на полу. Это видение: сервер и другие люди о нём не знают,
 * настоящий Intruder в это время уносит тело в лес.
 */
final class Awake {
	/** Тики сцены: первый взгляд, второй, и глаза открылись насовсем */
	private static final int LAYS = 60, FACE = 70, FACE_ENDS = 112, TURNS = 116, LEAVES = 124, LEAVES_ENDS = 164, OPENS = 180;
	/** Номер, которого сервер не выдаёт */
	private static final int ID = -77001;

	private static Intruder ghost;
	private static Vec3 way = new Vec3(0, 0, 1);
	private static double room;
	/** Куда он идёт сейчас: сначала к двери, потом вдоль стены */
	private static Vec3 course = way;
	private static boolean turned;
	private static final double PACE = .11;
	/** Дверь, в которую он уйдёт, и какой она была до этого; null - двери не видно */
	private static BlockPos door;
	private static BlockState shut;

	private Awake() {
	}

	static boolean ghost(Entity entity) {
		return entity == ghost;
	}

	static float eyes(float t) {
		float all = ease((t - OPENS) / 26);
		return Math.max(all, Math.max(blink(t, FACE, FACE_ENDS, .72f), blink(t, LEAVES, LEAVES_ENDS, .80f)));
	}

	private static float blink(float t, int from, int to, float wide) {
		return wide * ease((t - from) / 9) * (1 - ease((t - to + 7) / 7));
	}

	static float blur(float t) {
		return t < FACE_ENDS ? Mth.lerp(ease((t - FACE) / 24), 11, 1) : t < LEAVES_ENDS ? 4 : 7 * (1 - ease((t - OPENS) / 34));
	}

	static float blood(float t) {
		return .75f * (1 - ease((t - 90) / 130));
	}

	private static float ease(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	static void tick(Minecraft mc, LocalPlayer player, int age) {
		if (age == LAYS) {
			choose(mc.level, player);
			appear(mc.level, player);
		}
		if (age < LAYS) {
			return;
		}
		if (ghost != null && ghost.level() != mc.level) {
			stop();
		}
		if (ghost != null) {
			if (age < TURNS) {
				// лицо медленно клонится набок, и уже перед самой темнотой приоткрывается рот
				ghost.face(age > FACE_ENDS - 14 ? .8f : 0, Mth.clamp((age - FACE - 6) * .03f, 0, .5f));
				GrabView.peer(ID, Mth.lerp(ease((age - FACE) / 40f), .95f, .62f));
			} else if (age == TURNS) {
				GrabView.peer(-1, 0);
				ghost.face(0, 0);
				ghost.stoop(.35f);
				ghost.steps(Intruder.Steps.HEAVY);
				course = way;
				turned = false;
				put(player.position().add(way.scale(Math.min(room * .4, 2.6))), way);
			} else if (age >= LEAVES_ENDS) {
				stop();
			} else {
				open(mc.level);
				leave(mc.level, player);
			}
		}
		Vec3 look = age < TURNS && GrabView.peerFace() != null ? GrabView.peerFace() : player.position().add(way.scale(5)).add(0, age < LEAVES_ENDS ? 1.5 : .9, 0);
		Vec3 to = look.subtract(player.getX(), player.getY() + .35, player.getZ());
		float yaw = (float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90, pitch = (float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance()));
		float fast = age < FACE || age >= FACE_ENDS && age < LEAVES ? 1 : .25f;      // пока темно, голову можно повернуть сразу
		player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * fast);
		player.setXRot(player.getXRot() + (Mth.clamp(pitch, -80, 60) - player.getXRot()) * fast);
	}

	/** Идёт, пока есть куда. За дверью с узким мостком сворачивает за угол, вдоль стены, а в пустоту и сквозь перила не шагает */
	private static void leave(ClientLevel level, LocalPlayer player) {
		Vec3 at = ghost.position(), to = at.add(course.scale(PACE));
		double floor = floor(level, to);
		boolean through = door != null && to.subtract(Vec3.atBottomCenterOf(door)).horizontalDistance() < .8;
		if (through && Double.isNaN(floor)) {
			floor = ghost.getY();       // в самом проёме мешает только распахнутая створка
		}
		boolean clear = !Double.isNaN(floor) && (through || !Double.isNaN(floor(level, at.add(course.scale(.45)))));
		if (door != null && !through && !clear && !turned) {
			turned = true;
			Vec3 left = new Vec3(course.z, 0, -course.x), right = left.reverse();
			course = stretch(level, at, left) >= stretch(level, at, right) ? left : right;
			to = at.add(course.scale(PACE));
			floor = floor(level, to);
			clear = !Double.isNaN(floor);
		}
		boolean goes = clear && (door != null || to.subtract(player.position()).horizontalDistance() < room - .6);
		float yaw = (float) Math.toDegrees(Mth.atan2(course.z, course.x)) - 90;
		yaw = ghost.getYRot() + Mth.wrapDegrees(yaw - ghost.getYRot()) * .4f;
		ghost.lerpTo(goes ? to.x : at.x, goes ? floor : at.y, goes ? to.z : at.z, yaw, 0, 1);
		ghost.setYHeadRot(yaw);
	}

	/** Сколько блоков пола подряд есть в эту сторону, не больше четырёх */
	private static int stretch(ClientLevel level, Vec3 from, Vec3 dir) {
		for (int i = 1; i <= 4; i++) {
			if (Double.isNaN(floor(level, from.add(dir.scale(i))))) {
				return i - 1;
			}
		}
		return 4;
	}

	static void stop() {
		if (ghost != null) {
			GrabView.peer(-1, 0);
			if (ghost.level() instanceof ClientLevel level) {
				level.removeEntity(ID, Entity.RemovalReason.DISCARDED);
				if (shut != null && level.getBlockState(door).is(shut.getBlock())) {
					swing(level, shut);
				}
			}
			shut = null;
			ghost = null;
		}
	}

	/** Куда он уйдёт: к двери, если её видно с пола, иначе туда, где дальше всего до стены */
	private static void choose(ClientLevel level, LocalPlayer player) {
		Vec3 eye = player.position().add(0, .6, 0);
		room = 0;
		door = null;
		for (int i = 0; i < 16; i++) {
			Vec3 dir = Vec3.directionFromRotation(0, i * 22.5f);
			double far = Math.min(free(level, player, eye, dir), free(level, player, eye.add(0, 1.1, 0), dir));
			if (far > room) {
				room = far;
				way = dir;
			}
		}
		double near = 10;
		for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-9, -1, -9), player.blockPosition().offset(9, 1, 9))) {
			var state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) {
				continue;
			}
			Vec3 to = Vec3.atCenterOf(pos).subtract(eye).multiply(1, 0, 1);
			double far = to.length();
			if (far > 1.8 && far < near && free(level, player, eye, to.normalize()) > far - .8) {
				near = far;
				room = far + 2;
				door = pos.immutable();
				way = to.normalize();
			}
		}
	}

	/** Подошёл к закрытой двери - открыл. Только в глазах очнувшегося: настоящую дверь никто не трогает */
	private static void open(ClientLevel level) {
		if (door == null || shut != null || ghost.position().distanceTo(Vec3.atBottomCenterOf(door)) > 1.8) {
			return;
		}
		BlockState now = level.getBlockState(door);
		if (now.getBlock() instanceof DoorBlock && !now.getValue(DoorBlock.OPEN)) {
			shut = now;
			swing(level, now.setValue(DoorBlock.OPEN, true));
		}
	}

	private static void swing(ClientLevel level, BlockState lower) {
		int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		level.setBlock(door, lower, quiet);
		if (level.getBlockState(door.above()).is(lower.getBlock())) {
			level.setBlock(door.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), quiet);
		}
	}

	/** Высота пола под этой точкой, со ступенькой вверх или вниз. NaN - пола нет */
	private static double floor(ClientLevel level, Vec3 at) {
		var hit = level.clip(new ClipContext(at.add(0, 1.05, 0), at.add(0, -1.1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ghost));
		return hit.getType() == HitResult.Type.MISS || hit.isInside() ? Double.NaN : hit.getLocation().y;
	}

	private static double free(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 dir) {
		var hit = level.clip(new ClipContext(from, from.add(dir.scale(9)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS ? 9 : hit.getLocation().distanceTo(from);
	}

	private static void appear(ClientLevel level, LocalPlayer player) {
		stop();
		ghost = IntruderInit.TYPE.create(level);
		if (ghost == null) {
			return;
		}
		ghost.setId(ID);
		ghost.steps(Intruder.Steps.SILENT);
		ghost.stoop(.95f);
		put(player.position().add(way.scale(Mth.clamp(room - .5, 1.1, 1.9))), way.reverse());
		level.addEntity(ghost);
		GrabView.peer(ID, .95f);
	}

	private static void put(Vec3 at, Vec3 facing) {
		float yaw = (float) Math.toDegrees(Mth.atan2(facing.z, facing.x)) - 90;
		ghost.moveTo(at.x, at.y, at.z, yaw, 0);
		ghost.setOldPosAndRot();
		ghost.setYBodyRot(yaw);
		ghost.setYHeadRot(yaw);
		ghost.yBodyRotO = ghost.yHeadRotO = yaw;
	}
}
