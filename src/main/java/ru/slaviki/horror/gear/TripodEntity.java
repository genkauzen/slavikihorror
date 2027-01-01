package ru.slaviki.horror.gear;

import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.intruder.Feast;

/** Камера на штативе: куда смотрит, сколько заряда, чей планшет */
public class TripodEntity extends BatteryEntity {
	public static final int CAPACITY = 288000;
	/** Поле зрения объектива камеры, градусы */
	public static final int FOV = 67;
	/** Наклон по кругу, градусы вниз */
	private static final int[] TILTS = {0, 15, 30, 45, 60, 75, -60, -45, -30, -15};
	/** Крайние шаги наклона и сколько градусов в одном */
	public static final int UP = -4, DOWN = 5, TILT = 15;
	/** Ось наклона головы над полом и вынос объектива вперёд */
	public static final double PIVOT = 12.5 / 16;
	private static final double LENS = 5.5 / 16;

	public static final Set<TripodEntity> CLIENT_LIT = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private boolean light;
	private long lastPing = -100;
	private float yaw;
	private int tilt;
	private UUID tablet;
	private int number;
	/** До этого тика камеру держит чужая рука. Не сохраняется. */
	private long gripped;

	public TripodEntity(BlockPos pos, BlockState state) {
		super(Things.TRIPOD_ENTITY, 288000, pos, state);
	}

	/** Головку уже сорвал Intruder: на земле один штатив, снимать им нечего. Сохраняется, чтобы перезапуск не вернул камеру. */
	private boolean headless;

	public boolean headless() {
		return headless;
	}

	public void behead() {
		headless = true;
		light = false;
		syncLit();
		changed();
	}

	/** Столько тиков после захвата верим сцене, а не блоку: пакет о сорванной головке ещё в пути */
	private static final int TRUST = 20;

	/**
	 * Клиент: головки на штативе уже нет. age - тик сцены Feast у того, кто ест камеру в этом блоке. Позже TRUST решает сам блок:
	 * на место старой камеры могли поставить новую, и её он не держит.
	 */
	public boolean taken(float age) {
		return headless || age >= Feast.GRAB && age < Feast.GRAB + TRUST;
	}

	public float yaw() {
		return yaw;
	}

	private float seen;
	private double seenAt = -1;

	/** Клиент: куда головка повёрнута в этом кадре. Повороты приходят раз в тик-два, на экране она доезжает плавно и ближней дугой */
	public float yaw(float partial) {
		double now = level.getGameTime() + partial, step = seenAt < 0 ? 40 : Mth.clamp(now - seenAt, 0, 40);
		seen = Mth.wrapDegrees(seen + Mth.wrapDegrees(yaw - seen) * (1 - (float) Math.exp(-.6 * step)));
		seenAt = now;
		return seen;
	}

	public float pitch() {
		return TILTS[tilt];
	}

	/** Планшет, к которому привязана, null - ничья */
	public UUID tablet() {
		return tablet;
	}

	/** Номер на планшете, 0 - ничья */
	public int number() {
		return number;
	}

	public Vec3 lens() {
		return lens(worldPosition, yaw, pitch());
	}

	public static Vec3 lens(BlockPos pos, float yaw, float pitch) {
		return lens(pivot(pos), yaw, pitch);
	}

	public static Vec3 lens(Vec3 pivot, float yaw, float pitch) {
		return pivot.add(Vec3.directionFromRotation(pitch, yaw).scale(LENS));
	}

	/** Ось головы штатива в мире: за неё камеру и держат */
	public static Vec3 pivot(BlockPos pos) {
		return Vec3.atBottomCenterOf(pos).add(0, PIVOT, 0);
	}

	public void turn(float yaw) {
		this.yaw = Mth.wrapDegrees(yaw);
		changed();
	}

	/** Поворот с планшета: шаг наклона по 15 градусов, от -4 (вверх) до 5 (вниз) */
	public void aim(float yaw, int step) {
		this.yaw = Mth.wrapDegrees(yaw);
		tilt = Math.floorMod(Math.clamp(step, UP, DOWN), TILTS.length);
		changed();
	}

	public void grip(long until) {
		gripped = until;
	}

	/** Камеру держит Intruder: ни повернуть, ни зарядить, ни отвязать */
	public boolean gripped() {
		return level != null && level.getGameTime() < gripped;
	}

	/** Шаг наклона, как его понимает aim */
	public int step() {
		return Math.round(pitch() / TILT);
	}

	public void nextTilt() {
		tilt = (tilt + 1) % TILTS.length;
		changed();
	}

	void link(UUID tablet, int number) {
		this.tablet = tablet;
		this.number = number;
		changed();
	}

	/** Все изменения сразу видит и планшет: он знает о камере и тогда, когда её чанк выгружен */
	@Override
	public void changed() {
		super.changed();
		if (level instanceof ServerLevel server) {
			GearState.of(server.getServer()).update(this);
		}
	}

	public boolean light() {
		return light && works() && !headless;
	}

	public boolean toggleLight() {
		if (headless || gripped() || !works()) {
			boolean wasLit = light;
			light = false;
			syncLit();
			if (wasLit) {
				changed();
			}
			return false;
		}
		light = !light;
		syncLit();
		changed();
		if (level != null) {
			level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .45f, light ? 1.5f : 1.2f);
		}
		return light;
	}

	public boolean ping() {
		if (headless || gripped() || !works() || !(level instanceof ServerLevel server)) {
			return false;
		}
		long now = server.getGameTime();
		if (lastPing >= 0 && now - lastPing < 60) {
			return false;
		}
		lastPing = now;
		server.playSound(null, worldPosition, Things.SENSOR, SoundSource.BLOCKS, 1.0f, 1.35f);
		Noise.make(server, lens(), null, 22);
		return true;
	}

	private void syncLit() {
		if (level == null) {
			return;
		}
		if (!level.isClientSide) {
			TripodBlock.setLit(level, worldPosition, light());
		} else if (light()) {
			CLIENT_LIT.add(this);
		} else {
			CLIENT_LIT.remove(this);
		}
	}

	@Override
	public void setLevel(Level level) {
		super.setLevel(level);
		if (level.isClientSide) {
			syncLit();
		}
	}

	@Override
	public void setRemoved() {
		CLIENT_LIT.remove(this);
		super.setRemoved();
	}

	private static final int RENAME = 1200;
	/** Место ещё не названо с тех пор, как чанк загрузился */
	private boolean unnamed = true;

	void tick() {
		if (tablet != null && (unnamed || level.getGameTime() % RENAME == Math.floorMod(worldPosition.hashCode(), RENAME))) {
			unnamed = false;      // вокруг могли построить дом или поставить метку
			CamSpot.name(this);
		}
		if (light() && level.getGameTime() % 20 == 0) {
			setCharge(Math.max(0, charge() - 20));
		}
		if (light && (!works() || headless)) {
			light = false;
			syncLit();
			changed();
		}
		if (headless) {
			// его спугнули, прогнали или мир перезапустили посреди еды: исход тот же, и доводит его сам штатив
			if (!gripped()) {
				Alarms.eaten((ServerLevel) level, this);
			}
			return;
		}
		if (level.getGameTime() % 10 == Math.floorMod(worldPosition.hashCode(), 10) && tablet != null && works()) {
			Alarms.look((ServerLevel) level, this);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putBoolean("light", light);
		tag.putFloat("yaw", yaw);
		tag.putInt("tilt", tilt);
		tag.putInt("tiltDeg", (int) pitch());
		tag.putInt("number", number);
		if (headless) {
			tag.putBoolean("headless", true);
		}
		if (tablet != null) {
			tag.putUUID("tablet", tablet);
		}
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		yaw = tag.getFloat("yaw");
		if (tag.contains("tiltDeg")) {
			tilt = Math.floorMod(Math.clamp(Math.round(tag.getInt("tiltDeg") / (float) TILT), UP, DOWN), TILTS.length);
		} else {
			int[] old = {0, 15, 30, 45, -30, -15};
			tilt = Math.floorMod(old[Math.floorMod(tag.getInt("tilt"), old.length)] / TILT, TILTS.length);
		}
		number = tag.getInt("number");
		headless = tag.getBoolean("headless");
		light = tag.getBoolean("light");
		if (level != null && level.isClientSide) {
			syncLit();
		}
		tablet = tag.hasUUID("tablet") ? tag.getUUID("tablet") : null;
	}
}
