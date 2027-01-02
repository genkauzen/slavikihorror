package ru.slaviki.horror.intruder;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.night.Night;

/** Редкое событие на камере: зомби с опущенными руками замирает, смотрит прямо в объектив и срывается к двери или люку */
public final class UncannyCam {
	private static final int MIN_WATCH_TICKS = 80;
	private static final int CHECK_INTERVAL = 80;
	private static final float TRIGGER_CHANCE = .10f;
	private static final double HIJACK_RADIUS = 24.0;
	private static final int VEIL_TICKS = 400;
	private static final int RUSH_MAX_TICKS = 240;
	private static final int RUSH_VANISH_TICKS = 220;
	private static final double RUSH_SPEED = 1.35;
	private static final String TAG = "slaviki_uncanny";

	private enum Phase {
		STARE,
		RUSH,
		CLIMAX
	}

	private static final class Active {
		final ResourceKey<Level> dimension;
		final UUID zombieId;
		final UUID viewerId;
		final BlockPos camPos;
		final boolean spawned;
		final boolean knockBranch;
		final int stareTicks;
		final BlockPos doorPos;
		final Vec3 goal;
		Phase phase = Phase.STARE;
		int phaseTicks;
		int totalTicks;

		Active(ServerLevel level, Zombie zombie, ServerPlayer viewer, BlockPos camPos, boolean spawned,
				boolean knockBranch, int stareTicks, BlockPos doorPos, Vec3 goal) {
			this.dimension = level.dimension();
			this.zombieId = zombie.getUUID();
			this.viewerId = viewer.getUUID();
			this.camPos = camPos.immutable();
			this.spawned = spawned;
			this.knockBranch = knockBranch;
			this.stareTicks = stareTicks;
			this.doorPos = doorPos == null ? null : doorPos.immutable();
			this.goal = goal;
		}
	}

	private static long lastDay = -1;
	private static Active active;

	private UncannyCam() {
	}

	public static boolean active() {
		return active != null;
	}

	/** Проверка случайного срабатывания из Watch.watchTick */
	public static void watch(ServerLevel level, ServerPlayer viewer, BlockPos camPos, int watchAge) {
		if (active != null || watchAge < MIN_WATCH_TICKS || watchAge % CHECK_INTERVAL != 0) {
			return;
		}
		if (Night.daylight(level.getDayTime()) >= .35f) {
			return;
		}
		long day = Night.day(level.getDayTime());
		if (lastDay >= 0 && day - lastDay < 2) {
			return;
		}
		if (level.random.nextFloat() >= TRIGGER_CHANCE) {
			return;
		}
		if (start(level, viewer, camPos, false)) {
			lastDay = day;
		}
	}

	/** Ручной запуск для проверки и съёмки (/intruder uncanny) */
	public static boolean trigger(ServerPlayer viewer, BlockPos camPos) {
		ServerLevel level = viewer.serverLevel();
		BlockPos origin = camPos != null ? camPos : viewer.blockPosition().above();
		if (active != null) {
			finish(level.getServer());
		}
		boolean ok = start(level, viewer, origin, true);
		if (ok) {
			lastDay = Night.day(level.getDayTime());
		}
		return ok;
	}

	private static boolean start(ServerLevel level, ServerPlayer viewer, BlockPos camPos, boolean forced) {
		Zombie zombie = findZombie(level, camPos);
		boolean spawned = false;
		if (zombie == null) {
			if (!forced && level.random.nextFloat() >= .35f) {
				return false;
			}
			zombie = spawnOutOfFrame(level, camPos, forced);
			if (zombie == null) {
				return false;
			}
			spawned = true;
		}
		zombie.setTarget(null);
		zombie.setAggressive(false);
		zombie.getNavigation().stop();
		Veils.uncanny(level, zombie, VEIL_TICKS);

		Vec3 lens = cameraLens(level, camPos, viewer);
		lockLook(zombie, lens);
		level.playSound(null, camPos, SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, .45f, .62f);
		level.playSound(null, camPos, Things.STATIC, SoundSource.HOSTILE, .25f, .7f);

		BlockPos doorPos = findDoorOrHatch(level, camPos);
		Vec3 goal = findRushGoal(level, camPos, doorPos);
		int stareTicks = 25 + level.random.nextInt(16);
		boolean knockBranch = level.random.nextBoolean();
		active = new Active(level, zombie, viewer, camPos, spawned, knockBranch, stareTicks, doorPos, goal);
		return true;
	}

	/** Продвижение активной сцены каждый серверный тик (даже если игрок уже закрыл планшет) */
	public static void tickActive(MinecraftServer server) {
		Active run = active;
		if (run == null) {
			return;
		}
		ServerLevel level = server.getLevel(run.dimension);
		if (level == null || !(level.getEntity(run.zombieId) instanceof Zombie zombie) || !zombie.isAlive()) {
			active = null;
			return;
		}
		run.totalTicks++;
		run.phaseTicks++;
		zombie.setTarget(null);
		zombie.setAggressive(false);
		if (run.totalTicks % 120 == 0) {
			Veils.uncanny(level, zombie, VEIL_TICKS);
		}

		ServerPlayer viewer = server.getPlayerList().getPlayer(run.viewerId);
		Vec3 lens = cameraLens(level, run.camPos, viewer);
		switch (run.phase) {
			case STARE -> {
				zombie.getNavigation().stop();
				lockLook(zombie, lens);
				if (run.phaseTicks >= run.stareTicks) {
					run.phase = Phase.RUSH;
					run.phaseTicks = 0;
				}
			}
			case RUSH -> {
				if (run.phaseTicks <= 6) {
					lockLook(zombie, lens);
				}
				if (run.phaseTicks == 1 || run.phaseTicks % 20 == 0 && !zombie.getNavigation().isInProgress()) {
					zombie.getNavigation().moveTo(run.goal.x, run.goal.y, run.goal.z, RUSH_SPEED);
				}
				double nearTarget = zombie.position().distanceTo(run.goal);
				boolean reached = run.doorPos != null ? nearTarget < 2.6 : nearTarget < 2.2;
				int limit = run.knockBranch ? RUSH_MAX_TICKS : RUSH_VANISH_TICKS;
				if (reached || run.phaseTicks >= limit) {
					zombie.getNavigation().stop();
					run.phase = Phase.CLIMAX;
					run.phaseTicks = 0;
				}
			}
			case CLIMAX -> tickClimax(level, zombie, run);
		}
	}

	private static void tickClimax(ServerLevel level, Zombie zombie, Active run) {
		BlockPos soundPos = run.doorPos != null ? run.doorPos : run.camPos;
		if (!run.knockBranch) {
			if (!Watch.films(level, zombie.position()) || run.phaseTicks >= 40) {
				boolean hatch = run.doorPos != null && level.getBlockState(run.doorPos).getBlock() instanceof HatchBlock;
				level.playSound(null, soundPos, hatch ? HomeInit.CREAK : SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.HOSTILE, .4f, .65f);
				discard(level, zombie);
			}
			return;
		}
		if (run.phaseTicks == 1) {
			level.playSound(null, soundPos, IntruderSounds.KNOCK_WOOD, SoundSource.HOSTILE, .7f, .65f);
			Noise.make(level, Vec3.atCenterOf(soundPos), null, 18);
		} else if (run.phaseTicks == 19) {
			level.playSound(null, soundPos, IntruderSounds.KNOCK_WOOD, SoundSource.HOSTILE, .7f, .65f);
		} else if (run.phaseTicks >= 25 && (!Watch.films(level, zombie.position()) || run.phaseTicks >= 100)) {
			discard(level, zombie);
		}
	}

	public static void clear() {
		active = null;
		lastDay = -1;
	}

	private static void finish(MinecraftServer server) {
		Active run = active;
		active = null;
		if (run == null) {
			return;
		}
		ServerLevel level = server.getLevel(run.dimension);
		if (level != null && level.getEntity(run.zombieId) instanceof Zombie zombie) {
			Veils.forget(level, zombie);
			if (run.spawned || zombie.getTags().contains(TAG)) {
				zombie.discard();
			}
		}
	}

	private static void discard(ServerLevel level, Zombie zombie) {
		active = null;
		Veils.forget(level, zombie);
		zombie.discard();
	}

	private static Zombie findZombie(ServerLevel level, BlockPos camPos) {
		Vec3 center = camPos.getCenter();
		List<Zombie> candidates = level.getEntitiesOfClass(Zombie.class, new AABB(center, center).inflate(HIJACK_RADIUS),
				z -> z.isAlive() && !z.hasCustomName() && !z.isPassenger() && !z.isVehicle());
		candidates.sort(Comparator.comparingDouble(z -> z.distanceToSqr(center)));
		return candidates.isEmpty() ? null : candidates.getFirst();
	}

	private static Zombie spawnOutOfFrame(ServerLevel level, BlockPos camPos, boolean forced) {
		Vec3 spot = pickSpawnSpot(level, camPos, forced);
		if (spot == null) {
			return null;
		}
		Zombie zombie = EntityType.ZOMBIE.create(level);
		if (zombie == null) {
			return null;
		}
		zombie.moveTo(spot.x, spot.y, spot.z, 0, 0);
		zombie.addTag(TAG);
		zombie.setCanPickUpLoot(false);
		zombie.setBaby(false);
		if (!level.addFreshEntity(zombie)) {
			return null;
		}
		return zombie;
	}

	private static Vec3 pickSpawnSpot(ServerLevel level, BlockPos camPos, boolean forced) {
		Vec3 fallback = null;
		int attempts = forced ? 48 : 28;
		int minRadius = forced ? 6 : 10;
		int maxRadius = forced ? 22 : 22;
		for (int i = 0; i < attempts; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2;
			double dist = minRadius + level.random.nextDouble() * (maxRadius - minRadius);
			BlockPos column = BlockPos.containing(camPos.getX() + .5 + Math.cos(angle) * dist, camPos.getY(), camPos.getZ() + .5 + Math.sin(angle) * dist);
			if (!ru.slaviki.horror.park.Atlas.live(level, column)) {
				continue;
			}
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!Sight.standable(level, feet)) {
				feet = null;
				for (int dy = 0; dy >= -8; dy--) {
					BlockPos probe = column.above(dy);
					if (Sight.standable(level, probe)) {
						feet = probe;
						break;
					}
				}
			}
			if (feet == null) {
				continue;
			}
			Vec3 pos = Vec3.atBottomCenterOf(feet);
			if (!Watch.films(level, pos) && !Sight.anyoneSees(level, pos)) {
				return pos;
			}
			if (forced && fallback == null && !Watch.films(level, pos)) {
				fallback = pos;
			}
		}
		return fallback;
	}

	private static BlockPos findDoorOrHatch(ServerLevel level, BlockPos camPos) {
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dy = -10; dy <= 4; dy++) {
			for (int dz = -14; dz <= 14; dz++) {
				for (int dx = -14; dx <= 14; dx++) {
					cursor.setWithOffset(camPos, dx, dy, dz);
					if (!ru.slaviki.horror.park.Atlas.live(level, cursor)) {
						continue;
					}
					BlockState state = level.getBlockState(cursor);
					boolean hatch = state.getBlock() instanceof HatchBlock && !state.getValue(HatchBlock.OPEN);
					boolean door = state.getBlock() instanceof DoorBlock
							&& state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
							&& !state.getValue(DoorBlock.OPEN);
					if (!hatch && !door) {
						continue;
					}
					double d = cursor.distSqr(camPos);
					if (d < bestDist) {
						bestDist = d;
						best = cursor.immutable();
					}
				}
			}
		}
		return best;
	}

	private static Vec3 findRushGoal(ServerLevel level, BlockPos camPos, BlockPos doorPos) {
		if (doorPos != null) {
			return Vec3.atBottomCenterOf(doorPos);
		}
		BlockPos feet = ru.slaviki.horror.park.Atlas.live(level, camPos) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, camPos) : camPos;
		return Vec3.atBottomCenterOf(feet);
	}

	private static Vec3 cameraLens(ServerLevel level, BlockPos camPos, ServerPlayer viewer) {
		if (ru.slaviki.horror.park.Atlas.live(level, camPos) && level.getBlockEntity(camPos) instanceof TripodEntity tripod) {
			return tripod.lens();
		}
		if (viewer != null && Watch.camera(viewer) == null && viewer.blockPosition().distSqr(camPos) <= 16) {
			return viewer.getEyePosition();
		}
		return Vec3.atBottomCenterOf(camPos).add(0, TripodEntity.PIVOT, 0);
	}

	private static void lockLook(Zombie zombie, Vec3 target) {
		Vec3 to = target.subtract(zombie.getEyePosition());
		double flat = to.horizontalDistance();
		if (flat > .05) {
			float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
			float pitch = (float) -Math.toDegrees(Math.atan2(to.y, flat));
			zombie.setYRot(yaw);
			zombie.setYBodyRot(yaw);
			zombie.setYHeadRot(yaw);
			zombie.setXRot(pitch);
		}
		zombie.getLookControl().setLookAt(target.x, target.y, target.z, 90f, 90f);
	}
}
