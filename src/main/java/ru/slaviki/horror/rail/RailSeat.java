package ru.slaviki.horror.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Невидимое место для сидения и лежания на полках и креслах вагона (по образцу home/Sit). */
public final class RailSeat extends Entity {
	private static final EntityDataAccessor<Boolean> LYING = SynchedEntityData.defineId(RailSeat.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Float> SEAT_YAW = SynchedEntityData.defineId(RailSeat.class, EntityDataSerializers.FLOAT);
	private BlockPos dismountPos = BlockPos.ZERO;

	public RailSeat(EntityType<? extends RailSeat> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	public boolean lying() {
		return entityData.get(LYING);
	}

	public float seatYaw() {
		return entityData.get(SEAT_YAW);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(LYING, false);
		builder.define(SEAT_YAW, 0f);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		entityData.set(LYING, tag.getBoolean("Lying"));
		entityData.set(SEAT_YAW, tag.getFloat("Yaw"));
		if (tag.contains("Dismount")) {
			dismountPos = BlockPos.of(tag.getLong("Dismount"));
		}
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putBoolean("Lying", lying());
		tag.putFloat("Yaw", seatYaw());
		tag.putLong("Dismount", dismountPos.asLong());
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide && tickCount > 8) {
			if (!isVehicle() || !level().getBlockState(blockPosition()).is(RailInit.HULL)) {
				ejectPassengers();
				discard();
			}
		}
	}

	@Override
	public Vec3 getPassengerRidingPosition(Entity passenger) {
		return position().add(0, lying() ? 0.14 : -0.18, 0);
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		if (!dismountPos.equals(BlockPos.ZERO)) {
			return Vec3.atBottomCenterOf(dismountPos).add(0, 0.05, 0);
		}
		return super.getDismountLocationForPassenger(passenger);
	}

	public static boolean mount(ServerLevel level, Player player, CarAnchorEntity anchor, BlockPos pos, CarKind.Cell cell, boolean lie) {
		if (!pos.closerToCenterThan(player.position(), 3.6)) {
			return false;
		}
		if (!level.getEntitiesOfClass(RailSeat.class, new AABB(pos).inflate(0.1)).isEmpty()) {
			return false;
		}
		RailSeat seat = RailInit.SEAT.create(level);
		if (seat == null) {
			return false;
		}
		Direction wallDir = cell.side().resolve(anchor.facing());
		Direction faceDir = cell.role() == CarKind.Role.SEAT ? anchor.facing() : wallDir.getOpposite();
		double yOff = switch (cell.role()) {
			case HIGH_BUNK -> 0.56;
			case SEAT -> 0.50;
			default -> 0.42;
		};
		double inset = cell.role() == CarKind.Role.SIDE_BUNK ? 0.16 : 0.04;
		Vec3 at = new Vec3(
				pos.getX() + 0.5 + wallDir.getStepX() * inset,
				pos.getY() + yOff,
				pos.getZ() + 0.5 + wallDir.getStepZ() * inset);
		seat.moveTo(at.x, at.y, at.z, faceDir.toYRot(), 0);
		seat.entityData.set(LYING, lie);
		seat.entityData.set(SEAT_YAW, faceDir.toYRot());
		// высадка на свободный пол рядом с полкой (в купе — в центр своего купе, в остальных — в проход)
		int dismountAlong = cell.along();
		if (anchor.kind() == CarKind.COMPARTMENT) {
			int best = 4;
			int bestDist = Integer.MAX_VALUE;
			for (int mid : new int[]{4, 1, -2, -5}) {
				int dist = Math.abs(cell.along() - mid);
				if (dist < bestDist) {
					bestDist = dist;
					best = mid;
				}
			}
			dismountAlong = best;
		}
		seat.dismountPos = CarKind.world(anchor.railPos(), anchor.facing(), dismountAlong, 2, 0);
		level.addFreshEntity(seat);
		player.setYRot(faceDir.toYRot());
		return player.startRiding(seat);
	}
}
