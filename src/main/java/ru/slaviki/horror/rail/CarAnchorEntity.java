package ru.slaviki.horror.rail;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;

/** Состояние вагона: двери (анимация 0.5 с), фара и рычаги тепловоза, визуальная качка на рессорах. */
public final class CarAnchorEntity extends BlockEntity {
	public static final int MAX_DOORS = 12;
	/** 10 тиков = 0.5 с на полное открытие или закрытие двери */
	private static final float DOOR_STEP = 0.1f;
	/** Максимальный угол качки кузова: 1.2 градуса */
	private static final float MAX_SWAY_RAD = (float) Math.toRadians(1.2);
	/** Реестр загруженных якорей по мирам для быстрого поиска без обхода блоков */
	private static final Map<Level, Set<CarAnchorEntity>> TRACKED = Collections.synchronizedMap(new WeakHashMap<>());

	private int doorMask;
	private final float[] doorAnim = new float[MAX_DOORS];
	private final float[] doorPrev = new float[MAX_DOORS];
	private boolean animSeeded;

	private boolean headlight;
	private int throttle;
	private int brake;
	private int hornTicks;
	private float throttleAnim, throttlePrev;
	private float brakeAnim, brakePrev;
	private float hornAnim, hornPrev;

	/** false у вагонов из генерации чертежа: при первой загрузке достраивает клетки, если соседний кусок их срезал */
	private boolean hullReady;
	boolean removing;

	/** Клиентская качка на рессорах (только вид, блоки и пол не трогает) */
	private float roll, oRoll, rollVel;
	private float pitch, oPitch, pitchVel;

	public CarAnchorEntity(BlockPos pos, BlockState state) {
		super(RailInit.CAR_ANCHOR_ENTITY, pos, state);
	}

	public CarKind kind() {
		return getBlockState().getBlock() instanceof CarAnchorBlock ? getBlockState().getValue(CarAnchorBlock.KIND) : CarKind.COACH;
	}

	public Direction facing() {
		return getBlockState().getBlock() instanceof CarAnchorBlock ? getBlockState().getValue(CarAnchorBlock.FACING) : Direction.WEST;
	}

	/** Точка центрального рельса под вагоном (y = 0 вагона, якорь стоит на y = +4) */
	public BlockPos railPos() {
		return worldPosition.below(4);
	}

	/** Границы отрисовки всего вагона в мировых координатах */
	public AABB renderBounds() {
		CarKind k = kind();
		Direction f = facing();
		BlockPos a = CarKind.world(railPos(), f, -k.half, 0, -1);
		BlockPos b = CarKind.world(railPos(), f, k.half - 1, 5, 1);
		return new AABB(
				Math.min(a.getX(), b.getX()) - 0.5, Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()) - 0.5,
				Math.max(a.getX(), b.getX()) + 1.5, Math.max(a.getY(), b.getY()) + 1.0, Math.max(a.getZ(), b.getZ()) + 1.5);
	}

	/** Свободный пол рядом с местом pos: в купе - середина своего купе, в остальных вагонах - проход напротив */
	public Vec3 aisle(BlockPos pos) {
		int along = CarKind.local(railPos(), facing(), pos)[0];
		if (kind() == CarKind.COMPARTMENT) {
			int best = 4;
			for (int mid : new int[]{1, -2, -5}) {
				if (Math.abs(along - mid) < Math.abs(along - best)) {
					best = mid;
				}
			}
			along = best;
		}
		return Vec3.atBottomCenterOf(CarKind.world(railPos(), facing(), along, 2, 0));
	}

	public boolean containsBlock(BlockPos pos) {
		int[] loc = CarKind.local(railPos(), facing(), pos);
		CarKind k = kind();
		return loc[0] >= -k.half && loc[0] < k.half && loc[1] >= 1 && loc[1] <= 4 && loc[2] >= -1 && loc[2] <= 1;
	}

	public boolean doorOpen(int index) {
		return index >= 0 && index < MAX_DOORS && (doorMask & (1 << index)) != 0;
	}

	public float doorProgress(int index, float partial) {
		if (index < 0 || index >= MAX_DOORS) {
			return 0;
		}
		return Mth.lerp(partial, doorPrev[index], doorAnim[index]);
	}

	public boolean headlight() {
		return headlight;
	}

	public int throttle() {
		return throttle;
	}

	public int brake() {
		return brake;
	}

	public float throttleAnim(float partial) {
		return Mth.lerp(partial, throttlePrev, throttleAnim);
	}

	public float brakeAnim(float partial) {
		return Mth.lerp(partial, brakePrev, brakeAnim);
	}

	public float hornAnim(float partial) {
		return Mth.lerp(partial, hornPrev, hornAnim);
	}

	public float roll(float partial) {
		return Mth.lerp(partial, oRoll, roll);
	}

	public float pitch(float partial) {
		return Mth.lerp(partial, oPitch, pitch);
	}

	public void markHullReady() {
		hullReady = true;
	}

	/** Толчок пружин на клиенте: добавляет угловую скорость, затухает за ~2 с, угол ограничен 1.2 градуса */
	public void kickSway(float rollKick, float pitchKick) {
		rollVel = Mth.clamp(rollVel + rollKick, -0.055f, 0.055f);
		pitchVel = Mth.clamp(pitchVel + pitchKick, -0.04f, 0.04f);
	}

	@Override
	public void setLevel(Level level) {
		super.setLevel(level);
		if (level != null) {
			track(level, this);
		}
	}

	@Override
	public void setRemoved() {
		if (level != null) {
			untrack(level, this);
		}
		super.setRemoved();
	}

	static void track(Level level, CarAnchorEntity entity) {
		synchronized (TRACKED) {
			TRACKED.computeIfAbsent(level, k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(entity);
		}
	}

	static void untrack(Level level, CarAnchorEntity entity) {
		synchronized (TRACKED) {
			Set<CarAnchorEntity> set = TRACKED.get(level);
			if (set != null) {
				set.remove(entity);
			}
		}
	}

	public static Set<CarAnchorEntity> allIn(Level level) {
		synchronized (TRACKED) {
			Set<CarAnchorEntity> set = TRACKED.get(level);
			return set == null ? Set.of() : Set.copyOf(set);
		}
	}

	public static void clearLevel(Level level) {
		synchronized (TRACKED) {
			TRACKED.remove(level);
		}
	}

	public static void clearAll() {
		synchronized (TRACKED) {
			TRACKED.clear();
		}
	}

	// ---------- двери и кабина ----------

	public boolean setDoorOpen(int index, boolean open) {
		CarKind k = kind();
		if (index < 0 || index >= k.doors().size()) {
			return false;
		}
		boolean was = doorOpen(index);
		if (was == open) {
			return false;
		}
		if (open) {
			doorMask |= (1 << index);
		} else {
			doorMask &= ~(1 << index);
		}
		CarKind.DoorSpec spec = k.doors().get(index);
		if (level != null && !level.isClientSide) {
			syncDoorBlocks(index);
			BlockPos soundAt = CarKind.world(railPos(), facing(), spec.primaryAlong(), spec.primaryUp(), spec.primaryAcross());
			level.playSound(null, soundAt, spec.sliding() ? RailInit.DOOR_SLIDE : RailInit.DOOR_SWING, SoundSource.BLOCKS, 0.85f, open ? 1.0f : 0.92f);
			if (level instanceof ServerLevel server) {
				Noise.make(server, soundAt.getCenter(), null, spec.sliding() ? 10 : 12, Noise.Kind.DOOR);
			}
			syncToClients();
		}
		return true;
	}

	void syncDoorBlocks(int doorIndex) {
		if (level == null || level.isClientSide) {
			return;
		}
		CarKind k = kind();
		Direction f = facing();
		BlockPos base = railPos();
		boolean open = doorOpen(doorIndex);
		HullShape target = open ? HullShape.DOOR_OPEN : HullShape.DOOR_CLOSED;
		for (CarKind.Cell cell : k.cells()) {
			if (cell.door() != doorIndex) {
				continue;
			}
			BlockPos pos = CarKind.world(base, f, cell.along(), cell.up(), cell.across());
			BlockState state = level.getBlockState(pos);
			if (state.is(RailInit.HULL)) {
				BlockState next = state.setValue(HullBlock.SHAPE, target);
				if (next != state) {
					level.setBlock(pos, next, Block.UPDATE_ALL);
				}
			}
		}
	}

	public void toggleHeadlight(Player actor) {
		if (kind() != CarKind.LOCO || level == null || level.isClientSide) {
			return;
		}
		headlight = !headlight;
		applyHeadlightBlocks();
		BlockPos cabPos = CarKind.world(railPos(), facing(), -2, 2, 1);
		level.playSound(null, cabPos, RailInit.SWITCH, SoundSource.BLOCKS, 0.8f, headlight ? 1.15f : 0.85f);
		if (actor instanceof ServerPlayer sp) {
			sp.displayClientMessage(Component.translatable(headlight ? "rail.slaviki_rail.headlight_on" : "rail.slaviki_rail.headlight_off"), true);
		}
		syncToClients();
	}

	public void cycleLevers(Player actor) {
		if (kind() != CarKind.LOCO || level == null || level.isClientSide) {
			return;
		}
		throttle = (throttle + 1) % 4;
		brake = (3 - throttle);
		BlockPos cabPos = CarKind.world(railPos(), facing(), -2, 2, 0);
		level.playSound(null, cabPos, RailInit.LEVER, SoundSource.BLOCKS, 0.9f, 0.85f + throttle * 0.08f);
		if (actor instanceof ServerPlayer sp) {
			sp.displayClientMessage(Component.translatable("rail.slaviki_rail.lever", throttle), true);
		}
		syncToClients();
	}

	public void blowHorn(Player actor) {
		if (kind() != CarKind.LOCO || level == null || level.isClientSide || hornTicks > 0) {
			return;
		}
		hornTicks = 18;
		BlockPos nosePos = CarKind.world(railPos(), facing(), kind().half - 1, 3, 0);
		level.playSound(null, nosePos, RailInit.HORN, SoundSource.BLOCKS, 3.2f, 0.96f + level.random.nextFloat() * 0.08f);
		if (level instanceof ServerLevel server) {
			Noise.make(server, nosePos.getCenter(), actor, 64, Noise.Kind.OTHER);
			RailPhysics.clankCascade(server, this, 0.55f);
		}
		syncToClients();
	}

	public void applyHeadlightBlocks() {
		if (level == null || level.isClientSide || kind() != CarKind.LOCO) {
			return;
		}
		BlockPos base = railPos();
		Direction f = facing();
		// свет перед носом тепловоза и мягкое пятно луча чуть дальше по рельсам
		BlockPos near = CarKind.world(base, f, kind().half, 3, 0);
		BlockPos far = CarKind.world(base, f, kind().half + 4, 2, 0);
		setLightAt(near, headlight ? 15 : 0);
		setLightAt(far, headlight ? 12 : 0);
	}

	public void clearHeadlightBlocks() {
		if (level == null || level.isClientSide || kind() != CarKind.LOCO) {
			return;
		}
		BlockPos base = railPos();
		Direction f = facing();
		setLightAt(CarKind.world(base, f, kind().half, 3, 0), 0);
		setLightAt(CarKind.world(base, f, kind().half + 4, 2, 0), 0);
	}

	private void setLightAt(BlockPos pos, int lightLevel) {
		if (level == null || !level.isLoaded(pos)) {
			return;
		}
		BlockState cur = level.getBlockState(pos);
		if (lightLevel > 0) {
			if (cur.isAir() || cur.is(Blocks.LIGHT)) {
				level.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lightLevel), Block.UPDATE_ALL);
			}
		} else if (cur.is(Blocks.LIGHT)) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	/** Обработка ПКМ по любой клетке этого вагона */
	public InteractionResult interact(Player player, BlockPos hitPos) {
		int[] loc = CarKind.local(railPos(), facing(), hitPos);
		CarKind k = kind();
		// люк цистерны на самом якоре (0, 4, 0)
		if (k == CarKind.TANK && loc[0] == 0 && loc[1] == 4 && loc[2] == 0) {
			if (!level.isClientSide) {
				setDoorOpen(0, !doorOpen(0));
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		CarKind.Cell cell = k.cellAt(loc[0], loc[1], loc[2]);
		if (cell == null) {
			return InteractionResult.PASS;
		}
		if (cell.door() >= 0) {
			if (!level.isClientSide) {
				setDoorOpen(cell.door(), !doorOpen(cell.door()));
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		switch (cell.role()) {
			case CAB_LIGHT -> {
				if (!level.isClientSide) toggleHeadlight(player);
				return InteractionResult.sidedSuccess(level.isClientSide);
			}
			case CAB_LEVER -> {
				if (!level.isClientSide) cycleLevers(player);
				return InteractionResult.sidedSuccess(level.isClientSide);
			}
			case CAB_HORN -> {
				if (!level.isClientSide) blowHorn(player);
				return InteractionResult.sidedSuccess(level.isClientSide);
			}
			case SEAT, LOW_BUNK, SIDE_BUNK, HIGH_BUNK -> {
				if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty() || player.isPassenger()) {
					return InteractionResult.PASS;
				}
				boolean lie = cell.role() == CarKind.Role.HIGH_BUNK || (cell.role() != CarKind.Role.SEAT && player.isShiftKeyDown());
				if (level instanceof ServerLevel server) {
					boolean hide = lie && player.isShiftKeyDown();
					if (!RailSeat.mount(server, player, this, hitPos, cell, lie)) {
						return InteractionResult.PASS;
					}
					if (hide && player instanceof ServerPlayer hidden) {
						ru.slaviki.horror.hide.HideInit.bunk(hidden, hitPos, aisle(hitPos));
					}
					return InteractionResult.SUCCESS;
				}
				return InteractionResult.SUCCESS;
			}
			default -> {
				return InteractionResult.PASS;
			}
		}
	}

	// ---------- тики ----------

	static void serverTick(Level level, BlockPos pos, BlockState state, CarAnchorEntity be) {
		if (!be.hullReady && level instanceof ServerLevel server) {
			be.ensureWorldgenHull(server);
		}
		be.stepAnimations();
		if (be.hornTicks > 0) {
			be.hornTicks--;
			if (be.hornTicks == 0) {
				be.syncToClients();
			}
		}
	}

	static void clientTick(Level level, BlockPos pos, BlockState state, CarAnchorEntity be) {
		be.stepAnimations();
		// затухающий гармонический осциллятор: частота ~4.4 рад/с, затухание за ~2 с (40 тиков)
		be.oRoll = be.roll;
		be.oPitch = be.pitch;
		if (Math.abs(be.roll) > 1e-4f || Math.abs(be.rollVel) > 1e-4f) {
			float acc = -0.052f * be.roll - 0.14f * be.rollVel;
			be.rollVel += acc;
			be.roll = Mth.clamp(be.roll + be.rollVel, -MAX_SWAY_RAD, MAX_SWAY_RAD);
			if (Math.abs(be.roll) < 1e-4f && Math.abs(be.rollVel) < 1e-4f) {
				be.roll = 0;
				be.rollVel = 0;
			}
		}
		if (Math.abs(be.pitch) > 1e-4f || Math.abs(be.pitchVel) > 1e-4f) {
			float acc = -0.058f * be.pitch - 0.15f * be.pitchVel;
			be.pitchVel += acc;
			be.pitch = Mth.clamp(be.pitch + be.pitchVel, -MAX_SWAY_RAD * 0.7f, MAX_SWAY_RAD * 0.7f);
			if (Math.abs(be.pitch) < 1e-4f && Math.abs(be.pitchVel) < 1e-4f) {
				be.pitch = 0;
				be.pitchVel = 0;
			}
		}
	}

	private void stepAnimations() {
		if (!animSeeded) {
			for (int i = 0; i < MAX_DOORS; i++) {
				doorAnim[i] = doorPrev[i] = doorOpen(i) ? 1f : 0f;
			}
			throttleAnim = throttlePrev = throttle / 3f;
			brakeAnim = brakePrev = brake / 3f;
			hornAnim = hornPrev = hornTicks > 0 ? 1f : 0f;
			animSeeded = true;
			return;
		}
		int count = kind().doors().size();
		for (int i = 0; i < count; i++) {
			doorPrev[i] = doorAnim[i];
			float want = doorOpen(i) ? 1f : 0f;
			if (doorAnim[i] < want) {
				doorAnim[i] = Math.min(want, doorAnim[i] + DOOR_STEP);
			} else if (doorAnim[i] > want) {
				doorAnim[i] = Math.max(want, doorAnim[i] - DOOR_STEP);
			}
		}
		throttlePrev = throttleAnim;
		throttleAnim = Mth.lerp(0.28f, throttleAnim, throttle / 3f);
		brakePrev = brakeAnim;
		brakeAnim = Mth.lerp(0.28f, brakeAnim, brake / 3f);
		hornPrev = hornAnim;
		hornAnim = Mth.lerp(0.35f, hornAnim, hornTicks > 0 ? 1f : 0f);
	}

	/** Если соседний участок путей (site_portal/site_points) срезал y = 1..3, якорь на y = 4 восстанавливает корпус один раз. */
	private void ensureWorldgenHull(ServerLevel server) {
		CarKind k = kind();
		Direction f = facing();
		BlockPos base = railPos();
		for (CarKind.Cell cell : k.cells()) {
			BlockPos pos = CarKind.world(base, f, cell.along(), cell.up(), cell.across());
			if (!server.isLoaded(pos)) {
				return;
			}
		}
		for (CarKind.Cell cell : k.cells()) {
			BlockPos pos = CarKind.world(base, f, cell.along(), cell.up(), cell.across());
			BlockState cur = server.getBlockState(pos);
			if (cur.isAir()) {
				HullShape shape = cell.door() >= 0 && doorOpen(cell.door()) ? HullShape.DOOR_OPEN : cell.shape();
				BlockState hull = RailInit.HULL.defaultBlockState()
						.setValue(HullBlock.FACING, cell.side().resolve(f))
						.setValue(HullBlock.SHAPE, shape);
				server.setBlock(pos, hull, Block.UPDATE_CLIENTS);
			}
		}
		hullReady = true;
		setChanged();
	}

	private void syncToClients() {
		setChanged();
		if (level != null && !level.isClientSide) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	// ---------- сохранение и синхронизация ----------

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putInt("Doors", doorMask);
		tag.putBoolean("Headlight", headlight);
		tag.putInt("Throttle", throttle);
		tag.putInt("Brake", brake);
		tag.putInt("Horn", hornTicks);
		tag.putBoolean("HullReady", hullReady);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		doorMask = tag.getInt("Doors");
		headlight = tag.getBoolean("Headlight");
		throttle = Mth.clamp(tag.getInt("Throttle"), 0, 3);
		brake = Mth.clamp(tag.getInt("Brake"), 0, 3);
		hornTicks = Math.max(0, tag.getInt("Horn"));
		hullReady = tag.getBoolean("HullReady");
		if (!animSeeded) {
			for (int i = 0; i < MAX_DOORS; i++) {
				doorAnim[i] = doorPrev[i] = doorOpen(i) ? 1f : 0f;
			}
			throttleAnim = throttlePrev = throttle / 3f;
			brakeAnim = brakePrev = brake / 3f;
			hornAnim = hornPrev = hornTicks > 0 ? 1f : 0f;
			animSeeded = true;
		}
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
