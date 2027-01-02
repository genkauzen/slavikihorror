package ru.slaviki.horror.rail;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;

/** Физика стоящего вагона: качка на рессорах от бега и прыжков, редкий скрип, цепной лязг сцепок по составу. */
final class RailPhysics {
	private static final class PlayerState {
		Vec3 lastPos;
		boolean wasOnGround = true;
		double lastDy;
		long creakCooldown;
		long clankCooldown;
	}

	private record PendingClank(ServerLevel level, BlockPos anchorPos, BlockPos soundPos, long atTick, float strength) {}

	private static final Map<UUID, PlayerState> PLAYERS = new HashMap<>();
	private static final List<PendingClank> PENDING = new ArrayList<>();

	private RailPhysics() {
	}

	static void clear() {
		PLAYERS.clear();
		PENDING.clear();
	}

	static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		if (!PENDING.isEmpty()) {
			Iterator<PendingClank> it = PENDING.iterator();
			while (it.hasNext()) {
				PendingClank p = it.next();
				if (now >= p.atTick) {
					it.remove();
					if (p.level.isLoaded(p.anchorPos) && p.level.getBlockEntity(p.anchorPos) instanceof CarAnchorEntity anchor) {
						p.level.playSound(null, p.soundPos, RailInit.CLANK, SoundSource.BLOCKS, 0.45f + 0.5f * p.strength,
								0.88f + p.level.random.nextFloat() * 0.16f);
						sendSway(p.level, anchor, (p.level.random.nextBoolean() ? 1 : -1) * 0.012f * p.strength, 0.014f * p.strength);
					}
				}
			}
		}

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive() || player.isPassenger()) {
				PLAYERS.remove(player.getUUID());
				continue;
			}
			ServerLevel level = player.serverLevel();
			BlockPos under = BlockPos.containing(player.getX(), player.getY() - 0.25, player.getZ());
			BlockPos at = player.blockPosition();
			boolean onRailHull = level.getBlockState(under).is(RailInit.HULL) || level.getBlockState(at).is(RailInit.HULL);
			PlayerState st = PLAYERS.computeIfAbsent(player.getUUID(), id -> new PlayerState());
			Vec3 pos = player.position();
			double dy = st.lastPos == null ? 0 : pos.y - st.lastPos.y;
			double horiz = st.lastPos == null ? 0 : Math.hypot(pos.x - st.lastPos.x, pos.z - st.lastPos.z);

			if (onRailHull) {
				CarAnchorEntity anchor = Rail.findAnchor(level, level.getBlockState(under).is(RailInit.HULL) ? under : at);
				if (anchor != null) {
					boolean landed = !st.wasOnGround && player.onGround() && st.lastDy < -0.18;
					boolean jumped = st.wasOnGround && !player.onGround() && dy > 0.25;
					Direction left = anchor.facing().getCounterClockWise();
					Vec3 rel = pos.subtract(Vec3.atCenterOf(anchor.railPos()));
					float sideSign = (float) Math.signum(rel.x * left.getStepX() + rel.z * left.getStepZ());
					if (sideSign == 0) {
						sideSign = (now & 1) == 0 ? 1f : -1f;
					}

					if (landed || jumped) {
						float mag = landed ? 0.036f : 0.022f;
						sendSway(level, anchor, sideSign * mag, landed ? -0.020f : 0.014f);
						if (landed && now >= st.clankCooldown) {
							st.clankCooldown = now + 24;
							clankCascade(level, anchor, 1.0f);
							Noise.make(level, pos, player, 22, Noise.Kind.STEP);
						}
					} else if (player.onGround() && horiz > 0.16 && (now % 4 == 0)) {
						float sprint = player.isSprinting() ? 1.45f : 0.75f;
						sendSway(level, anchor, sideSign * 0.0085f * sprint, 0.003f * sprint);
						if (now >= st.creakCooldown && level.random.nextInt(14) == 0) {
							st.creakCooldown = now + 70;
							level.playSound(null, at, RailInit.CREAK, SoundSource.BLOCKS, 0.42f, 0.78f + level.random.nextFloat() * 0.2f);
						}
					}
				}
			}

			st.lastPos = pos;
			st.wasOnGround = player.onGround();
			st.lastDy = dy;
		}
	}

	/** Волна лязга сцепки по очереди через все сцепленные вагоны в обе стороны состава. */
	static void clankCascade(ServerLevel level, CarAnchorEntity origin, float startStrength) {
		long now = level.getServer().getTickCount();
		Set<CarAnchorEntity> seen = new HashSet<>();
		Queue<CarAnchorEntity> queue = new ArrayDeque<>();
		Map<CarAnchorEntity, Integer> dist = new HashMap<>();
		seen.add(origin);
		queue.add(origin);
		dist.put(origin, 0);

		while (!queue.isEmpty()) {
			CarAnchorEntity cur = queue.poll();
			int hop = dist.get(cur);
			if (hop >= 8) {
				continue;
			}
			for (CarAnchorEntity next : coupledNeighbors(level, cur)) {
				if (!seen.add(next)) {
					continue;
				}
				int nextHop = hop + 1;
				dist.put(next, nextHop);
				queue.add(next);
				// звук сцепки между вагонами, с задержкой 4 тика на каждый вагон по цепочке
				BlockPos mid = BlockPos.containing(
						(cur.railPos().getX() + next.railPos().getX()) * 0.5,
						cur.railPos().getY() + 1.2,
						(cur.railPos().getZ() + next.railPos().getZ()) * 0.5);
				float strength = startStrength * (float) Math.pow(0.78, nextHop - 1);
				PENDING.add(new PendingClank(level, next.getBlockPos(), mid, now + nextHop * 4L, strength));
			}
		}
	}

	private static List<CarAnchorEntity> coupledNeighbors(ServerLevel level, CarAnchorEntity car) {
		List<CarAnchorEntity> found = new ArrayList<>(2);
		Direction axisDir = car.facing();
		BlockPos base = car.railPos();
		for (CarAnchorEntity other : CarAnchorEntity.allIn(level)) {
			if (other == car || other.isRemoved()) {
				continue;
			}
			if (other.facing().getAxis() != axisDir.getAxis()) {
				continue;
			}
			BlockPos ob = other.railPos();
			if (Math.abs(ob.getY() - base.getY()) > 1) {
				continue;
			}
			int dx = ob.getX() - base.getX();
			int dz = ob.getZ() - base.getZ();
			int across = axisDir.getAxis() == Direction.Axis.X ? Math.abs(dz) : Math.abs(dx);
			int along = axisDir.getAxis() == Direction.Axis.X ? Math.abs(dx) : Math.abs(dz);
			int expected = car.kind().half + other.kind().half;
			if (across == 0 && Math.abs(along - expected) <= 2) {
				found.add(other);
			}
		}
		return found;
	}

	private static void sendSway(ServerLevel level, CarAnchorEntity anchor, float rollKick, float pitchKick) {
		RailInit.Sway packet = new RailInit.Sway(anchor.getBlockPos(), rollKick, pitchKick);
		Vec3 center = Vec3.atCenterOf(anchor.getBlockPos());
		for (ServerPlayer player : level.players()) {
			if (player.position().distanceToSqr(center) <= 96 * 96 && ServerPlayNetworking.canSend(player, RailInit.Sway.TYPE)) {
				ServerPlayNetworking.send(player, packet);
			}
		}
	}
}
