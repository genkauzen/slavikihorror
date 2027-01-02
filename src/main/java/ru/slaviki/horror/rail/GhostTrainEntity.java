package ru.slaviki.horror.rail;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Единственная лёгкая сущность поезда-призрака: по сети ходит только её позиция, на клиенте рисуются все 5 вагонов и 42 фигуры. */
public final class GhostTrainEntity extends Entity {
	private double lerpX, lerpY, lerpZ;
	private int lerpSteps;

	public GhostTrainEntity(EntityType<? extends GhostTrainEntity> type, Level level) {
		super(type, level);
		noPhysics = true;
		noCulling = true;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 192.0 * 192.0;
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		// поезд тянется от носа (x) до хвоста (x + 76)
		return new AABB(getX() - 4, getY() - 1, getZ() - 4, getX() + 78, getY() + 7, getZ() + 4);
	}

	@Override
	public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
		this.lerpX = x;
		this.lerpY = y;
		this.lerpZ = z;
		this.lerpSteps = Math.max(steps, 3);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide && lerpSteps > 0) {
			double nx = getX() + (lerpX - getX()) / lerpSteps;
			double ny = getY() + (lerpY - getY()) / lerpSteps;
			double nz = getZ() + (lerpZ - getZ()) / lerpSteps;
			setPos(nx, ny, nz);
			lerpSteps--;
		}
	}

	public void moveToNose(Vec3 nose) {
		setPos(nose.x, nose.y, nose.z);
	}
}
