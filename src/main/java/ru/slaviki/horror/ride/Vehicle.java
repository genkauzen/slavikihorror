package ru.slaviki.horror.ride;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.tags.FluidTags;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
			CRANK = 64, READY = 128, FLOOD = 256, COLD = 512, GRIT = 1024, PLUG = 2048, MISSING = 63 * PLUG, LOCKED = 131072,
			DENT = 262144, FLIPPED = 524288, ROAD = 1048576, HOOD = 2097152;
	private static final List<EntityDataAccessor<Integer>> SEATS = java.util.stream.IntStream.range(0, 4)
			.mapToObj(i -> SynchedEntityData.defineId(Vehicle.class, EntityDataSerializers.INT)).toList();
	private static final EntityDataAccessor<Integer> DOORS = SynchedEntityData.defineId(Vehicle.class, EntityDataSerializers.INT);
	private static final AttributeModifier PULL = new AttributeModifier(RideInit.id("pull"), -.25, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private record Entry(Vec3 from, int start) {}
	private final java.util.Set<Integer> mounted = new java.util.HashSet<>();
	private final Map<Integer, Entry> entering = new HashMap<>();
	private final int[] close = new int[4];
	private final Map<UUID, Integer> helpers = new HashMap<>();
	private int temporary, underwater, lifting, leak;
	private boolean disconnecting, reconnecting;
	boolean fromSave;
	private final float[] recent = new float[10];
	private Vec3 approach = Vec3.ZERO;
	private float pendingImpact;
	private int exitSeat;
	private BlockPos roadPos;
	private Player pulling;

	public final Kind kind;
	private final SimpleContainer cargo;
	private int boardingSeat = -1;
	private UUID tow;
	private int parked, starter, required, wait, heat, horn, consumption, impactCooldown;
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
		data.define(FLAGS, 0).define(GAS, 0).define(LOAD, 0).define(TOW, -1).define(DOORS, 0);
		for (var seat : SEATS) data.define(seat, -1);
	}

	private boolean flag(int mask) {
		return (entityData.get(FLAGS) & mask) != 0;
	}

	private void flag(int mask, boolean value) {
		int f = entityData.get(FLAGS);
		entityData.set(FLAGS, value ? f | mask : f & ~mask);
	}

	public boolean engine() { return flag(RUN); }
	public boolean warm() { return kind.cab() && engine() && !missing(4); }

	/** Открытая машина на ходу: едущих и тех, кого тащат на санях, продувает */
	public boolean windy() { return !kind.cab() && kmh > 5; }
	public boolean locked() { return kind.cab() && flag(LOCKED); }
	public boolean lights() { return flag(LIGHT) && !missing(3); }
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
	public boolean flipped() { return flag(FLIPPED); }
	public boolean dented() { return flag(DENT); }
	public boolean hooded() { return flag(HOOD); }

	/** Поднять или закрыть капот. Ехать он не мешает: захлопнется сам, как тронетесь */
	public void hood(boolean open) {
		if (kind == Kind.SLED || hooded() == open) return;
		flag(HOOD, open);
		play("door", .8f, open ? .7f : .6f);
	}

	/** Все шесть деталей на месте, и ни одна не держится на проволоке */
	public boolean sound() { return kind != Kind.SLED && !broken() && temporary == 0; }

	/** Intruder вынул деталь. Свечу не трогает: без неё не завестись, а это тупик. false - её и так нет */
	public boolean pluck(int part) {
		if (kind == Kind.SLED || part < 1 || part >= RideInit.PARTS.length || missing(part)) return false;
		flag(PLUG << part, true);
		return true;
	}
	public int seatOf(Entity entity) {
		for (int i = 0; i < kind.seats; i++) if (entityData.get(SEATS.get(i)) == entity.getId()) return i;
		return -1;
	}

	private boolean free(int i) {
		return i >= 0 && i < kind.seats && entityData.get(SEATS.get(i)) == -1;
	}
	public int towId() { return entityData.get(TOW); }
	public float fuel() { return entityData.get(GAS) / 10f; }
	public double noise() { return engine() ? (kind == Kind.BURAN ? 84 : 60) + kmh * .6 : 0; }

	public void setFuel(double litres) {
		entityData.set(GAS, (int)Math.round(Mth.clamp(litres, 0, TANK) * 10));
		if (fuel() == 0 && (cranking() || engine())) stall();
	}

	public void setBroken(boolean broken) {
		flag(broken ? 7 * PLUG : MISSING, broken);
		temporary = 0;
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
				} else if (lacks("plug") || fuel() == 0 || wait > 0) {
					hint(p, lacks("plug") ? "broken" : wait > 0 ? "flooded" : "empty");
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
			case RideInit.Control.LIGHT -> {
				if (!ignition() || missing(3)) return;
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
			case LOCK -> {
				if (!kind.cab()) return;
				flag(LOCKED, !locked());
				play("door", .7f, locked() ? .72f : 1.12f);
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
				if (getControllingPassenger() instanceof Player p) hint(p, "flooded");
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
		if (tickCount % 40 == 0) {
			Noise.make(level, position(), getControllingPassenger() instanceof Player p ? p : null, noise());
		}
		// На полной нагрузке бак уходит за заданное число минут, на холостом вчетверо медленнее.
		consumption += moving ? 4 : 1;
		int interval = fuelInterval(kind);
		if (consumption >= interval) {
			consumption -= interval;
			setFuel(fuel() - .1);
		}
		if (engine() && fuel() > 0 && missing(1)) {
			if (++leak >= 40) {
				leak = 0;
				setFuel(fuel() - .1);
			}
			if (leak % 5 != 0 || !moving && leak != 0 || !engine()) return;
			BlockPos at = BlockPos.containing(position().subtract(forward().scale(getBbWidth() * .5)));
			var state = level.getBlockState(at);
			if ((state.isAir() || state.is(Blocks.SNOW)) && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
				level.setBlockAndUpdate(at, ru.slaviki.horror.intruder.Props.FUEL_STAIN.defaultBlockState());
				if (getControllingPassenger() instanceof Player p) FuelTrail.mark(level, at, p);
			}
		}
	}

	static int fuelInterval(Kind kind) {
		return switch (kind) {
			case BURAN, TAIGA -> 84;
			case PLOW -> 108;
			case ROVER -> 72;
			default -> Integer.MAX_VALUE;
		};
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
		if (level() instanceof ServerLevel level) {
			releasePull();
			if (reason.shouldDestroy() && !isRemoved()) {
				if (kind != Kind.SLED) Fleet.of(level).removed(this, reason == RemovalReason.KILLED, level.getGameTime());
				Containers.dropContents(level, this, cargo);
			}
		}
		super.remove(reason);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return !flipped() && passenger instanceof LivingEntity && getPassengers().size() < kind.seats;
	}

	@Override
	public LivingEntity getControllingPassenger() {
		if (kind != Kind.SLED) for (var rider : getPassengers()) {
			if (rider instanceof Player p && seatOf(p) == 0) return p;
		}
		return null;
	}

	boolean board(Player p, int seat) {
		return board(p, seat, false);
	}

	boolean board(Player p, int seat, boolean reconnect) {
		if (!free(seat) || flipped() || p.isPassenger()) return false;
		boardingSeat = seat;
		reconnecting = reconnect;
		try {
			return p.startRiding(this, reconnect);
		} finally {
			boardingSeat = -1;
			reconnecting = false;
		}
	}

	void changeSeat(Player player, int seat) {
		int old = seatOf(player);
		if (old < 0 || !free(seat) || old == 0 && (kmh > .1 || cranking())) return;
		entityData.set(SEATS.get(old), -1);
		entityData.set(SEATS.get(seat), player.getId());
	}

	void disconnect(Player p) {
		int seat = seatOf(p);
		disconnecting = true;
		p.stopRiding();
		disconnecting = false;
		if (seat >= 0) RideInit.remember(p, this, seat);
	}

	@Override
	protected void addPassenger(Entity passenger) {
		super.addPassenger(passenger);
		if (!level().isClientSide) {
			int seat = boardingSeat;
			if (!free(seat)) {
				if (!(passenger instanceof Player)) {
					for (int i = kind.seats - 1; i > 0; i--) if (free(i)) { seat = i; break; }
				}
				if (!free(seat)) for (int i = 0; i < kind.seats; i++) if (free(i)) { seat = i; break; }
			}
			if (!free(seat)) return;
			entityData.set(SEATS.get(seat), passenger.getId());
			if (boardingSeat < 0 || reconnecting) return;
			if (kind.cab()) openDoor(seat);
			else play("cap", .6f, 1);
		}
		// Каждый пакет пассажиров сначала высаживает всех на клиенте.
		if (level().isClientSide && !mounted.add(passenger.getId())) return;
		if (passenger instanceof Player && passenger.distanceToSqr(this) < 36)
			entering.put(passenger.getId(), new Entry(passenger.position().subtract(position()).add(passenger.getVehicleAttachmentPoint(this)), tickCount));
	}

	private void openDoor(int seat) {
		close[seat] = tickCount + 12;
		entityData.set(DOORS, entityData.get(DOORS) | 1 << seat);
		play("door", .6f, 1.1f);
	}

	private final float[] door = new float[4], oldDoor = new float[4];
	public float door(int seat, float partial) { return Mth.lerp(partial, oldDoor[seat], door[seat]); }
	private float lid, oldLid;
	/** Насколько поднят капот, 0..1 */
	public float lid(float partial) { return Mth.lerp(partial, oldLid, lid); }

	private void doors() {
		for (int i = 0; i < kind.seats; i++) {
			int mask = 1 << i;
			boolean open = (entityData.get(DOORS) & mask) != 0;
			if (level().isClientSide) {
				oldDoor[i] = door[i];
				door[i] = Mth.approach(door[i], open ? 1.2f : 0, .3f);
			} else if (open && tickCount >= close[i] - 4) {
				entityData.set(DOORS, entityData.get(DOORS) & ~mask);
			} else if (close[i] > 0 && tickCount >= close[i]) {
				play("door", .85f, .85f);
				close[i] = 0;
			}
		}
	}

	@Override
	protected void removePassenger(Entity passenger) {
		exitSeat = seatOf(passenger);
		if (!level().isClientSide) entering.remove(passenger.getId());
		super.removePassenger(passenger);
		if (level().isClientSide || exitSeat < 0) return;
		entityData.set(SEATS.get(exitSeat), -1);
		if (exitSeat == 0 && cranking()) stall();
		if (kind.cab()) {
			if (!disconnecting) openDoor(exitSeat);
			if (getPassengers().stream().noneMatch(Player.class::isInstance)) flag(LOCKED, false);
		}
		if (!disconnecting && !flipped() && kmh > 20 && passenger instanceof Player p && p.isAlive() && !p.isSpectator()) {
			p.hurt(damageSources().fallingBlock(this), 2 + random.nextInt(4));
			p.setDeltaMovement(approach.normalize().scale(Math.min(.95, kmh / 60)).add(0, .24, 0));
			p.hurtMarked = true;
			RideInit.roll(p);
		}
	}

	public Vec3 forward() {
		return Vec3.directionFromRotation(0, getYRot());
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions size, float scale) {
		int i = seatOf(passenger);
		if (i < 0) return passenger.position().subtract(position()).add(passenger.getVehicleAttachmentPoint(this));
		double x = seatX(i), z = seatZ(i), y = switch (kind) {
			case PLOW -> 1.26;
			case ROVER -> 1.19;
			case SLED -> .43;
			default -> .74;
		};
		Vec3 f = forward();
		Vec3 at = f.scale(z).add(f.z * x, y + lift - z * Math.sin(pitch), -f.x * x);
		Entry entry = entering.get(passenger.getId());
		if (entry == null) return at;
		float t = (tickCount - entry.start) / 12f;
		if (t >= 1) {
			entering.remove(passenger.getId());
			return at;
		}
		return entry.from.lerp(at, t * t * (3 - 2 * t));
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
		int seat = exitSeat >= 0 ? exitSeat : 0;
		int own = seat % 2 == 0 ? -1 : 1;
		for (int side : new int[]{own, -own}) {
			Vec3 at = position().add(f.scale(seatZ(seat))).add(new Vec3(f.z, 0, -f.x).scale(side * (getBbWidth() / 2 + .6)));
			for (int dy : new int[]{0, -1, 1}) {
				BlockPos below = BlockPos.containing(at.add(0, dy - .05, 0));
				var shape = level().getBlockState(below).getCollisionShape(level(), below);
				if (shape.isEmpty()) continue;
				Vec3 spot = new Vec3(at.x, below.getY() + shape.max(Direction.Axis.Y), at.z);
				if (level().noCollision(passenger, passenger.getDimensions(Pose.STANDING).makeBoundingBox(spot))) return spot;
			}
		}
		return position().add(0, getBbHeight() + .1, 0);
	}

	@Override
	public InteractionResult interactAt(Player p, Vec3 hit, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || p.isPassenger() || p.isSpectator()) return InteractionResult.PASS;
		if (level().isClientSide) return InteractionResult.SUCCESS;
		ItemStack item = p.getItemInHand(hand);
		double front = hit.dot(forward());
		if (flipped()) {
			hint(p, "lift");
		} else if (kind == Kind.SLED && (p.isShiftKeyDown() || front > .15 && item.isEmpty())) {
			sled(p, item, front);
		} else if (locked() && p.isShiftKeyDown()) {
			handle(nearestSeat(hit, false));
		} else if (kind == Kind.ROVER && p.isShiftKeyDown() && front <= 0) {
			p.openMenu(new SimpleMenuProvider((id, inv, who) -> ChestMenu.threeRows(id, inv, cargo), getName()));
		} else if (kind != Kind.SLED && Pumps.hasSupply(p)) {
			if (!atCap(hit)) hint(p, "cap");
			else if (engine()) hint(p, "stop");
		} else if (p.isShiftKeyDown() && inserted() && !isVehicle()) {
			p.getInventory().placeItemBackInInventory(takeKey());
			play("key_in", .7f, .75f);
		} else if (broken() && item.is(RideInit.ITEMS.get("wire"))) {
			if (front < .05) hint(p, "hood");
			else hint(p, "wire");
		} else if ((broken() || temporary != 0) && repair(p, item, front)) {
			return InteractionResult.CONSUME;
		} else if (hooded() && front > .05 && item.isEmpty()) {
			hood(false);
		} else if (locked()) {
			handle(nearestSeat(hit, false));
		} else {
			board(p, nearestSeat(hit, true));
		}
		return InteractionResult.CONSUME;
	}

	private double seatX(int i) {
		return kind.cab() ? (i % 2 == 0 ? -1 : 1) * (kind == Kind.PLOW ? .71 : .51) : 0;
	}

	private double seatZ(int i) {
		return switch (kind) {
			case ROVER -> i < 2 ? .65 : -.55;
			case PLOW -> .63;
			case SLED -> .57;
			default -> -.1 - .73 * i;
		};
	}

	private int nearestSeat(Vec3 hit, boolean vacant) {
		Vec3 f = forward();
		hit = new Vec3(hit.x * f.z - hit.z * f.x, hit.y, hit.dot(f));
		int best = -1;
		double distance = Double.MAX_VALUE;
		for (int i = 0; i < kind.seats; i++) {
			if (vacant && !free(i)) continue;
			double x = seatX(i), z = seatZ(i);
			double d = (hit.x - x) * (hit.x - x) + (hit.z - z) * (hit.z - z);
			if (d < distance) { distance = d; best = i; }
		}
		return best;
	}

	public boolean atCap(Vec3 hit) {
		return hit.dot(forward()) < -.08 && hit.y > .2;
	}

	/** Intruder может дёрнуть ручку с конкретного места. */
	public void handle(int seat) {
		if (!locked() || seat < 0 || seat >= kind.seats) return;
		play("handle", 1, .82f);
		level().broadcastEntityEvent(this, (byte)60);
	}

	@Override
	public void handleEntityEvent(byte event) {
		if (event == 60) shake = .7f;
		else super.handleEntityEvent(event);
	}

	public boolean lacks(String part) {
		for (int i = 0; i < RideInit.PARTS.length; i++) {
			if (RideInit.PARTS[i].equals(part)) return missing(i);
		}
		return false;
	}

	private boolean repair(Player p, ItemStack held, double front) {
		for (int i = 0; i < RideInit.PARTS.length; i++) {
			if (!held.is(RideInit.ITEMS.get(RideInit.PARTS[i]))) continue;
			if (front < .05) hint(p, "hood");
			else if (missing(i) || (temporary & PLUG << i) != 0) {
				temporary &= ~(PLUG << i);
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
				releasePull();
				tow = null;
				entityData.set(TOW, -1);
			} else {
				var tractor = level().getEntitiesOfClass(Vehicle.class, getBoundingBox().inflate(5), v -> v.kind == Kind.BURAN)
						.stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
				if (tractor == null) {
					if (p.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(PULL.id())) return;
					pulling = p;
					pulling.getAttribute(Attributes.MOVEMENT_SPEED).addTransientModifier(PULL);
					tow = p.getUUID();
					hint(p, "hitched");
					play("cap", .8f, .85f);
					return;
				}
				if (!level().getEntitiesOfClass(Vehicle.class, tractor.getBoundingBox().inflate(9),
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
		tag.putInt("Temporary", temporary);
		tag.putInt("Underwater", underwater);
		tag.putInt("Leak", leak);
		tag.putInt("Fuel", entityData.get(GAS));
		tag.putInt("Consumption", consumption);
		tag.putInt("Wait", wait);
		tag.putInt("Heat", heat);
		tag.putInt("Parked", parked);
		tag.putInt("Load", load());
		if (tow != null && pulling == null) tag.putUUID("Tow", tow);
		ContainerHelper.saveAllItems(tag, cargo.items, registryAccess());
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		fromSave = tag.contains("State");
		temporary = tag.getInt("Temporary") & MISSING;
		underwater = tag.getInt("Underwater");
		leak = tag.getInt("Leak");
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
		if (isRemoved()) return;
		if (kind.cab()) doors();
		if (level().isClientSide) {
			oldLid = lid;
			lid = tickCount < 3 ? hooded() ? 1 : 0 : Mth.approach(lid, hooded() ? 1 : 0, .14f);
		}
		if (level().isClientSide && !mounted.isEmpty()) {
			mounted.removeIf(id -> {
				for (var passenger : getPassengers()) if (passenger.getId() == id) return false;
				entering.remove(id);
				return true;
			});
		}
		if (level() instanceof ServerLevel && kind != Kind.SLED) {
			if (!blockPosition().equals(roadPos)) {
				roadPos = blockPosition();
				flag(ROAD, Atlas.way(roadPos.getX(), roadPos.getZ()) != null);
			}
			underwater = isInWater() && level().getFluidState(blockPosition().above(3)).is(FluidTags.WATER) ? underwater + 1 : 0;
			if (underwater > 1200) {
				discard();
				return;
			}
			work();
		}
		if (!level().isClientSide && isVehicle()) {
			// список пассажиров неизменяемый: при высадке заменяется, а не правится
			for (Entity rider : getPassengers()) {
				if (!rider.isAlive() || rider.isSpectator() || seatOf(rider) < 0 || flipped()) rider.stopRiding();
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
			recent[tickCount % 10] = kmh;
			if (moving) {
				approach = delta;
				if (snowmobile() && kmh > 25 && steep()) flip();
				if (parked > 0) {
					parked = 0;
					flag(SNOW, false);
				}
				if (hooded() && kmh > 4) hood(false);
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
		double base = kind.speed / 20.0 * (missing(2) ? .5 : 1);
		var pos = blockPosition();
		var ground = level().getBlockState(getBlockPosBelowThatAffectsMyMovement());
		var top = level().getBlockState(pos);
		if (top.is(Blocks.POWDER_SNOW) || ground.is(Blocks.POWDER_SNOW)) return base * .6;
		boolean deepSnow = top.is(Blocks.SNOW) && top.getValue(SnowLayerBlock.LAYERS) >= 3
				|| ground.is(Blocks.SNOW) && ground.getValue(SnowLayerBlock.LAYERS) >= 3;
		if (ground.is(Blocks.SNOW)) ground = level().getBlockState(getBlockPosBelowThatAffectsMyMovement().below());
		boolean road = flag(ROAD) || ground.is(Blocks.DIRT_PATH) || ground.is(Blocks.SNOW_BLOCK)
				|| ground.is(Blocks.BASALT)
				|| ground.is(Blocks.POLISHED_BASALT) || ground.is(Blocks.SMOOTH_BASALT)
				|| net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(ground.getBlock()).getPath().endsWith("_concrete");
		var biome = level().getBiome(pos);
		if (!road && (biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA))) return base * .6;
		if (deepSnow) return base * (kind == Kind.PLOW && lowered() ? 1 : kind == Kind.ROVER ? .9 : .85);
		return road ? base * 1.2 : base;
	}

	private void drive() {
		var driver = getControllingPassenger();
		boolean rider = driver != null && !entering.containsKey(driver.getId()) && !flipped();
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
		Vec3 aim = forward();
		if (missing(5)) aim = aim.add(aim.z * .12, 0, -aim.x * .12);
		drift = drift.lerp(aim.scale(speed), ice ? .105 : .83);
		if (speed == 0 && drift.lengthSqr() < .00001) drift = Vec3.ZERO;
		Vec3 before = position();
		advance(drift);
		if (horizontalCollision) {
			Vec3 moved = position().subtract(before);
			boolean bx = Math.abs(moved.x) < Math.abs(drift.x) - 1e-4;
			boolean bz = Math.abs(moved.z) < Math.abs(drift.z) - 1e-4;
			Vec3 hit = new Vec3(bx ? drift.x : 0, 0, bz ? drift.z : 0);
			float lost = (float)(hit.horizontalDistance() * 72);
			if (lost >= 15 && getY() <= before.y + .1) {
				if (level().isClientSide) pendingImpact = Math.max(pendingImpact, lost);
				else impact(lost, hit);
			}
			drift = new Vec3(bx ? 0 : drift.x, 0, bz ? 0 : drift.z);
			speed = bx && bz ? 0 : drift.dot(forward());
		}
	}

	public float takeImpact() {
		float lost = pendingImpact;
		pendingImpact = 0;
		return lost;
	}

	void reportedImpact(float lost) {
		float peak = 0;
		for (float sample : recent) peak = Math.max(peak, sample);
		if (!Float.isFinite(lost) || lost > peak + 2 || lost > kind.speed * 4.32 + 2) return;
		impact(Math.min(lost, peak), approach);
	}

	private Vec3 wall(Vec3 motion) {
		Vec3 dir = motion.multiply(1, 0, 1).normalize();
		if (dir.lengthSqr() == 0) return null;
		AABB box = getBoundingBox();
		AABB swept = box.expandTowards(dir.scale(.9));
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(swept.minX, swept.minY, swept.minZ), BlockPos.containing(swept.maxX, swept.maxY, swept.maxZ))) {
			var state = level().getBlockState(pos);
			if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.REPLACEABLE)
					|| state.is(Blocks.SNOW) || state.is(Blocks.POWDER_SNOW)) continue;
			for (AABB part : state.getCollisionShape(level(), pos).toAabbs()) {
				AABB block = part.move(pos);
				if (block.maxY <= box.minY + 1.01 || !block.intersects(swept)) continue;
				boolean hitX = dir.x > 0 && block.minX >= box.maxX - .05 || dir.x < 0 && block.maxX <= box.minX + .05;
				boolean hitZ = dir.z > 0 && block.minZ >= box.maxZ - .05 || dir.z < 0 && block.maxZ <= box.minZ + .05;
				if (Math.abs(dir.x) >= Math.abs(dir.z)) {
					if (hitX) return new Vec3(Math.signum(dir.x), 0, 0);
					if (hitZ) return new Vec3(0, 0, Math.signum(dir.z));
				} else {
					if (hitZ) return new Vec3(0, 0, Math.signum(dir.z));
					if (hitX) return new Vec3(Math.signum(dir.x), 0, 0);
				}
			}
		}
		return null;
	}

	void impact(float lost, Vec3 motion) {
		if (!(level() instanceof ServerLevel server) || impactCooldown > tickCount || !Float.isFinite(lost) || lost < 15) return;
		Vec3 normal = wall(motion);
		if (normal == null) return;
		impactCooldown = tickCount + 40;
		server.broadcastEntityEvent(this, (byte)60);
		flag(DENT | temporary, true);
		temporary = 0;
		int count = lost > 45 ? 2 : lost >= 30 ? 1 : 0;
		int intact = MISSING & ~entityData.get(FLAGS);
		while (count-- > 0 && intact != 0) {
			int choices = intact;
			for (int n = random.nextInt(Integer.bitCount(intact)); n > 0; n--) choices &= choices - 1;
			int bit = Integer.lowestOneBit(choices);
			flag(bit, true);
			intact &= ~bit;
		}
		if (lost > 45) {
			stall();
			for (Entity rider : getPassengers()) if (rider instanceof LivingEntity living)
				living.hurt(server.damageSources().fallingBlock(this), 3 + random.nextInt(4));
		}
		if (snowmobile() && Math.abs(normal.dot(forward())) < .6) flip();
	}

	private boolean snowmobile() { return kind == Kind.BURAN || kind == Kind.TAIGA; }

	private boolean steep() {
		Vec3 f = forward().scale(.85), side = new Vec3(f.z, 0, -f.x);
		return Math.max(Math.abs(height(f) - height(f.scale(-1))), Math.abs(height(side) - height(side.scale(-1))))
				> 1.7 * Math.tan(Math.toRadians(35));
	}

	private void flip() {
		if (flipped()) return;
		helpers.clear();
		repairs.clear();
		flag(FLIPPED, true);
		stall();
		ejectPassengers();
	}

	private void advance(Vec3 motion) {
		vertical = Math.max(-3, vertical - .08);
		Vec3 step = motion.add(0, vertical, 0);
		setDeltaMovement(step);
		move(MoverType.SELF, step);
		if (verticalCollision) vertical = 0;
	}

	private final Map<UUID, Integer> repairs = new HashMap<>();

	void hold(Player p) {
		if (p.isPassenger() || !p.canInteractWithEntity(this, 0)) return;
		Vec3 eye = p.getEyePosition(), end = p.pick(p.entityInteractionRange(), 1, false).getLocation();
		Vec3 hit = getBoundingBox().clip(eye, end).orElse(null);
		if (hit == null || helpers.getOrDefault(p.getUUID(), -10) == tickCount) return;
		if (flipped() && p.getMainHandItem().isEmpty()) {
			helpers.put(p.getUUID(), tickCount);
		} else if (!flipped() && broken() && p.getMainHandItem().is(RideInit.ITEMS.get("wire"))
				&& hit.subtract(position()).dot(forward()) >= .05) {
			helpers.put(p.getUUID(), tickCount);
			int ticks = repairs.merge(p.getUUID(), 1, Integer::sum);
			if (ticks % 20 == 0 && ticks < 60) play("cap", .5f, 1.3f);
			if (ticks < 60) return;
			int bit = Integer.lowestOneBit(entityData.get(FLAGS) & MISSING);
			flag(bit, false);
			temporary |= bit;
			p.getMainHandItem().consume(1, p);
			repairs.remove(p.getUUID());
			play("cap", 1, 1);
			if (!broken()) hint(p, "fixed");
		}
	}

	private void work() {
		if (helpers.isEmpty()) return;
		helpers.entrySet().removeIf(e -> tickCount - e.getValue() > 2);
		repairs.keySet().retainAll(helpers.keySet());
		if (!flipped()) return;
		if (helpers.isEmpty()) lifting = 0;
		else if ((lifting += Math.min(2, helpers.values().stream().filter(t -> t == tickCount - 1).count())) >= 80) {
			flag(FLIPPED, false);
			lifting = 0;
			helpers.clear();
			play("cap", 1, .6f);
		}
	}

	private void releasePull() {
		if (pulling == null) return;
		pulling.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(PULL.id());
		pulling = null;
		tow = null;
		entityData.set(TOW, -1);
	}

	private void follow(ServerLevel level) {
		Vec3 step = Vec3.ZERO;
		if (pulling != null) {
			Vec3 rope = pulling.position().subtract(position()).multiply(1, 0, 1);
			if (pulling.isRemoved() || !pulling.isAlive() || pulling.isPassenger() || pulling.level() != level
					|| pulling.isSpectator() || pulling.distanceToSqr(this) > 64) releasePull();
			else {
				entityData.set(TOW, pulling.getId());
				if (rope.length() > 1.65) {
					setYRot((float)Math.toDegrees(Math.atan2(-rope.x, rope.z)));
					step = rope.normalize().scale(Math.min(.55, rope.length() - 1.65));
				}
			}
		} else if (tow != null && level.getEntity(tow) instanceof Vehicle tractor && tractor.kind == Kind.BURAN) {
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
		if (!lowered() || delta.dot(f) <= 0 || !(getControllingPassenger() instanceof Player p) || !p.getAbilities().mayBuild) return;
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
