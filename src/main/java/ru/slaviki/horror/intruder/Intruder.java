package ru.slaviki.horror.intruder;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.DynamicGameEventListener;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ru.slaviki.horror.intruder.path.Bulk;
import ru.slaviki.horror.api.Thin;
import ru.slaviki.horror.home.SlowDoors;

/**
 * Тело. Что делать, решает текущий трюк (Act), здесь только ходьба, осанка, взгляд и звук шагов.
 * В мир не сохраняется: появляется и уходит по решению Director.
 */
public class Intruder extends PathfinderMob implements ru.slaviki.horror.api.Threats.Masked {
	/** Шаг: столько блоков на одну ногу, как у игрока */
	private static final float STEP = 1 / .6f;
	private static final byte TAP = 70;

	private static final EntityDataAccessor<Float> BEND = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Boolean> HIDE = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Float> PEEK = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> KNOCK_Y = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.FLOAT);
	/** Нижний край окна, к которому припал, над ступнями */
	/** Жест и высота вещи, с которой возится */
	private static final EntityDataAccessor<Byte> GESTURE = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Float> GESTURE_Y = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.FLOAT);
	/** Камера, которую он сейчас ест, и тик мира, с которого идёт Feast. Приходит вместе с телом, поэтому опоздавший зритель видит ту же секунду сцены */
	private static final EntityDataAccessor<Optional<BlockPos>> FEAST = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
	private static final EntityDataAccessor<Long> FEAST_FROM = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.LONG);
	private static final EntityDataAccessor<Float> SILL = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> JAW = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> TILT = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Byte> STEPS = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BYTE);

	/** Чьим лицом прикидывается */
	private static final EntityDataAccessor<Optional<UUID>> MIMIC = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.OPTIONAL_UUID);
	/** Слои скина того, кем прикидывается, старший бит - левша */
	private static final EntityDataAccessor<Byte> LAYERS = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BYTE);
	/** Облик шахты */
	private static final EntityDataAccessor<Boolean> PIT = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	/** В ботинках: обычно босиком, на лапах */
	private static final EntityDataAccessor<Boolean> SHOD = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	/** Во что одет сейчас: обычно ни во что */
	public enum Guise { NONE, SNOW, SANTA, HARE, RIME }

	private static final EntityDataAccessor<Byte> GUISE = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BYTE);
	/** Висит на ветке вниз головой */
	private static final EntityDataAccessor<Boolean> HANG = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	/** Место в машине: вправо, вверх, вперёд от её середины */
	private static final EntityDataAccessor<Vector3f> SEAT = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.VECTOR3);
	private static final EntityDataAccessor<Boolean> HOLD = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> CLIMB = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);

	/** Стоит чучелом, руки в стороны */
	private static final EntityDataAccessor<Boolean> CROSS = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> CRAWL = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Vector3f> GRIP = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.VECTOR3);
	private static final Vector3f LOOSE = new Vector3f(0, -9999, 0);

	/** Тянет руки к тому, за кем бежит */
	private static final EntityDataAccessor<Boolean> REACH = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	/** Характер походки, Gait.Manner */
	private static final EntityDataAccessor<Byte> MANNER = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BYTE);
	/** Что изображает лицо, Mood, и точка, на которую смотрят глаза: голова приходит туда позже */
	private static final EntityDataAccessor<Byte> MOOD = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Vector3f> GAZE = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.VECTOR3);
	/** Дыхание: 0 - затаил, 1 - спокойное, 2 - набегался */
	/** Сейчас звучит чужой голос из его рта: над маской горит тот же значок голосового чата, что и над живым */
	private static final EntityDataAccessor<Boolean> TALKS = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Float> BREATH = SynchedEntityData.defineId(Intruder.class, EntityDataSerializers.FLOAT);

	/** Как звучат шаги */
	public enum Steps { SILENT, PLAYER, HEAVY }

	/** Походка: множитель к скорости. Скорость моба растёт квадратично, поэтому 1.5 - это уже вдвое быстрее шага. */
	public static final double CREEP = .62;
	public static final double WALK = .95;
	public static final double RUN = 1.55;

	private final Senses senses = new Senses(this);
	private final ru.slaviki.horror.intruder.path.Guide guide = new ru.slaviki.horror.intruder.path.Guide(this);
	private final DynamicGameEventListener<Senses> ears = new DynamicGameEventListener<>(senses);
	private Act act;
	private float wantBend;
	private Vec3 lookAt;
	private float lookSpeed = 8;

	/** Только на клиенте: как он ставит ноги и поворачивает тело */
	private final Gait gait = new Gait();
	private final Gait.In footing = new Gait.In();
	private int flying;
	private float twist;

	public Gait gait() {
		return gait;
	}

	/** Клиент: ногами распоряжается сама поза, а не походка */
	public boolean posed() {
		return footing.posed;
	}
	/** Клиент: на сколько видимое тело ниже или выше настоящего, пока оно плавно въезжает на ступеньку */
	private double sunk, sunkO;

	public double sunk(float partial) {
		return Mth.lerp(partial, sunkO, sunk);
	}

	/** Тело едет по средней высоте земли вокруг: на подъёме начинает подниматься заранее, а не догоняет ступеньку */
	private void ride() {
		sunkO = sunk;
		if (climbs() || isNoGravity() || mimic() != null || Math.abs(getY() - yo) > 1.3) {
			sunk = 0;
			return;
		}
		if (!onGround()) {
			sunk *= .7;
			return;
		}
		double sum = 0, reach = Math.min(1, .35 + gait.speed * .5), rise = 0;
		for (int i = -3; i <= 3; i++) {
			double far = reach * i / 3, top = floor(level(), getX() + gait.goX * far, getY(), getZ() + gait.goZ * far);
			sum += top;
			rise += Math.signum(i) * top;
		}
		// чуть выше средней линии на подъёме: колено не уходит в край блока
		double want = getY() + sum / 7 + Math.max(0, Math.min(.18, rise * .06));
		double was = yo + sunk;
		sunk = Mth.clamp(was + (want - was) * .75 - getY(), -.9, .9);
	}

	/** Верх ближайшего к y пола, относительно y; ямы глубже блока и стены выше блока не считаются */
	public static float floor(Level level, double x, double y, double z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int base = Mth.floor(y + 1.05);
		for (int by = base; by >= base - 3; by--) {
			pos.set(Mth.floor(x), by, Mth.floor(z));
			var shape = level.getBlockState(pos).getCollisionShape(level, pos);
			if (!shape.isEmpty()) {
				// У ступени и края люка высота зависит от точки под подошвой. Для оси Y порядок координат Z, X.
				double top = by + shape.max(net.minecraft.core.Direction.Axis.Y, z - pos.getZ(), x - pos.getX()) - y;
				if (top == Double.NEGATIVE_INFINITY) continue;
				return top > 1.1 || top < -1.2 ? 0 : (float) top;
			}
		}
		return 0;
	}

	public int tapAt = -100;
	/** Больше не оставляет следов: ушёл не по земле */
	public boolean traceless;

	public Intruder(EntityType<? extends Intruder> type, Level level) {
		super(type, level);
		moveControl = new Walk(this);
		// обычный LookControl каждый тик обнуляет наклон головы и поворачивает её обратно: взглядом управляет только head()
		lookControl = new net.minecraft.world.entity.ai.control.LookControl(this) {
			@Override
			public void tick() {
			}
		};
		setPathfindingMalus(PathType.LEAVES, 2);
		setPathfindingMalus(PathType.WATER, 6);
		setPathfindingMalus(PathType.UNPASSABLE_RAIL, 0);       // рельсы в шахте ему не преграда
		setPathfindingMalus(PathType.DANGER_FIRE, 8);
	}

	public static AttributeSupplier.Builder attributes() {
		return Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, .3).add(Attributes.FOLLOW_RANGE, 96)
				.add(Attributes.STEP_HEIGHT, 1.05).add(Attributes.KNOCKBACK_RESISTANCE, 1)
				.add(Attributes.WATER_MOVEMENT_EFFICIENCY, .85)       // в воде бредёт, а не вязнет: озеро задерживает, но не спасает
				.add(Attributes.MAX_HEALTH, 200);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(BEND, 0f).define(HIDE, false).define(FEAST, Optional.empty()).define(FEAST_FROM, 0L).define(PEEK, 0f).define(KNOCK_Y, 0f).define(SILL, 0f).define(JAW, 0f).define(TILT, 0f).define(STEPS, (byte) 1).define(GESTURE, (byte) 0).define(GESTURE_Y, 1f)
				.define(MIMIC, Optional.empty()).define(LAYERS, (byte) 0x7F).define(PIT, false).define(SHOD, false).define(GUISE, (byte) 0).define(HANG, false).define(HOLD, false).define(CLIMB, false).define(CRAWL, false).define(CROSS, false).define(REACH, false).define(MANNER, (byte) 0).define(MOOD, (byte) 0).define(GAZE, LOOSE).define(BREATH, 1f).define(GRIP, LOOSE).define(TALKS, false).define(SEAT, new Vector3f());
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(1, new OpenDoorGoal(this, true) {
			@Override
			public void start() {
				if (doorway > 0 || !opens()) {
					return;
				}
				if (level() instanceof ServerLevel server && ru.slaviki.horror.api.Locks.locked(server,
						level().getBlockState(doorPos).getOptionalValue(net.minecraft.world.level.block.DoorBlock.HALF).orElse(null) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER ? doorPos.below() : doorPos)) {
					return;
				}
				// крадётся - открывает медленно, несётся - вышибает. В обоих случаях ждёт створку, а не идёт сквозь неё
				if (mimic() != null) {
					super.start();       // в чужом облике открывает, как все: сразу и со щелчком
					return;
				}
				boolean fast = getDeltaMovement().horizontalDistance() > .2 || reaches();
				int ticks = fast ? 4 : 34;
				if (level() instanceof ServerLevel server && SlowDoors.open(server, doorPos, Intruder.this, ticks)) {
					doorway = fast ? 2 : 28;
					if (fast) {
						server.playSound(null, doorPos, IntruderSounds.KNOCK_WOOD, SoundSource.HOSTILE, 1.8f, .6f);
					} else {
						raiseHand((float) (doorPos.getY() + 1 - getY()));
					}
				} else if (!(level().getBlockState(doorPos).getBlock() instanceof net.minecraft.world.level.block.DoorBlock door) || !door.isOpen(level().getBlockState(doorPos))) {
					super.start();
				}
			}

			@Override
			public void stop() {
				// не закрывает: ванильная цель захлопывала дверь прямо перед ним, пока он ждал створку. И открытая дверь утром - его след
			}
		});
	}

	/** Можно ли ему сейчас открывать двери: решает сцена */
	public boolean opens() {
		return act == null || act.opensDoors();
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		GroundPathNavigation navigation = new GroundPathNavigation(this, level) {
			private Bulk bulk = Bulk.NONE;
			private boolean again;

			@Override
			public void tick() {
				if (again && canUpdatePath()) {
					again = false;
					recomputePath();
				}
				super.tick();
			}

			@Override
			protected net.minecraft.world.level.pathfinder.PathFinder createPathFinder(int most) {
				// ваниль видит форму только в середине клетки и вела бы его сквозь борт вагона
				nodeEvaluator = new net.minecraft.world.level.pathfinder.WalkNodeEvaluator() {
					private boolean bumps(net.minecraft.world.level.pathfinder.Node from, net.minecraft.world.level.pathfinder.Node to) {
						return bulk.fills(to.x, to.y, to.z) || from.x != to.x && from.z != to.z && bulk.fills((from.x + to.x + 1) / 2., to.y, (from.z + to.z + 1) / 2.);
					}

					@Override
					public int getNeighbors(net.minecraft.world.level.pathfinder.Node[] out, net.minecraft.world.level.pathfinder.Node from) {
						int count = super.getNeighbors(out, from), kept = 0;
						BlockPos here = from.asBlockPos();
						for (int i = 0; i < count; i++) {
							if (!Thin.blocks(level, here, Integer.signum(out[i].x - from.x), Integer.signum(out[i].z - from.z), canOpenDoors()) && !bumps(from, out[i])) {
								out[kept++] = out[i];
							}
						}
						return kept;
					}
				};
				nodeEvaluator.setCanPassDoors(true);
				return new net.minecraft.world.level.pathfinder.PathFinder(nodeEvaluator, most);
			}

			@Override
			protected Path createPath(java.util.Set<BlockPos> targets, int margin, boolean above, int close, float range) {
				nodeEvaluator.setCanOpenDoors(opens());
				bulk = targets.isEmpty() || !(level instanceof ServerLevel server) ? Bulk.NONE
						: Bulk.around(server, position(), 24, Vec3.atBottomCenterOf(targets.iterator().next()));
				return super.createPath(targets, margin, above, close, range);
			}

			@Override
			public void recomputePath() {
				// дорогой Проводника правит он сам: ваниль проложила бы её заново напрямик, через открытое место
				if (guide != null && guide.leads()) {
					guide.changed();
				} else if (!canUpdatePath()) {
					again = true;      // соскальзывает с приступки: из воздуха ваниль дороги не найдёт и забудет ту, что есть
				} else {
					super.recomputePath();
				}
			}
		};
		navigation.setCanOpenDoors(true);
		navigation.setCanPassDoors(true);
		navigation.setCanFloat(true);
		navigation.setMaxVisitedNodesMultiplier(3);      // он один на весь мир: пусть ищет дорогу втрое тщательнее
		return navigation;
	}

	@Override
	protected BodyRotationControl createBodyControl() {
		// тело поворачивается за ногами, голова живёт отдельно
		return new BodyRotationControl(this) {
			@Override
			public void clientTick() {
				if (!level().isClientSide) {
					yBodyRot = Mth.approachDegrees(yBodyRot, getYRot(), 16);      // на клиенте тело поворачивает Gait
				}
			}
		};
	}

	// ---------- что видит трюк ----------

	/** Ведёт по местности так, чтобы не видели */
	public ru.slaviki.horror.intruder.path.Guide guide() {
		return guide;
	}

	public Senses senses() {
		return senses;
	}

	public void perform(Act act) {
		this.act = act;
	}

	public Act act() {
		return act;
	}

	private Gait.Manner asked;
	private int hurtUntil;

	/** Трюк просит особую походку, null - по обстоятельствам */
	public void manner(Gait.Manner manner) {
		asked = manner;
	}

	/** Ослепило или оглушило: столько тиков уходит боком, закрываясь плечом */
	public void wound(int ticks) {
		hurtUntil = tickCount + ticks;
	}

	public boolean wounded() {
		return tickCount < hurtUntil;
	}

	public Gait.Manner manner() {
		return Gait.Manner.values()[entityData.get(MANNER)];
	}

	/** Походка выдаёт, что у него на уме */
	private void carriage() {
		boolean goes = !getNavigation().isDone();
		double pace = moveControl.getSpeedModifier();
		Gait.Manner now = wounded() ? Gait.Manner.HURT : asked != null ? asked : reaches() || goes && steps() == Steps.HEAVY && pace >= RUN && lookAt != null ? Gait.Manner.HUNT
				: steps() == Steps.SILENT && goes && pace <= CREEP * 1.3 ? Gait.Manner.SNEAK : goes || manner() == Gait.Manner.HURT || manner() == Gait.Manner.YOURS ? Gait.Manner.OWN : manner();
		if (now != manner()) {
			entityData.set(MANNER, (byte) now.ordinal());
		}
	}

	private Mood face;
	private int pleased, met;

	/** Трюк просит особое лицо, null - по обстоятельствам */
	public void mood(Mood mood) {
		face = mood;
	}

	public Mood mood() {
		return Mood.values()[entityData.get(MOOD)];
	}

	/** Напугал, украл, съел: доволен. Лицо покажет это на секунду позже, чем надо */
	public void pleased() {
		pleased = tickCount + 20 * 5;
	}

	/** Куда смотрят глаза, null - никуда */
	public Vector3f gazing() {
		Vector3f gaze = entityData.get(GAZE);
		return gaze.y < -9000 ? null : gaze;
	}

	/** Лицо и глаза по обстоятельствам. Раз в четыре тика: мимика медленная */
	private void features() {
		if (tickCount % 4 != 0) {
			return;
		}
		Player near = level().getNearestPlayer(this, 14);
		// смотрит именно на человека, а не мимо
		met = near != null && lookAt != null && lookAt.distanceToSqr(near.getEyePosition()) < 4 && !near.isSpectator() ? met + 4 : 0;
		boolean stands = getNavigation().isDone();
		Mood now = holdsVictim() || jaw() > .9f ? Mood.SCREAM : manner() == Gait.Manner.HUNT || manner() == Gait.Manner.HURT || jaw() > .55f ? Mood.ANGRY
				: tickCount < pleased ? Mood.PLEASED : face != null ? face
				: met > 20 * 7 && stands && distanceTo(near) < 7 ? Mood.WEARS : met > 20 * 3 ? Mood.STUDY : met > 0 ? Mood.KNOWN
				: stands && lookAt == null && steps() == Steps.SILENT ? Mood.LISTEN : Mood.EMPTY;
		if (now != mood()) {
			entityData.set(MOOD, (byte) now.ordinal());
		}
		Vector3f gaze = entityData.get(GAZE);
		if (lookAt == null ? gaze.y > -9000 : gaze.y < -9000 || gaze.distanceSquared((float) lookAt.x, (float) lookAt.y, (float) lookAt.z) > .06f) {
			entityData.set(GAZE, lookAt == null ? LOOSE : lookAt.toVector3f());
		}
	}

	/** 0 - во весь рост, 1 - сложиться. Под низким потолком согнётся и сам. */
	public void bend(float bend) {
		wantBend = bend;
	}

	/** Поза видения на клиенте: там некому сгибаться постепенно */
	public void stoop(float bend) {
		entityData.set(BEND, bend);
	}

	public float bend() {
		return entityData.get(BEND);
	}

	public void hide(boolean hide) {
		entityData.set(HIDE, hide);
	}

	public boolean hides() {
		return entityData.get(HIDE);
	}

	/** -1..1, плюс - в его левую сторону */
	public void peek(float peek) {
		entityData.set(PEEK, peek);
	}

	public float peek() {
		return entityData.get(PEEK);
	}

	/** Поднять руку на высоту y над землёй, 0 - опустить */
	public void raiseHand(float y) {
		entityData.set(KNOCK_Y, y);
	}

	/** y - высота вещи над ступнями, для жестов у вещи */
	public void gesture(Gesture gesture, float y) {
		entityData.set(GESTURE, (byte) gesture.ordinal());
		entityData.set(GESTURE_Y, y);
	}

	public void gesture(Gesture gesture) {
		gesture(gesture, 1);
	}

	public Gesture gesture() {
		return Gesture.values()[entityData.get(GESTURE)];
	}

	public float gestureY() {
		return entityData.get(GESTURE_Y);
	}

	public float knockY() {
		return entityData.get(KNOCK_Y);
	}

	/** Положить ладонь на стекло, y - нижний край окна над ступнями, 0 - убрать */
	public void press(float y) {
		entityData.set(SILL, y);
	}

	public float sill() {
		return entityData.get(SILL);
	}

	/** Сервер: начать сцену с камерой в этом блоке, null - закончить */
	public void feast(BlockPos camera) {
		entityData.set(FEAST_FROM, level().getGameTime());
		entityData.set(FEAST, Optional.ofNullable(camera));
	}

	/** Какую камеру ест, null - никакую */
	public BlockPos feasts() {
		return entityData.get(FEAST).orElse(null);
	}

	private double feastRaw = Double.NaN, feastLag;
	private long feastOf;

	/**
	 * Тик сцены Feast, -1 - сцены нет. Часы мира раз в секунду поправляет сервер: поправка расходится плавно, а не рывком.
	 * На клиенте звать только с долей тика этого кадра или с нулём в конце тика: шаг времени назад он примет за поправку.
	 */
	public float feastAge(float partial) {
		if (feasts() == null) {
			feastRaw = Double.NaN;
			return -1;
		}
		long from = entityData.get(FEAST_FROM);
		double now = level().getGameTime() - from + partial;
		if (!level().isClientSide) {
			return (float) now;
		}
		if (Double.isNaN(feastRaw) || feastOf != from) {
			feastLag = 0;
		} else {
			double step = now - feastRaw;
			if (step < 0 && step > -1.5) {      // второй проход рендера за тот же кадр, часы мира ни при чём
				return (float) Math.max(0, now + feastLag);
			}
			if (step < 0 || step > 2) {
				feastLag = Math.abs(step) > 40 ? 0 : feastLag - step;
			}
			feastLag *= Math.exp(-Mth.clamp(step, 0, 2) * .08);
		}
		feastOf = from;
		feastRaw = now;
		return (float) Math.max(0, now + feastLag);
	}

	public void tap() {
		level().broadcastEntityEvent(this, TAP);
	}

	public void face(float jaw, float tilt) {
		entityData.set(JAW, jaw);
		entityData.set(TILT, tilt);
	}

	public float jaw() {
		return entityData.get(JAW);
	}

	public float tilt() {
		return entityData.get(TILT);
	}

	public void steps(Steps steps) {
		entityData.set(STEPS, (byte) steps.ordinal());
	}

	public Steps steps() {
		return Steps.values()[entityData.get(STEPS)];
	}

	/** null - своё лицо */
	public void mimic(UUID player) {
		if (player == null && mimic() != null) {
			dress(null);
		}
		entityData.set(MIMIC, Optional.ofNullable(player));
		// человек на ступеньку запрыгивает, а не перетекает через неё
		getAttribute(Attributes.STEP_HEIGHT).setBaseValue(player == null ? 1.05 : .6);
	}

	private int talksTo;

	/** Говорит чужим голосом столько тиков */
	public void talks(int ticks) {
		if (mimic() != null && ticks > 0) {
			talksTo = tickCount + ticks;
			entityData.set(TALKS, true);
		}
	}

	public boolean talking() {
		return entityData.get(TALKS);
	}

	/** Стать этим человеком целиком: лицо, слои скина, броня и то, что у него сейчас в руках */
	public void disguise(ServerPlayer as) {
		mimic(as.getUUID());
		int layers = as.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? 0x80 : 0;
		for (net.minecraft.world.entity.player.PlayerModelPart part : net.minecraft.world.entity.player.PlayerModelPart.values()) {
			layers |= as.isModelPartShown(part) ? part.getMask() : 0;
		}
		entityData.set(LAYERS, (byte) layers);
		dress(as);
	}

	/** Обувается только там, где его никто не видит: на глазах ботинки не появляются */
	public void shoes(boolean on) {
		entityData.set(SHOD, on);
	}

	public boolean shod() {
		return entityData.get(SHOD);
	}

	public void guise(Guise guise) {
		entityData.set(GUISE, (byte) guise.ordinal());
	}

	public Guise guise() {
		return Guise.values()[entityData.get(GUISE)];
	}

	public byte layers() {
		return entityData.get(LAYERS);
	}

	private void dress(ServerPlayer as) {
		boolean silent = isSilent();
		setSilent(true);      // иначе броня щёлкнет, будто её только что надели
		for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
			if (slot != net.minecraft.world.entity.EquipmentSlot.BODY) {
				setItemSlot(slot, as == null ? net.minecraft.world.item.ItemStack.EMPTY : as.getItemBySlot(slot).copy());
			}
		}
		setSilent(silent);
		ru.slaviki.horror.wear.Wear.disguise(this, as);
	}

	@Override
	public boolean masked() {
		return mimic() != null;
	}

	public UUID mimic() {
		return entityData.get(MIMIC).orElse(null);
	}

	public void pit(boolean pit) {
		entityData.set(PIT, pit);
	}

	public boolean pit() {
		return entityData.get(PIT);
	}

	/** Держит жертву перед лицом */
	public void hold(boolean hold) {
		entityData.set(HOLD, hold);
	}

	public boolean holdsVictim() {
		return entityData.get(HOLD);
	}

	public boolean climbs() {
		return entityData.get(CLIMB);
	}

	/** Сидит на ветке: листва под ним держит */
	public void perch(boolean perch) {
		setNoGravity(perch);
		if (perch) {
			setDeltaMovement(0, 0, 0);
			noPhysics = false;
			entityData.set(CLIMB, false);
			entityData.set(GRIP, LOOSE);
		}
	}

	/** На сколько лицо висящего выше его координаты и сколько он занимает вверх */
	public static final double HUNG_EYES = .22, HUNG = 3.7;

	/** Повис вниз головой: ноги держатся за ветку, глаза на HUNG_EYES выше координаты */
	public void hang(boolean hang) {
		entityData.set(HANG, hang);
		if (hang) {
			perch(true);
			entityData.set(BEND, 0f);
			wantBend = 0;
		}
	}

	public boolean hangs() {
		return entityData.get(HANG);
	}

	/** Ползёт на четвереньках, а не идёт на корточках: в шахте и когда несётся под низким потолком */
	public void crawl(boolean crawl) {
		entityData.set(CRAWL, crawl);
	}

	public void cross(boolean cross) {
		entityData.set(CROSS, cross);
	}

	/** Стоит у створки и ждёт: это не застрял */
	public boolean waitsDoor() {
		return doorway > 0;
	}

	public boolean crossed() {
		return entityData.get(CROSS);
	}

	public void reach(boolean reach) {
		entityData.set(REACH, reach);
	}

	public boolean reaches() {
		return entityData.get(REACH);
	}

	private float tired;
	/** Клиент: где он сейчас между вдохом и выдохом и насколько глубоко дышит */
	private float air, airO, deep = 1, deepO = 1;

	/** Сервер: бег сбивает дыхание, прячась он дышит еле слышно, а иногда замирает совсем */
	private void lungs() {
		tired = Mth.clamp(tired + (getDeltaMovement().horizontalDistance() > .24 ? .012f : -.0022f), 0, 1);
		boolean lurks = hides() || crossed() || holdsStill();
		float want = crossed() ? 0 : !lurks ? 1 + tired : (tickCount / 90 + getId()) % 3 == 0 && tired < .5f ? 0 : .45f + tired;
		float now = entityData.get(BREATH);
		if (Math.abs(now - want) > .04f || want == 0 && now != 0) {
			entityData.set(BREATH, want == 0 && now < .05f ? 0 : Mth.approach(now, want, .05f));
		}
	}

	private boolean holdsStill() {
		return isNoGravity() || getNavigation().isDone() && bend() > .5f;
	}

	/** Клиент: дыхание только видно по груди, звука нет - так решил человек */
	private void breathe() {
		float breath = entityData.get(BREATH);
		airO = air;
		deepO = deep;
		deep += (breath - deep) * .12f;
		air += Mth.lerp(Math.max(0, deep - 1), .011f, .034f) * Math.min(1, deep * 2);
	}

	/** -1..1: выдохнул или вдохнул, с учётом глубины */
	public float lungs(float partial) {
		float at = Mth.lerp(partial, airO, air), size = Mth.lerp(partial, deepO, deep);
		return -Mth.cos(at * Mth.TWO_PI) * (size < 1 ? .55f * size : .55f + .45f * (size - 1));
	}

	public boolean crawls() {
		return entityData.get(CRAWL) || pit();
	}

	/** Край, за который держится, null - ещё не ухватился */
	public Vector3f grip() {
		Vector3f grip = entityData.get(GRIP);
		return grip.y < -9000 ? null : grip;
	}

	private int hauled;

	/**
	 * Залезть на край: встал вплотную, протянул руки, подтянулся, перевалился, встал. true - стоит наверху.
	 * Ведёт тело сам, без столкновений: путь проверен в Ledge, а физика застревала под свесом.
	 */
	public boolean haul(Ledge ledge) {
		getNavigation().stop();
		Vec3 in = Vec3.atLowerCornerOf(ledge.in().getNormal());
		turnTo(ledge.grip().add(in), 24);
		if (!climbs()) {
			Vec3 way = ledge.foot().subtract(position()).multiply(1, 0, 1);
			if (way.length() > .12) {
				setDeltaMovement(way.normalize().scale(Math.min(.12, way.length())).add(0, getDeltaMovement().y, 0));
				return false;
			}
			if (Math.abs(Mth.wrapDegrees(getYRot() - ledge.in().toYRot())) > 20) {
				return false;
			}
			hauled = 0;
			noPhysics = true;
			setNoGravity(true);
			entityData.set(GRIP, ledge.grip().toVector3f());
			entityData.set(CLIMB, true);
		}
		hauled++;
		if (!Sight.standable(level(), BlockPos.containing(ledge.top()))) {
			letGo();      // край застроили, пока лез: срывается, а не встаёт в блок
			return false;
		}
		double left = ledge.grip().y - getY();
		// сперва берётся за край, рывок посередине, наверху тяжело
		double rise = hauled < 9 ? 0 : left > Ledge.REACH ? .13 : left > 1.2 ? Math.min(.17, .05 + (hauled - 9) * .012) : .10;
		double over = left < .95 ? .085 : 0;
		Vec3 next = position().add(0, Math.min(rise, Math.max(0, left)), 0);
		double past = next.subtract(ledge.grip()).dot(in);
		next = next.add(in.scale(Math.min(over, Math.max(0, .5 - past))));
		setDeltaMovement(next.subtract(position()));
		if (left < .02 && past > .42) {
			letGo();
			setPos(ledge.top().x, ledge.top().y, ledge.top().z);
			setDeltaMovement(Vec3.ZERO);
			entityData.set(BEND, .7f);      // наверху ещё согнут, распрямляется сам
			return true;
		}
		return false;
	}

	/** Отпустить стену: дальше обычная физика */
	public void letGo() {
		noPhysics = false;
		setNoGravity(false);
		entityData.set(CLIMB, false);
		entityData.set(GRIP, LOOSE);
	}

	/** Лезет по стволу или шахте лестницы прямо вверх. true - на месте. Сквозь листву проходит, сквозь блоки нет. */
	public boolean climb(Vec3 top) {
		getNavigation().stop();
		Vec3 way = top.subtract(position());
		if (way.lengthSqr() < .1) {
			letGo();
			return true;
		}
		setNoGravity(true);
		entityData.set(CLIMB, true);
		turnTo(top, 14);
		Vec3 aside = way.multiply(1, 0, 1);
		// сначала вверх у стены, потом вбок
		setDeltaMovement(way.y > 0 ? new Vec3(0, Math.min(.17, way.y + .01), 0) : aside.normalize().scale(Math.min(.16, aside.length())).add(0, Math.max(way.y, -.1), 0));
		if (way.y > 0 && verticalCollision && !onGround()) {
			setDeltaMovement(aside.normalize().scale(-.1));      // упёрся, отходит от стены
		}
		return false;
	}

	public void look(Vec3 point, float degreesPerTick) {
		lookAt = point;
		lookSpeed = degreesPerTick;
	}

	/** Повернуться всем телом */
	public void turnTo(Vec3 point, float degreesPerTick) {
		float want = (float) Math.toDegrees(Mth.atan2(point.z - getZ(), point.x - getX())) - 90;
		setYRot(Mth.approachDegrees(getYRot(), want, degreesPerTick));
	}

	/** Глаза там же, где на модели: выше двери, когда стоит, и у земли, когда сложился */
	public Vec3 eyes() {
		if (mimic() != null) {
			return position().add(0, 1.62, 0);
		}
		if (hangs()) {
			return position().add(0, HUNG_EYES, 0).add(Vec3.directionFromRotation(0, yBodyRot).scale(.42));
		}
		float bend = bend();
		Vec3 forward = Vec3.directionFromRotation(0, yBodyRot);
		Vec3 left = new Vec3(forward.z, 0, -forward.x);
		Vec3 neck = position().add(0, EyeHeight.at(bend), 0);
		Vec3 eyes = neck.add(forward.scale(key(bend, .42, 1.02, 1.10, 1.10, 1.05))).add(left.scale(outward()));
		if (!level().isClientSide) {
			// согнулся лицом к стене: глаза оказались бы в камне, и он бы ослеп
			for (int i = 3; i >= 0 && buried(eyes); i--) {
				eyes = neck.add(forward.scale(i * .25));
			}
		}
		return eyes;
	}

	private boolean buried(Vec3 point) {
		BlockPos pos = BlockPos.containing(point);
		return level().getBlockState(pos).isSuffocating(level(), pos);
	}

	/** На сколько видимый глаз сбоку от середины ствола: при .6 он как раз за краем */
	private double outward() {
		double out = Math.abs(peek());
		return out < .05 ? 0 : Math.signum(peek()) * (out < .5 ? out : Mth.map(out, .6, 1, .60, .98));
	}

	public Vec3 gaze() {
		return Vec3.directionFromRotation(getXRot(), getYHeadRot());
	}

	/** От падения ему ничего не бывает, поэтому с крыши просто спрыгивает */
	@Override
	public int getMaxFallDistance() {
		return 9;
	}

	/** false - дороги нет */
	public boolean go(Vec3 to, double pace) {
		BlockPos feet = Sight.feet(level(), to);
		Path path = getNavigation().createPath(feet, 0);
		if (path == null || path.getEndNode() == null || path.getEndNode().asBlockPos().distSqr(feet) > 5) {
			return false;
		}
		return getNavigation().moveTo(path, pace);
	}

	/** До какого тика он помнит, что зацепился плечом */
	private int shoulder;

	/** Туда не дойти, но можно подойти ближе: к берегу, к краю. false - ближе уже некуда */
	public boolean approach(Vec3 to, double pace) {
		Path path = getNavigation().createPath(Sight.feet(level(), to), 0);
		return path != null && path.getEndNode() != null && Vec3.atBottomCenterOf(path.getEndNode().asBlockPos()).distanceTo(to) < position().distanceTo(to) - 1.5
				&& getNavigation().moveTo(path, pace);
	}

	/**
	 * Путь проложен по клеткам, и если идти от клетки к клетке, корпус мотает на 45 градусов. Живой идёт напрямик:
	 * берём самую дальнюю клетку, до которой пол ровный и ничего не мешает. null - идти как проложено.
	 */
	private Vec3 straight() {
		Path path = getNavigation().getPath();
		if (path == null || path.isDone() || !onGround()) {
			return null;
		}
		int now = path.getNextNodeIndex();
		for (int i = Math.min(now + 6, path.getNodeCount() - 1); i > now; i--) {
			Vec3 to = path.getEntityPosAtNode(this, i);
			if (open(to) && guide.cuts(position(), to)) {
				path.setNextNodeIndex(i);
				return to;
			}
		}
		// зацепился плечом за косяк: сперва обратно к той клетке, куда пройти можно
		if (horizontalCollision) {
			shoulder = tickCount + 8;      // не на один тик, иначе мнётся у косяка: шаг назад, шаг вперёд
		}
		for (int i = now; shoulder > tickCount && i >= 0; i--) {
			Vec3 to = path.getEntityPosAtNode(this, i);
			if (to.subtract(position()).horizontalDistanceSqr() > .002 && open(to, .01)) {
				path.setNextNodeIndex(i);
				return to;
			}
		}
		return null;
	}

	private boolean open(Vec3 to) {
		return open(to, .03);      // с запасом: два сантиметра столба в углу держали его полминуты
	}

	/** spare - запас по бокам. В проходе вагона от плеча до борта чуть больше сантиметра, с обычным запасом он бы туда не вернулся */
	private boolean open(Vec3 to, double spare) {
		Vec3 way = to.subtract(position()).multiply(1, 0, 1);
		int steps = Mth.ceil(way.length() / .5);
		AABB body = getBoundingBox().inflate(spare, -.02, spare);
		double up = 0;      // высота земли относительно ног: на холм идёт так же прямо, как по ровному
		for (int i = 1; i <= steps; i++) {
			AABB there = body.move(way.scale((double) i / steps)).move(0, up, 0);
			double rise = 0;
			while (rise <= 1 && !level().noCollision(this, there.move(0, rise, 0))) {
				rise += .5;
			}
			if (rise > 1) {
				return false;
			}
			there = there.move(0, rise, 0);
			up += rise;
			// опора нужна под серединой тела: идти по кромке ямы, держась краем подошвы, нельзя
			AABB sole = there.deflate(there.getXsize() * .35, 0, there.getZsize() * .35);
			double fall = 0;
			while (fall < 1.5 && level().noCollision(this, sole.move(0, -fall - .25, 0))) {
				fall += .25;
			}
			if (fall >= 1.5 || level().containsAnyLiquid(there.move(0, -fall, 0))) {
				return false;
			}
			up -= fall;
		}
		return Math.abs(getY() + up - to.y) < .6;
	}

	/** Держаться точки без отставания: за стволом сантиметры решают, видно его или нет */
	public void cling(Vec3 to, double blocksPerTick) {
		Vec3 way = to.subtract(position()).multiply(1, 0, 1);
		double distance = way.length();
		if (distance > .005) {
			Vec3 step = way.scale(Math.min(blocksPerTick, distance * .85) / distance);
			setDeltaMovement(step.x, getDeltaMovement().y, step.z);
		}
	}

	/** Переступить на место с точностью до пары сантиметров, не поворачиваясь: шаг, а не скольжение */
	public void shuffle(Vec3 to, double blocksPerTick) {
		Vec3 way = to.subtract(position()).multiply(1, 0, 1);
		double distance = way.length();
		if (distance > .02) {
			Vec3 step = way.scale(Math.min(blocksPerTick, distance * .35) / distance);
			setDeltaMovement(step.x, getDeltaMovement().y, step.z);
		}
	}

	// ---------- жизнь ----------

	@Override
	protected void customServerAiStep() {
		long since = System.nanoTime();
		think((ServerLevel) level());
		if (!isRemoved() && (tickCount + getId()) % 20 == 0) {
			DoorTease.tick((ServerLevel) level(), this);
		}
		Budget.spent(Budget.Part.WHOLE, getServer().getTickCount(), since);
	}

	/** Двери вагона и других сооружений: открывает ту, сквозь которую сейчас идёт дорога */
	private void slides(ServerLevel level) {
		Path path = getNavigation().getPath();
		if (path == null || path.isDone() || !opens()) {
			return;
		}
		int next = path.getNextNodeIndex();
		for (int i = Math.max(1, next); i <= Math.min(next + 1, path.getNodeCount() - 1); i++) {
			BlockPos from = path.getNodePos(i - 1), to = path.getNodePos(i);
			Direction side = Direction.fromDelta(Integer.signum(to.getX() - from.getX()), 0, Integer.signum(to.getZ() - from.getZ()));
			if (side != null && from.distToCenterSqr(position()) < 5) {
				Thin.pass(level, from, side, this);
			}
		}
		// дорога началась уже за дверью
		if (next == 0 && path.getNodeCount() > 0) {
			BlockPos from = Sight.feet(level, position()), to = path.getNodePos(0);
			Direction side = Direction.fromDelta(Integer.signum(to.getX() - from.getX()), 0, Integer.signum(to.getZ() - from.getZ()));
			if (side != null) {
				Thin.pass(level, from, side, this);
			}
		}
	}

	private void think(ServerLevel level) {
		slides(level);
		if (tickCount % 20 == 1) {
			freezes(level);
		}
		// вышка знает его вес: под человеком лестница молчит, под ним в чужом лице стонет
		if (mimic() != null && tickCount % 52 == 0 && Math.abs(getY() - yo) > .02 && level.getBlockState(blockPosition()).is(net.minecraft.tags.BlockTags.CLIMBABLE)
				&& ru.slaviki.horror.story.Towers.of(level).near(blockPosition(), 14) != null) {
			level.playSound(null, blockPosition(), ru.slaviki.horror.story.StoryInit.MAST, SoundSource.BLOCKS, 1.2f, .85f + random.nextFloat() * .1f);
		}
		if (tickCount % 2 == 0 || Sight.nearest(level, position()) < 24) {      // рядом с человеком думает каждый тик
			senses.tick(level);
		}
		if (act == null) {
			// без режиссёра (например, поставили яйцом или командой) не бродит сам по себе
			if (tickCount > 200 && !Sight.anyoneSees(level, position())) {
				discard();
			}
			posture();
			head();
			return;
		}
		if (act.step()) {
			if (act.followUp() == null) {
				discard();
			} else {
				act = null;     // тело остаётся, режиссёр даст следующий трюк в этот же тик
			}
			return;
		}
		posture();
		head();
	}

	private int scurry;
	/** Сколько тиков ещё ждёт, пока створка отойдёт */
	private int doorway;
	private Vec3 leapFrom, leapTo;
	private int leapAge, leapTicks;

	/** Резкий прыжок по дуге: через то, что пешком не пройти, или прочь с глаз. Дугу проверяет clearArc. */
	public void leap(Vec3 to) {
		getNavigation().stop();
		letGo();
		raiseHand(0);
		leapFrom = position();
		leapTo = to;
		leapAge = 0;
		leapTicks = Mth.clamp((int) (leapFrom.distanceTo(to) * 1.5), 6, 13);
		noPhysics = true;
		setNoGravity(true);
	}

	public boolean leaps() {
		return leapTo != null;
	}

	private static Vec3 arc(Vec3 from, Vec3 to, double t) {
		double high = 1 + Math.max(0, to.y - from.y) * .5;
		return from.lerp(to, t).add(0, 4 * high * t * (1 - t), 0);
	}

	/** Вся дуга свободна для тела */
	public boolean clearArc(Vec3 to) {
		return clearArc(level(), position(), to);
	}

	public static boolean clearArc(Level level, Vec3 from, Vec3 to) {
		for (int i = 1; i <= 8; i++) {
			Vec3 at = arc(from, to, i / 8.);
			if (!level.noCollision(new AABB(at.x - .28, at.y + .25, at.z - .28, at.x + .28, at.y + 1.9, at.z + .28))) {
				return false;
			}
		}
		return true;
	}

	/** Шаг прыжка. false - приземлился */
	public boolean leaping() {
		if (leapTo == null) {
			return false;
		}
		if (++leapAge >= leapTicks) {
			setPos(leapTo.x, leapTo.y, leapTo.z);
			setDeltaMovement(Vec3.ZERO);
			leapTo = null;
			letGo();
			fallDistance = 0;
			entityData.set(BEND, .6f);      // приземлился на согнутые
			return false;
		}
		Vec3 next = arc(leapFrom, leapTo, (double) leapAge / leapTicks);
		turnTo(leapTo, 40);
		setDeltaMovement(next.subtract(position()));
		return true;
	}

	private void posture() {
		lungs();
		carriage();
		features();
		float need = wantBend;
		if (climbs()) {
			Vector3f grip = grip();
			boolean over = grip != null && grip.y - getY() < .9;
			entityData.set(BEND, over ? Mth.approach(bend(), .7f, .08f) : 0f);      // на стене вытянут, через край переваливается согнувшись
			return;
		}
		if (mimic() != null) {
			entityData.set(BEND, 0f);      // под чужим лицом он ростом с человека
			return;
		}
		// складывается почти секунду, поэтому смотрит на потолок вперёд на столько же и сгибается до притолоки, а не об неё
		Vec3 ahead = getDeltaMovement().multiply(1, 0, 1).scale(1 / .546);
		for (int i = 0; i <= 4; i++) {
			Vec3 at = position().add(ahead.scale(i * 4));
			if (i > 0 && !roof(at, 1.05, 1.9) && !level().getBlockState(BlockPos.containing(at.add(0, 1.5, 0))).is(net.minecraft.tags.BlockTags.DOORS)) {
				break;      // впереди ствол или стена, а не низкий потолок: под такое не приседают
			}
			if (i > 0 && !roof(at, .1, 1)) {
				at = at.add(0, 1, 0);       // бугор: пройдёт поверху
			}
			need = Math.max(need, !roof(at, 1.95, 2.85) ? 1 : !roof(at, 2.85, 3.92) ? .5f : 0);
		}
		float now = bend();
		if (Math.abs(now - need) > .001f) {
			entityData.set(BEND, Mth.approach(now, need, need > now ? .25f : .06f));
		}
		// на четвереньки падает, только когда несётся под двумя блоками, и не на каждом низком проёме
		double speed = getDeltaMovement().horizontalDistance();
		scurry = need > .9f && speed > (crawls() ? .14 : .23) ? scurry + 1 : 0;
		boolean crawl = scurry > (crawls() ? 0 : 8);
		if (crawl != entityData.get(CRAWL)) {
			crawl(crawl);
		}
	}

	private boolean roof(Vec3 at, double from, double to) {
		return level().noCollision(this, new AABB(at.x - .3, at.y + from, at.z - .3, at.x + .3, at.y + to, at.z + .3));
	}

	private void head() {
		float yaw = yBodyRot;
		float pitch = 0;
		if (lookAt != null) {
			Vec3 to = lookAt.subtract(eyes());
			yaw = (float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90;
			pitch = (float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance()));
			if (getNavigation().isDone() && !leaps() && !reaches() && !crossed() && act != null) {
				// взгляд живой: стоя рассматривает, перескакивая с глаз на руки и обратно
				int slot = (tickCount + getId() * 7) / 17;
				yaw += (float) Math.sin(slot * 12.9898) * 3.2f;
				pitch += (float) Math.sin(slot * 78.233) * 2.6f;
			}
		} else if (getNavigation().getPath() != null && !getNavigation().isDone()) {
			// смотрит туда, куда бежит, на несколько шагов вперёд, а не себе под ноги
			Path path = getNavigation().getPath();
			Vec3 to = Vec3.atBottomCenterOf(path.getNodePos(Math.min(path.getNodeCount() - 1, path.getNextNodeIndex() + 5))).add(0, 1.6, 0).subtract(eyes());
			if (to.horizontalDistanceSqr() > 2) {
				yaw = (float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90;
				pitch = Mth.clamp((float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance())), -20, 24);
			}
		}
		// у ёлки шея проворачивается целиком, это и есть вся сцена
		float neck = guise() == Guise.SANTA ? 178 : manner() == Gait.Manner.HURT ? 85 + SIDEWAYS : 85;      // раненый идёт боком, поэтому видит почти за спиной
		yaw = yBodyRot + Mth.clamp(Mth.wrapDegrees(yaw - yBodyRot), -neck, neck);
		setYHeadRot(Mth.approachDegrees(getYHeadRot(), yaw, lookSpeed));
		setXRot(Mth.approach(getXRot(), Mth.clamp(pitch, -50, 82), lookSpeed));
	}

	@Override
	public void tick() {
		super.tick();
		if (!level().isClientSide) {
			if (entityData.get(TALKS) && tickCount > talksTo) {
				entityData.set(TALKS, false);
			}
			return;
		}
		breathe();
		if (tickCount - strided > 2) {
			gait.forget();       // тело двигали без своего тика (EntityCulling): ноги не ищут место, где стояли, а встают под ним
		}
		ride();
		if (mimic() != null) {
			calculateEntityAnimation(false);
		}
		stride();
	}

	/** Насколько раненый разворачивает таз поперёк пути, градусы */
	private static final float SIDEWAYS = 48;

	/** Тик, на котором ноги в последний раз шагнули. Минус - ещё ни разу: первый кадр после появления бывает раньше первого тика */
	private int strided = -1;

	/** Клиент: его собираются рисовать, а своего тика он ещё не получил, потому что только что был скрыт. Встать на ноги там, где он сейчас */
	public void wake() {
		if (tickCount > strided && !isRemoved()) {
			gait.forget();
			ride();
			sunkO = sunk;
			stride();
			yBodyRotO = yBodyRot;
		}
	}

	/** Клиент: тело и ноги. Приказ сервера - только куда и с каким характером, как туда шагнуть, решает Gait */
	private void stride() {
		strided = tickCount;
		flying = onGround() || isNoGravity() ? 0 : flying + 1;
		footing.x = getX();
		footing.y = getY() + sunk;
		footing.z = getZ();
		// боком к тому, от кого уходит: глаза на нём, плечо вперёд
		float away = Mth.wrapDegrees(getYHeadRot() - getYRot());
		twist = Mth.approach(twist, manner() == Gait.Manner.HURT && gait.speed > .2f ? Math.abs(away) < 8 ? twist : Math.signum(away) * SIDEWAYS : 0, 8);
		footing.yaw = getYRot() + twist;
		float feast = feastAge(0);
		footing.bend = feast < 0 ? bend() : Feast.bend(feast);
		footing.sharp = holdsVictim() || reaches() || jaw() > .6f;
		footing.posed = hides() || climbs() || hangs() || isNoGravity() || crawls() && bend() > .7f || flying > 2 || isInWater() || isPassenger();
		footing.manner = manner();
		footing.deep = deep();
		footing.beat = manner() == Gait.Manner.YOURS && level().getNearestPlayer(this, 40) instanceof Player near && near.isLocalPlayer() ? Mth.frac(near.moveDist) : -1;
		footing.ground = (x, z) -> getY() + floor(level(), x, getY(), z);
		gait.tick(footing);
		// клиентское yBodyRot - это таз на экране: по нему считают и руки захвата, и чужое лицо
		yBodyRot = yBodyRotO + Mth.wrapDegrees(gait.yaw - yBodyRotO);
		if (climbs() ? Math.abs(getY() - yo) > .02 && tickCount % 9 == 0 : gait.landed >= 0 || footing.posed && Math.floor(gait.phase / Math.PI) != Math.floor(gait.phaseO / Math.PI)) {
			footfall();
		}
	}

	/** Сколько снега или листвы надо перешагивать, 0..1 */
	private float deep() {
		BlockState in = level().getBlockState(blockPosition());
		if (in.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)) {
			return 1;
		}
		return in.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock ? Mth.clamp((in.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) - 1) / 5f, 0, 1) : 0;
	}

	/** Звук ровно тогда, когда нога на модели касается земли */
	private void footfall() {
		BlockPos on = getOnPos();
		BlockState ground = level().getBlockState(on);
		Steps steps = steps();
		if (steps == Steps.SILENT || ground.isAir() || isInWater()) {
			return;
		}
		SoundType type = ground.getSoundType();
		if (steps == Steps.PLAYER) {
			level().playLocalSound(getX(), getY(), getZ(), type.getStepSound(), SoundSource.PLAYERS, type.getVolume() * .15f, type.getPitch(), false);
		} else {
			// обычный человеческий шаг, а под ним вес, которого у человека не бывает
			boolean soft = ground.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL) || ground.is(net.minecraft.tags.BlockTags.LEAVES);
			level().playLocalSound(getX(), getY(), getZ(), soft ? IntruderSounds.STEP_GROUND : IntruderSounds.STEP_FLOOR, SoundSource.HOSTILE, 1, .95f + random.nextFloat() * .1f, false);
		}
		if (level().getBlockState(blockPosition().above()).getBlock() instanceof LeavesBlock) {
			level().playLocalSound(getX(), getY() + 1.5, getZ(), net.minecraft.sounds.SoundEvents.AZALEA_LEAVES_HIT, SoundSource.PLAYERS, .4f, .8f, false);
		}
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id == TAP) {
			tapAt = tickCount;
		} else {
			super.handleEntityEvent(id);
		}
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		// шаги играет footfall()
	}

	/** Дыхание, видимое на морозе и на стекле */
	public void breathe(ServerLevel level) {
		Vec3 mouth = eyes().add(gaze().scale(.35)).add(0, -.3, 0);
		if (holdsVictim()) {
			return;
		}
		level.sendParticles(ParticleTypes.WHITE_SMOKE, mouth.x, mouth.y, mouth.z, 3, .05, .03, .05, .004);
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return super.hurt(source, amount);
		}
		if (act != null && source.is(DamageTypeTags.IS_FIRE) && !source.is(net.minecraft.world.damagesource.DamageTypes.CAMPFIRE)) {
			act.burned();
		} else if (act != null && source.getEntity() instanceof Player) {
			act.touched();
		}
		return false;
	}

	@Override
	public void updateDynamicGameEventListener(BiConsumer<DynamicGameEventListener<?>, ServerLevel> action) {
		if (level() instanceof ServerLevel level) {
			action.accept(ears, level);
		}
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return getBoundingBox().inflate(1.2, 0, 1.2).expandTowards(0, 2.2, 0);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 128 * 128;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	private boolean boarding;

	/** Сесть в машину на своё место, seat - вправо, вверх, вперёд от её середины. Сам по себе он никуда не садится */
	public boolean board(Entity car, Vec3 seat) {
		getNavigation().stop();
		entityData.set(SEAT, seat.toVector3f());
		entityData.set(BEND, 1f);
		boarding = true;
		boolean sits = startRiding(car, true);
		boarding = false;
		return sits;
	}

	@Override
	public boolean startRiding(Entity vehicle, boolean force) {
		// клиент узнаёт о посадке от сервера и верит ему
		return (boarding || level().isClientSide) && super.startRiding(vehicle, force);
	}

	/** Место выбирает он сам: машина рассадила бы по порядку и отдала ему руль */
	@Override
	public void rideTick() {
		super.rideTick();
		Entity car = getVehicle();
		if (car != null) {
			Vector3f seat = entityData.get(SEAT);
			Vec3 on = Vec3.directionFromRotation(0, car.getYRot());
			setPos(car.position().add(on.scale(seat.z)).add(-on.z * seat.x, seat.y, on.x * seat.x));
			setYRot(car.getYRot());
			yBodyRot = car.getYRot();
		}
	}

	@Override
	protected net.minecraft.world.InteractionResult mobInteract(Player player, net.minecraft.world.InteractionHand hand) {
		if (act != null && player instanceof ServerPlayer who && act.offered(who, player.getItemInHand(hand))) {
			return net.minecraft.world.InteractionResult.SUCCESS;
		}
		if (level().isClientSide && guise() == Guise.HARE && player.getItemInHand(hand).has(net.minecraft.core.component.DataComponents.FOOD)) {
			return net.minecraft.world.InteractionResult.SUCCESS;      // протягивает еду, а не начинает есть сам
		}
		return super.mobInteract(player, hand);
	}

	private static final net.minecraft.resources.ResourceLocation FROZEN = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ru.slaviki.horror.SlavikiHorror.MOD_ID, "frozen");

	/** В смертельный мороз он весь в инее и бежать не может: бег становится обычным шагом */
	private void freezes(ServerLevel level) {
		var speed = getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
		boolean deadly = Wheels.deadly(level) && mimic() == null;
		if (speed == null || deadly == speed.hasModifier(FROZEN)) {
			return;
		}
		if (deadly) {
			speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(FROZEN, -.38, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			if (guise() == Guise.NONE) {
				guise(Guise.RIME);
			}
		} else {
			speed.removeModifier(FROZEN);
			if (guise() == Guise.RIME) {
				guise(Guise.NONE);
			}
		}
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}

	/** Спрыгнул с высоты: грохот слышат все рядом. В чужом облике тихо, это бы его выдало. */
	void slam(float volume) {
		if (level().isClientSide || mimic() != null || tickCount - slammed < 10) {
			return;
		}
		slammed = tickCount;
		level().playSound(null, getX(), getY(), getZ(), IntruderSounds.SLAM, SoundSource.HOSTILE, volume, 1);
	}

	private int slammed = -10;

	@Override
	public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
		if (distance >= 3) {
			slam(1);
		}
		return false;
	}

	/** Те же опорные осанки, что Skeleton.key */
	private static double key(double bend, double stand, double lean, double stoop, double sneak, double squat) {
		return bend < .35 ? Mth.lerp(bend / .35, stand, lean) : bend < .5 ? Mth.lerp((bend - .35) / .15, lean, stoop)
				: bend < .7 ? Mth.lerp((bend - .5) / .2, stoop, sneak) : Mth.lerp(Math.min(1, (bend - .7) / .3), sneak, squat);
	}

	/** Высота глаз при сгибе, те же числа, что Skeleton.eyeHeight */
	static final class EyeHeight {
		static double at(double bend) {
			return key(bend, 3.48, 2.80, 2.46, 2.06, 1.44);
		}

		/** Насколько согнуться, чтобы глаза оказались на такой высоте */
		static float bendFor(double eye) {
			float bend = 0;
			while (bend < 1 && at(bend) > eye) {
				bend += .02f;
			}
			return Math.min(1, bend);
		}
	}

	/** Живой человек не включается на полную скорость за тик и не поворачивает под прямым углом */
	private static final class Walk extends MoveControl {
		private float pace;
		private int snag, bypassStraight;

		Walk(Mob mob) {
			super(mob);
		}

		@Override
		public void tick() {
			Intruder me = (Intruder) mob;
			if (bypassStraight > 0) {
				bypassStraight--;
			}
			if (me.doorway > 0) {
				if (--me.doorway == 6) {
					me.raiseHand(0);
				}
				mob.setZza(0);
				mob.setSpeed(0);
				pace = 0;
				snag = 0;
				return;
			}
			if (operation != Operation.MOVE_TO) {
				if (operation == Operation.JUMPING && mob.onGround()) {
					operation = Operation.WAIT;
				}
				pace = Math.max(0, pace - .06f);
				mob.setSpeed(pace);
				if (pace == 0) {
					mob.setZza(0);
				}
				snag = 0;
				return;
			}
			operation = Operation.WAIT;
			if (bypassStraight == 0) {
				Vec3 straight = ((Intruder) mob).straight();
				if (straight != null) {
					wantedX = straight.x;
					wantedY = straight.y;
					wantedZ = straight.z;
				}
			}
			double dx = wantedX - mob.getX(), dz = wantedZ - mob.getZ();
			if (dx * dx + dz * dz < .0025) {
				mob.setZza(0);
				pace = 0;
				snag = 0;
				return;
			}
			float yaw = (float) Math.toDegrees(Mth.atan2(dz, dx)) - 90;
			float off = Math.abs(Mth.wrapDegrees(yaw - mob.getYRot()));
			boolean storms = speedModifier >= RUN * 1.2;      // налетает или удирает: срывается с места сразу
			mob.setYRot(Mth.approachDegrees(mob.getYRot(), yaw, storms ? 60 : 24));
			float want = (float) (speedModifier * mob.getAttributeValue(Attributes.MOVEMENT_SPEED)) * (off > 70 ? storms ? .5f : .15f : off > 35 ? storms ? .85f : .6f : 1);
			pace = Mth.approach(pace, want, want > pace ? storms ? .15f : speedModifier >= RUN ? .07f : .03f : .08f);
			mob.setSpeed(pace);
			// упёрся: обходит в сторону, прыгает, только если цель выше (у двери и костра не скачет)
			if (mob.horizontalCollision && dx * dx + dz * dz > .09) {
				if (++snag >= 5) {
					bypassStraight = 15;
					snag = 0;
					if (wantedY > mob.getY() + .15) {
						mob.getJumpControl().jump();
					}
				}
			} else {
				snag = 0;
			}
			// ступень со снегом выше, чем клетка: упёрся - прыгает
			if (mob.horizontalCollision && wantedY - mob.getY() > .6) {
				mob.getJumpControl().jump();
			}
		}
	}
}
