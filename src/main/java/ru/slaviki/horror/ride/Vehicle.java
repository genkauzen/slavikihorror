package ru.slaviki.horror.ride;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.ride.Vehicles.Kind;

import static ru.slaviki.horror.ride.RideInit.Control.*;

public final class Vehicle extends Entity {
	public static final int TANK = 40;
	private static final EntityDataAccessor<Integer> FLAGS = SynchedEntityData.defineId(Vehicle.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> GAS = SynchedEntityData.defineId(Vehicle.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> LOAD = SynchedEntityData.defineId(Vehicle.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> TOW = SynchedEntityData.defineId(Vehicle.class, EntityDataSerializers.INT);
	private static final int KEY = 1, IGNITION = 2, RUN = 4, LIGHT = 8, DOWN = 16, SNOW = 32,
			CRANK = 64, READY = 128, FLOOD = 256, COLD = 512, GRIT = 1024, PLUG = 2048, MISSING = 7 * PLUG;

	public final Kind kind;
	private final SimpleContainer cargo;
	private UUID tow;
	private int parked, starter, required, wait, heat, horn, consumption;
	private long lastMove;
	private double allowance;
	private int steps;
	private Vec3 target, previous;
	private float targetYaw;
	private double vertical, speed, turn;
	public float pitch, roll, lift, shake, distance, steer, kmh;
	/** Прошлый тик подвески: рисуем между ним и нынешним */
	public float oPitch, oRoll, oLift, oDistance, blade = 7, oBlade = 7;
	private long lastRun;

	public Vehicle(EntityType<? extends Vehicle> type, Level level, Kind kind) {
		super(type, level);
		this.kind = kind;
		cargo = new SimpleContainer(kind == Kind.ROVER ? 27 : kind == Kind.SLED ? 8 : 0) {
			@Override
			public boolean stillValid(Player p) {
				return Vehicle.this.isAlive() && p.distanceToSqr(Vehicle.this) < 64;
			}
		};
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder data) {
		data.define(FLAGS, 0).define(GAS, 0).define(LOAD, 0).define(TOW, -1);
	}

	private boolean flag(int mask) {
		return (entityData.get(FLAGS) & mask) != 0;
	}

	private void flag(int mask, boolean value) {
		int f = entityData.get(FLAGS);
		entityData.set(FLAGS, value ? f | mask : f & ~mask);
	}

	public boolean engine() { return flag(RUN); }
	public boolean warm() { return kind.cab() && engine(); }
	public boolean lights() { return flag(LIGHT); }
	public boolean lowered() { return flag(DOWN); }
	public boolean snowy() { return flag(SNOW); }
	public boolean cold() { return flag(COLD); }
	public boolean inserted() { return flag(KEY); }
	public boolean ignition() { return flag(IGNITION); }
	public boolean cranking() { return flag(CRANK); }
	public boolean caught() { return flag(READY); }
	public boolean flooded() { return flag(FLOOD); }
	public boolean missing(int i) { return flag(PLUG << i); }
	public boolean broken() { return flag(MISSING); }
	public int load() { return entityData.get(LOAD); }
	public int towId() { return entityData.get(TOW); }
	public float fuel() { return entityData.get(GAS) / 10f; }
	public double noise() { return engine() ? (kind == Kind.BURAN ? 84 : 60) + kmh * .6 : 0; }

	public void setFuel(double litres) {
		entityData.set(GAS, (int)Math.round(Mth.clamp(litres, 0, TANK) * 10));
		if (fuel() == 0 && (cranking() || engine())) stall();
	}

	public void setBroken(boolean broken) {
		flag(MISSING, broken);
		if (broken) stall();
	}

	public ItemStack key() {
		var key = new ItemStack(RideInit.ITEMS.get("key"));
		CustomData.update(DataComponents.CUSTOM_DATA, key, tag -> tag.putUUID("Vehicle", getUUID()));
		key.set(DataComponents.CUSTOM_NAME, Component.translatable("ride.key", getName(), getStringUUID().substring(0, 4)));
		return key;
	}

	void insert() {
		flag(KEY, true);
	}

	public ItemStack takeKey() {
		if (!inserted()) return ItemStack.EMPTY;
		stall();
		flag(KEY | IGNITION | LIGHT, false);
		return key();
	}

	public void stall() {
		if (engine() || cranking()) play("stop", 1, 1);
		flag(RUN | CRANK | READY, false);
		starter = 0;
	}

	void play(String sound, float volume, float pitch) {
		level().playSound(null, blockPosition(), RideInit.sound(sound), SoundSource.NEUTRAL, volume, pitch);
	}

	void control(Player p, int action) {
		switch (action) {
			case PRESS -> {
				if (cranking()) return;
				if (engine()) {
					stall();
					flag(IGNITION | LIGHT, false);
				} else if (!inserted()) {
					var bag = p.getInventory();
					for (int i = 0; i < bag.getContainerSize(); i++) {
						ItemStack item = bag.getItem(i);
						if (!item.is(RideInit.ITEMS.get("key"))) continue;
						var tag = item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
						if (tag.hasUUID("Vehicle") && getUUID().equals(tag.getUUID("Vehicle"))) {
							item.shrink(1);
							insert();
							play("key_in", .8f, 1);
							return;
						}
					}
					hint(p, "no_key");
				} else if (!ignition()) {
					flag(IGNITION, true);
					flag(COLD, freezing());
					play("ignition", .9f, 1);
				} else if (broken() || fuel() == 0 || wait > 0) {
					hint(p, broken() ? "broken" : wait > 0 ? "flooded" : "empty");
				} else {
					flag(COLD, freezing());
					required = cold() ? 30 + random.nextInt(31) : 12 + random.nextInt(9);
					starter = 0;
					flag(CRANK, true);
					play("crank", 1, .8f);
					Noise.make((ServerLevel)level(), position(), p, 36);
				}
			}
			case RELEASE -> {
				if (!cranking()) return;
				if (!caught()) {
					stall();
					hint(p, "early");
				} else {
					flag(CRANK | READY, false);
					flag(RUN, true);
					play("catch", 1, 1.2f);
					// завёлся в темноте - фары загораются сами, выключить можно на L
					if (level().getMaxLocalRawBrightness(blockPosition().above()) < 9) flag(LIGHT, true);
				}
			}
			case LIGHT -> {
				if (!ignition()) return;
				flag(LIGHT, !lights());
				play("ignition", .5f, 1.3f);
			}
			case BLADE -> {
				if (kind != Kind.PLOW) return;
				flag(DOWN, !lowered());
				play("plow_down", 1, lowered() ? .8f : 1.2f);
			}
			case SAND -> {
				if (kind == Kind.PLOW) {
					flag(GRIT, !flag(GRIT));
					hint(p, flag(GRIT) ? "grit" : "no_grit");
				}
			}
			case HORN -> {
				if (horn > 0) return;
				horn = 16;
				play("horn", 4, kind.cab() ? .7f : 1.1f);
				Noise.make((ServerLevel)level(), position(), p, 100);
			}
		}
	}

	private boolean freezing() {
		return heat == 0 && (level().getBiome(blockPosition()).value().coldEnoughToSnow(blockPosition())
				|| level().getBlockState(blockPosition()).is(Blocks.SNOW) || level().isNight());
	}

	private void motor(ServerLevel level, boolean moving) {
		if (wait > 0 && --wait == 0) flag(FLOOD, false);
		if (horn > 0) horn--;
		if (cranking()) {
			starter++;
			if (starter >= required + 30) {
				stall();
				wait = 80;
				flag(FLOOD, true);
				if (getFirstPassenger() instanceof Player p) hint(p, "flooded");
			} else if (starter == required) {
				flag(READY, true);
				play("catch", 1.3f, 1.15f);
			} else if (cold() && (starter == required / 3 || starter == 2 * required / 3
					|| required >= 48 && starter == required - 7)) {
				play("catch", .65f, .65f);
			} else if (starter % 6 == 0) play("crank", .85f, caught() ? 1.45f : .9f);
		}
		if (!engine()) {
			if (heat > 0) heat--;
			return;
		}
		lastRun = level.getGameTime();
		heat = Math.min(2400, heat + 4);
		if (heat >= 400) flag(COLD, false);
		if (tickCount % 20 == 0) {
			Noise.make(level, position(), getFirstPassenger() instanceof Player p ? p : null, noise());
		}
		// 400 делений по 66 тиков = 22 минуты под нагрузкой.
		consumption += moving ? 4 : 1;
		if (consumption >= 264) {
			consumption -= 264;
			setFuel(fuel() - .1);
		}
	}

	private static void hint(Player p, String text) {
		p.displayClientMessage(Component.translatable("ride." + text), true);
	}

	@Override
	public boolean isPickable() { return true; }

	@Override
	public float maxUpStep() { return 1.55f; }

	@Override
	public boolean canBeCollidedWith() { return kind != Kind.SLED && isAlive(); }

	@Override
	public boolean canCollideWith(Entity other) {
		return !(kind == Kind.SLED && other instanceof Vehicle) && super.canCollideWith(other);
	}

	@Override
	public void remove(RemovalReason reason) {
		if (!level().isClientSide && reason.shouldDestroy()) Containers.dropContents(level(), this, cargo);
		super.remove(reason);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return passenger instanceof LivingEntity && getPassengers().size() < kind.seats;
	}

	@Override
	public LivingEntity getControllingPassenger() {
		return kind != Kind.SLED && getFirstPassenger() instanceof Player p ? p : null;
	}

	@Override
	protected void removePassenger(Entity passenger) {
		if (!level().isClientSide && getFirstPassenger() == passenger && cranking()) stall();
		super.removePassenger(passenger);
		if (!level().isClientSide && kind.cab()) play("door", .8f, .8f);
	}

	public Vec3 forward() {
		return Vec3.directionFromRotation(0, getYRot());
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions size, float scale) {
		int i = getPassengers().indexOf(passenger);
		double x = 0, z = -.1 - .73 * i, y = .74;
		switch (kind) {
			case PLOW -> { x = (i - 1) * .71; z = .63; y = 1.26; }
			case ROVER -> { x = i % 2 == 0 ? -.51 : .51; z = i < 2 ? .65 : -.55; y = 1.19; }
			case SLED -> { z = .57; y = .43; }
			default -> {}
		}
		Vec3 f = forward();
		return f.scale(z).add(-f.z * x, y + lift - z * Math.sin(pitch), f.x * x);
	}

	@Override
	protected void positionRider(Entity rider, MoveFunction move) {
		super.positionRider(rider, move);
		rider.setYBodyRot(getYRot());
		if (rider == getControllingPassenger() && isControlledByLocalInstance()) {
			rider.setYRot(rider.getYRot() + (float)turn);
			rider.setYHeadRot(rider.getYRot());
		}
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		Vec3 f = forward();
		for (int side : new int[]{1, -1}) {
			Vec3 at = position().add(new Vec3(f.z, 0, -f.x).scale(side * (getBbWidth() / 2 + .6)));
			for (int up = 0; up <= 1; up++) {
				Vec3 spot = at.add(0, up, 0);
				if (level().noCollision(passenger, passenger.getDimensions(Pose.STANDING).makeBoundingBox(spot))) return spot;
			}
		}
		return super.getDismountLocationForPassenger(passenger);
	}

	@Override
	public InteractionResult interactAt(Player p, Vec3 hit, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || p.isPassenger() || p.isSpectator()) return InteractionResult.PASS;
		if (level().isClientSide) return InteractionResult.SUCCESS;
		ItemStack item = p.getItemInHand(hand);
		double front = hit.dot(forward());
		if (kind == Kind.SLED && p.isShiftKeyDown()) {
			sled(p, item, front);
		} else if (kind == Kind.ROVER && p.isShiftKeyDown() && front <= 0) {
			p.openMenu(new SimpleMenuProvider((id, inv, who) -> ChestMenu.threeRows(id, inv, cargo), getName()));
		} else if (kind != Kind.SLED && Pumps.hasSupply(p)) {
			if (!atCap(hit)) hint(p, "cap");
			else if (engine()) hint(p, "stop");
		} else if (p.isShiftKeyDown() && inserted() && !isVehicle()) {
			p.getInventory().placeItemBackInInventory(takeKey());
			play("key_in", .7f, .75f);
		} else if (broken() && repair(p, item, front)) {
			return InteractionResult.CONSUME;
		} else if (p.startRiding(this)) {
			play(kind.cab() ? "door" : "cap", .6f, 1);
		}
		return InteractionResult.CONSUME;
	}

	public boolean atCap(Vec3 hit) {
		return hit.dot(forward()) < -.08 && hit.y > .2;
	}

	/** Не хватает ли этой детали: plug, hose, belt */
	public boolean lacks(String part) {
		for (int i = 0; i < 3; i++) {
			if (RideInit.PARTS[i].equals(part)) return missing(i);
		}
		return false;
	}

	private boolean repair(Player p, ItemStack held, double front) {
		for (int i = 0; i < 3; i++) {
			if (!held.is(RideInit.ITEMS.get(RideInit.PARTS[i]))) continue;
			if (front < .05) hint(p, "hood");
			else if (missing(i)) {
				flag(PLUG << i, false);
				held.consume(1, p);
				play("cap", 1, .75f + i * .27f);
				if (!broken()) hint(p, "fixed");
			}
			return true;
		}
		return false;
	}

	private void sled(Player p, ItemStack item, double front) {
		if (front > .15 && item.isEmpty()) {
			if (tow != null) {
				tow = null;
				entityData.set(TOW, -1);
			} else {
				var tractor = level().getEntitiesOfClass(Vehicle.class, getBoundingBox().inflate(5), v -> v.kind == Kind.BURAN)
						.stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
				if (tractor == null || !level().getEntitiesOfClass(Vehicle.class, tractor.getBoundingBox().inflate(9),
						v -> tractor.getUUID().equals(v.tow)).isEmpty()) {
					hint(p, "hitch");
					return;
				}
				tow = tractor.getUUID();
			}
			hint(p, tow == null ? "unhitched" : "hitched");
		} else if (item.isEmpty()) {
			if (load() == 0) return;
			p.getInventory().placeItemBackInInventory(cargo.removeItemNoUpdate(Math.max(0, load() - 1)));
			entityData.set(LOAD, Math.max(0, load() - 1));
		} else {
			boolean tree = item.is(Items.SPRUCE_SAPLING);
			if (load() < 0 || load() == 8 || tree && load() > 0) {
				hint(p, "full");
				return;
			}
			cargo.setItem(load(), item.split(1));
			entityData.set(LOAD, tree ? -1 : load() + 1);
		}
		play("cap", .8f, .85f);
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putInt("State", entityData.get(FLAGS) & ~(CRANK | READY));
		tag.putInt("Fuel", entityData.get(GAS));
		tag.putInt("Consumption", consumption);
		tag.putInt("Wait", wait);
		tag.putInt("Heat", heat);
		tag.putInt("Parked", parked);
		tag.putInt("Load", load());
		if (tow != null) tag.putUUID("Tow", tow);
		ContainerHelper.saveAllItems(tag, cargo.items, registryAccess());
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		entityData.set(FLAGS, tag.getInt("State"));
		entityData.set(GAS, Mth.clamp(tag.getInt("Fuel"), 0, TANK * 10));
		consumption = tag.getInt("Consumption");
		wait = tag.getInt("Wait");
		heat = tag.getInt("Heat");
		parked = tag.getInt("Parked");
		entityData.set(LOAD, Mth.clamp(tag.getInt("Load"), -1, 8));
		tow = tag.hasUUID("Tow") ? tag.getUUID("Tow") : null;
		ContainerHelper.loadAllItems(tag, cargo.items, registryAccess());
	}

	private float gas, wheel;
	private boolean brake;
	private Vec3 drift = Vec3.ZERO;

	public void input(float gas, float wheel, boolean brake) {
		this.gas = gas;
		this.wheel = wheel;
		this.brake = brake;
	}

	@Override
	public void lerpTo(double x, double y, double z, float yaw, float pitch, int ticks) {
		target = new Vec3(x, y, z);
		targetYaw = yaw;
		steps = 4;
	}

	@Override public double lerpTargetX() { return steps > 0 ? target.x : getX(); }
	@Override public double lerpTargetY() { return steps > 0 ? target.y : getY(); }
	@Override public double lerpTargetZ() { return steps > 0 ? target.z : getZ(); }
	@Override public float lerpTargetYRot() { return steps > 0 ? targetYaw : getYRot(); }

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide && isVehicle()) {
			// список пассажиров неизменяемый: при высадке заменяется, а не правится
			for (Entity rider : getPassengers()) {
				if (!rider.isAlive() || rider.isSpectator()) rider.stopRiding();
			}
		}
		boolean local = isControlledByLocalInstance();
		if (local) {
			steps = 0;
			if (kind == Kind.SLED) follow((ServerLevel)level());
			else drive();
		} else {
			// ведёт другой: свою скорость забываем, иначе при следующей посадке машина рванёт
			speed = turn = vertical = 0;
			drift = Vec3.ZERO;
			if (steps > 0) lerpPositionAndRotationStep(steps--, target.x, target.y, target.z, targetYaw, 0);
		}
		Vec3 delta = previous == null ? Vec3.ZERO : position().subtract(previous);
		previous = position();
		float old = kmh;
		kmh = (float)Math.min(95, delta.horizontalDistance() * 72);
		boolean moving = kmh > .6;
		if (level() instanceof ServerLevel level) {
			if (moving) {
				if (parked > 0) {
					parked = 0;
					flag(SNOW, false);
				}
				if (kind == Kind.PLOW && engine()) clear(level, delta);
				if (kmh > 8) {
					for (Mob mob : level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(.3), m -> !hasPassenger(m))) {
						mob.knockback(Math.min(1.2, kmh / 35), -delta.x, -delta.z);
					}
				}
			} else if (parked < 2400 || tickCount % 100 == 0) {
				if (++parked >= 2400 && level.canSeeSky(blockPosition().above()) && freezing()) flag(SNOW, true);
			}
			if (kind != Kind.SLED) motor(level, moving);
		} else {
			// стоящую и уже улёгшуюся машину пересчитываем раз в полсекунды
			if (moving || old > 0 || tickCount % 10 == 0 || Math.abs(pitch - oPitch) + Math.abs(roll - oRoll)
					+ Math.abs(lift - oLift) + Math.abs(blade - oBlade) + shake > .002f) suspension(delta, old);
			if (engine() && tickCount % 3 == 0) {
				Vec3 pipe = position().subtract(forward().scale(kind.cab() ? 1.7 : 1.1));
				level().addParticle(ParticleTypes.SMOKE, pipe.x, pipe.y + .42, pipe.z, 0, .035, 0);
			}
			if (moving && tickCount % 2 == 0 && snowyGround()) {
				Vec3 back = forward().scale(-1);
				level().addParticle(ParticleTypes.SNOWFLAKE, getX() + back.x, getY() + .14, getZ() + back.z,
						back.x * .23, .12, back.z * .23);
			}
		}
	}

	private boolean snowyGround() {
		var state = level().getBlockState(getBlockPosBelowThatAffectsMyMovement());
		return state.is(BlockTags.SNOW) || level().getBlockState(blockPosition()).is(Blocks.SNOW);
	}

	private double limit() {
		double base = kind.speed / 20.0 * (lowered() ? .65 : 1);
		var pos = blockPosition();
		var ground = level().getBlockState(getBlockPosBelowThatAffectsMyMovement());
		var top = level().getBlockState(pos);
		if (top.is(Blocks.POWDER_SNOW) || ground.is(Blocks.POWDER_SNOW)
				|| top.is(Blocks.SNOW) && top.getValue(SnowLayerBlock.LAYERS) >= 5) return base * .74;
		if (ground.is(Blocks.SNOW)) ground = level().getBlockState(getBlockPosBelowThatAffectsMyMovement().below());
		if (Atlas.way(pos.getX(), pos.getZ()) != null || ground.is(Blocks.DIRT_PATH) || ground.is(Blocks.SNOW_BLOCK)
				|| ground.is(Blocks.BASALT)
				|| ground.is(Blocks.POLISHED_BASALT) || ground.is(Blocks.SMOOTH_BASALT)
				|| net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(ground.getBlock()).getPath().endsWith("_concrete")) return base * 1.2;
		var biome = level().getBiome(pos);
		return base * (biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) ? .82 : 1);
	}

	private void drive() {
		boolean rider = getControllingPassenger() != null;
		if (!rider && onGround() && speed == 0 && tickCount % 10 != 0) return;
		boolean ice = level().getBlockState(getBlockPosBelowThatAffectsMyMovement()).is(BlockTags.ICE);
		double throttle = rider && engine() && !brake ? gas : 0;
		double goal = throttle == 0 ? 0 : throttle * limit() * (throttle < 0 ? .34 : 1);
		boolean slowing = speed * goal < 0 || rider && brake;
		float rate = slowing ? .073f : throttle == 0 ? .018f : kind.cab() ? .013f : .023f;
		speed = Mth.approach((float)speed, (float)goal, ice ? rate * .46f : rate);
		steer += ((rider ? wheel : 0) - steer) * .27f;
		double yaw = steer * Mth.clamp(speed * 5, -1, 1) * (kind.cab() ? 3.8 : 5.3);
		turn += (yaw - turn) * (ice ? .09 : .33);
		setYRot(getYRot() + (float)turn);
		drift = drift.lerp(forward().scale(speed), ice ? .105 : .83);
		if (speed == 0 && drift.lengthSqr() < .00001) drift = Vec3.ZERO;
		advance(drift);
		if (horizontalCollision) {
			if (Math.abs(speed) > .18) shake = 1;
			speed *= .12;
			drift = Vec3.ZERO;
		}
	}

	private void advance(Vec3 motion) {
		vertical = Math.max(-3, vertical - .08);
		Vec3 step = motion.add(0, vertical, 0);
		setDeltaMovement(step);
		move(MoverType.SELF, step);
		if (verticalCollision) vertical = 0;
	}

	private void follow(ServerLevel level) {
		Vec3 step = Vec3.ZERO;
		if (tow != null && level.getEntity(tow) instanceof Vehicle tractor && tractor.kind == Kind.BURAN) {
			Vec3 rope = tractor.position().subtract(tractor.forward().scale(1.15)).subtract(position()).multiply(1, 0, 1);
			double length = rope.length();
			if (length > 8) tow = null;
			else {
				entityData.set(TOW, tractor.getId());
				if (length > .01) {
					setYRot((float)Math.toDegrees(Math.atan2(-rope.x, rope.z)));
					step = rope.normalize().scale(Mth.clamp(length - 1.55, -.7, 1.1));
				}
			}
		}
		if (tow == null) entityData.set(TOW, -1);
		if (tow != null || !onGround() || tickCount % 10 == 0) advance(step);
	}

	// Ваниль проверяет коллизии. Здесь только потолок скорости: запас копится по настоящему времени,
	// поэтому пачка пакетов после заминки сети или тормозов сервера не откатывает водителя.
	public boolean acceptMove(double x, double y, double z) {
		long now = System.nanoTime();
		double perSecond = kind.speed * 1.2 * 1.15;
		// заглушённая машина ещё несколько секунд катится, потом только падает и сползает
		boolean rolling = engine() || level().getGameTime() - lastRun < 120;
		double rate = rolling ? perSecond : 1;
		allowance = lastMove == 0 ? rate * .15 : Math.min(rate, allowance + rate * (now - lastMove) * 1e-9);
		lastMove = now;
		double length = Math.hypot(x - getX(), z - getZ());
		if (length > allowance + .05 || y - getY() > 1.1) return false;
		allowance = Math.max(0, allowance - length);
		return true;
	}

	private void suspension(Vec3 movement, float old) {
		Vec3 f = forward(), side = new Vec3(f.z, 0, -f.x);
		double a = kind.cab() ? 1.18 : .85, b = getBbWidth() * .43;
		double fl = height(f.scale(a).add(side.scale(b))), fr = height(f.scale(a).subtract(side.scale(b)));
		double bl = height(f.scale(-a).add(side.scale(b))), br = height(f.scale(-a).subtract(side.scale(b)));
		float grade = (float)Math.atan((bl + br - fl - fr) / (4 * a));
		float bank = (float)Math.atan((fl + bl - fr - br) / (4 * b));
		float accel = Mth.clamp((kmh - old) * .034f, -.15f, .11f);
		float yaw = Mth.wrapDegrees(getYRot() - yRotO);
		if (!isControlledByLocalInstance()) steer += (Mth.clamp(yaw / 4, -1, 1) - steer) * .32f;
		float lean = kind.cab() || kind == Kind.SLED ? 0 : steer * Math.min(.25f, kmh * .006f);
		oPitch = pitch;
		oRoll = roll;
		oLift = lift;
		oDistance = distance;
		oBlade = blade;
		blade = Mth.approach(blade, lowered() ? .2f : 7, .9f);
		// удар о стену виден и тем, кто не за рулём
		if (old - kmh > 22) shake = 1;
		pitch += (Mth.clamp(grade, -.43f, .43f) - accel - pitch) * .34f;
		roll += (Mth.clamp(bank, -.32f, .32f) + lean - roll) * .3f;
		lift = (float)Mth.clamp((lift - movement.y) * .62, -.6, .32);
		distance += movement.dot(f);
		shake *= .68f;
	}

	private double height(Vec3 offset) {
		BlockPos pos = BlockPos.containing(position().add(offset).add(0, 1, 0));
		for (int i = 0; i < 3; i++, pos = pos.below()) {
			var shape = level().getBlockState(pos).getCollisionShape(level(), pos);
			if (!shape.isEmpty()) return pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
		}
		return getY() - 1;
	}

	private void clear(ServerLevel level, Vec3 delta) {
		Vec3 f = forward(), side = new Vec3(f.z, 0, -f.x);
		if (flag(GRIT) && tickCount % 3 == 0) {
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState()),
					getX() - f.x * 2, getY() + .32, getZ() - f.z * 2, 6, .43, .12, .43, .01);
		}
		if (!lowered() || delta.dot(f) <= 0 || !(getFirstPassenger() instanceof Player p) || !p.getAbilities().mayBuild) return;
		Vec3 blade = position().add(f.scale(2.1));
		if (tickCount % 4 == 0) {
			// завал и фигура под снегом: ими ведает Intruder
			ru.slaviki.horror.intruder.Wheels.plow(level, new AABB(blade, blade).inflate(2, 1, 2));
		}
		int removed = 0;
		// шаг в полблока, иначе на косом курсе остаются столбики
		for (int i = -4; i <= 4; i++) {
			BlockPos base = BlockPos.containing(blade.add(side.scale(i * .5)));
			for (int dy = -1; dy <= 1; dy++) {
				BlockPos at = base.offset(0, dy, 0);
				var state = level.getBlockState(at);
				if ((state.is(Blocks.SNOW) || state.is(Blocks.POWDER_SNOW) || dy >= 0 && state.is(Blocks.SNOW_BLOCK))
						&& level.mayInteract(p, at) && level.removeBlock(at, false)) removed++;
			}
		}
		if (removed == 0) return;
		if (tickCount % 6 == 0) play("plow_scrape", .8f, 1);
		for (int i = 0; i < 5; i++) {
			double t = i / 4.;
			Vec3 at = blade.add(side.scale(1.3 + 2.6 * t)).add(0, .35 + 5 * t * (1 - t), 0);
			level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 3, .21, .14, .21, .035);
		}
	}
}
