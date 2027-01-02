package ru.slaviki.horror.story.zip;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.story.StoryInit;

/**
 * Ролик с сиденьем и один седок на нём. Путь хранит сам: вышел из игры на середине - вернётся на ту же середину.
 * Положение считается из пройденного пути одинаково на сервере и у всех, кто смотрит, поэтому едет без рывков.
 */
public final class ZipRoller extends Entity {
	private static final EntityDataAccessor<BlockPos> FROM = SynchedEntityData.defineId(ZipRoller.class, EntityDataSerializers.BLOCK_POS);
	private static final EntityDataAccessor<BlockPos> TO = SynchedEntityData.defineId(ZipRoller.class, EntityDataSerializers.BLOCK_POS);
	private static final EntityDataAccessor<Float> TRAVEL = SynchedEntityData.defineId(ZipRoller.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(ZipRoller.class, EntityDataSerializers.FLOAT);
	/** Откуда трогается: за перилами; сколько не доезжает до столба; просвет между двумя седоками */
	static final double START = .9, STOP = 1.3, GAP = 2;
	private static final double SLOW = .16, FAST = .85;

	private double travel = START, speed;
	private Rope rope;
	private boolean groaned, arrived;

	public ZipRoller(EntityType<? extends ZipRoller> type, Level level) {
		super(type, level);
		noPhysics = true;
	}

	static ZipRoller on(ServerLevel level, BlockPos from, BlockPos to) {
		ZipRoller roller = new ZipRoller(StoryInit.ZIP_ROLLER, level);
		roller.entityData.set(FROM, from);
		roller.entityData.set(TO, to);
		roller.place();
		roller.setOldPosAndRot();
		return roller;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(FROM, BlockPos.ZERO).define(TO, BlockPos.ZERO).define(TRAVEL, (float) START).define(SPEED, 0f);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (key == FROM || key == TO) {
			rope = null;
		} else if (key == SPEED && level().isClientSide) {
			speed = entityData.get(SPEED);
		}
	}

	public Rope rope() {
		if (rope == null) {
			rope = Rope.of(entityData.get(FROM), entityData.get(TO));
		}
		return rope;
	}

	BlockPos from() {
		return entityData.get(FROM);
	}

	public double travel() {
		return travel;
	}

	private double part() {
		return Mth.clamp(travel / Math.max(.01, rope().length()), 0, 1);
	}

	private void place() {
		Vec3 at = rope().at(part()).add(0, -Rope.HANG, 0), way = rope().end().subtract(rope().top());
		setPos(at);
		setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
	}

	@Override
	public void tick() {
		if (level() instanceof ServerLevel level) {
			if (getFirstPassenger() == null) {
				discard();
				return;
			}
			drive(level);
		} else if (!rope().top().equals(rope().end())) {
			// своё движение ровное, поправка с сервера подмешивается понемногу
			travel += speed + (entityData.get(TRAVEL) + speed - travel) * .2;
			place();
		}
	}

	private void drive(ServerLevel level) {
		if (!whole(level)) {
			level.playSound(null, blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1, .7f);
			ejectPassengers();
			discard();
			return;
		}
		double length = rope().length(), left = length - STOP - travel;
		speed = Math.min(FAST, speed + .004 + rope().slope(part()) * .045 - speed * .02);
		// тормозит сам, у земли уже шагом
		speed = Math.max(SLOW * Math.min(1, travel / 2 + .3), Math.min(speed, SLOW + Math.max(0, left) * .07));
		for (ZipRoller other : level.getEntitiesOfClass(ZipRoller.class, getBoundingBox().inflate(GAP + 2))) {
			if (other != this && other.from().equals(from()) && other.travel > travel) {
				speed = Math.max(0, Math.min(speed, other.travel - travel - GAP));
			}
		}
		double before = travel;
		travel = Math.min(length - STOP, travel + speed);
		place();
		entityData.set(SPEED, (float) speed);
		if (tickCount % 4 == 0) {
			entityData.set(TRAVEL, (float) travel);
		}
		Player rider = getFirstPassenger() instanceof Player player ? player : null;
		if (rider != null) {
			rider.resetFallDistance();
		}
		sound(level, before, rider);
		if (travel >= length - STOP - .01) {
			arrived = true;
			level.playSound(null, blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .8f, .8f);
			if (rider instanceof ServerPlayer serverPlayer) {
				ru.slaviki.horror.story.Story story = ru.slaviki.horror.story.Story.of(level);
				story.board().zipArrived(level, story, serverPlayer);
			}
			ejectPassengers();
			discard();
		}
	}

	/** Цепь стучит чаще на ходу, а на середине стонет весь трос: снизу слышно, что едут, и не только своим */
	private void sound(ServerLevel level, double before, Player rider) {
		int beat = speed > .5 ? 4 : speed > .3 ? 6 : 9;
		if (tickCount % beat == 0) {
			level.playSound(null, getX(), getY() + Rope.HANG, getZ(), SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, .7f, (float) (.8 + speed * .7));
		}
		double half = rope().length() / 2;
		if (!groaned && before < half && travel >= half) {
			groaned = true;
			level.playSound(null, getX(), getY() + Rope.HANG, getZ(), StoryInit.MAST, SoundSource.BLOCKS, .8f, 1.3f);
			Noise.make(level, position(), rider, 24);
		}
	}

	/** Обе опоры на месте и трос всё тот же */
	private boolean whole(ServerLevel level) {
		BlockPos from = entityData.get(FROM), to = entityData.get(TO);
		return ZipPost.stands(level, from) && ZipPost.stands(level, to)
				&& (!ru.slaviki.horror.park.Atlas.live(level, from) || level.getBlockEntity(from) instanceof ZipPost post && to.equals(post.to()));
	}

	// ---------- седок ----------

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return getPassengers().isEmpty();
	}

	@Override
	protected void positionRider(Entity passenger, MoveFunction move) {
		move.accept(passenger, getX(), getY(), getZ());
	}

	@Override
	protected void removePassenger(Entity passenger) {
		super.removePassenger(passenger);
		if (passenger instanceof ServerPlayer player) {
			Zip.soften(player);
		}
	}

	/** Доехал - на землю рядом. Спрыгнул - там, где отпустил, но не внутри скалы и не в стене */
	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity who) {
		if (arrived) {
			for (int ring = 0; ring <= 2; ring++) {
				for (BlockPos near : BlockPos.betweenClosed(blockPosition().offset(-ring, 0, -ring), blockPosition().offset(ring, 0, ring))) {
					for (int down = -1; down <= 4; down++) {
						BlockPos floor = near.below(down);
						double high = level().getBlockFloorHeight(floor);
						if (DismountHelper.isBlockFloorValid(high)) {
							Vec3 at = Vec3.upFromBottomCenterOf(floor, high);
							if (DismountHelper.canDismountTo(level(), at, who, Pose.STANDING)) {
								return at;
							}
						}
					}
				}
			}
		}
		for (double back = travel; back > 0; back -= .5) {
			Vec3 at = rope().at(back / rope().length()).add(0, -Rope.HANG, 0);
			if (DismountHelper.canDismountTo(level(), at, who, Pose.STANDING)) {
				return at;
			}
		}
		return position();
	}

	// ---------- остальное ----------

	/** Место считает сам, чужие поправки только дёргали бы */
	@Override
	public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		entityData.set(FROM, BlockPos.of(tag.getLong("From")));
		entityData.set(TO, BlockPos.of(tag.getLong("To")));
		travel = tag.getDouble("Travel");
		groaned = tag.getBoolean("Groaned");
		entityData.set(TRAVEL, (float) travel);
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putLong("From", entityData.get(FROM).asLong());
		tag.putLong("To", entityData.get(TO).asLong());
		tag.putDouble("Travel", travel);
		tag.putBoolean("Groaned", groaned);
	}
}
