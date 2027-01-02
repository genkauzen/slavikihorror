package ru.slaviki.horror.intruder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import ru.slaviki.horror.gear.Alarms;
import ru.slaviki.horror.gear.GearState;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;

/**
 * Съедает камеру на штативе. Приходит ногами: встаёт в кадре вдали, замечает объектив, идёт прямо в него и становится на точное место.
 * Дальше сцена живёт по одной шкале Feast, которую сервер, зритель и очевидец считают из одного числа.
 * До Feast.GRAB её можно сорвать, и камера цела. После исход один: если помешали, его доводит сам штатив (TripodEntity.tick).
 */
final class Smash {
	private static final Logger LOG = LogUtils.getLogger();
	private static final double NOTICES = 14;
	private static final int DAY = 24000;
	/** Не подойти к камере: столько к ним не возвращается, чтобы не ходить к одной и той же */
	private static final int SULKS = 20 * 60 * 5;
	/** Сколько смотрит в объектив издалека, терпение на всю дорогу и на последний шаг */
	private static final int STARES = 46, PATIENCE = 20 * 60, SETTLES = 50;
	/** С каких мест ведёт сам, без навигации: последний шаг мягкий и точный */
	private static final double NEAR = 1.4;
	/** Головка штатива довёрнута к нему чуть раньше, чем сомкнутся пальцы: пакеты успевают дойти */
	private static final int TURNED = Feast.GRAB - 6;

	private final ServerLevel level;
	private final Intruder me;
	private final BlockPos camera;
	private final Vec3 middle;
	/** Та самая камера: на её месте могут поставить другую, и эту другую он не тронет */
	private final TripodEntity tripod;
	private final Deque<Vec3> places;
	/** Где встать в кадре, чтобы его увидели с планшета. null - уже показался или некому */
	private Vec3 front;
	private Vec3 stand;
	private int age, stared, settled, lost, retryAt;
	/** Ближе скольких блоков уже подходил наугад. 0 - наугад больше не ходит */
	private double closest = Double.MAX_VALUE;
	/** Последний сыгранный тик Feast */
	private int beat = -1;
	/** Куда смотрела камера, пока он за неё не взялся */
	private float yaw;
	private boolean holds, ate, refused;

	private Smash(ServerLevel level, Intruder me, TripodEntity tripod, List<Vec3> places) {
		this.level = level;
		this.me = me;
		this.tripod = tripod;
		this.camera = tripod.getBlockPos();
		this.middle = Vec3.atBottomCenterOf(camera);
		this.places = new ArrayDeque<>(places);
		this.stand = this.places.poll();
		this.front = watched(level, camera) ? ahead(level, tripod) : null;
	}

	/** Пора ли ему снова заняться камерой */
	static boolean due(ServerLevel level) {
		Memory memory = Memory.of(level);
		return memory.phase(level) >= 1 && level.getGameTime() >= memory.smashAt;
	}

	/**
	 * Уходил мимо рабочей камеры и заметил её. Дальше телом распоряжается SmashAct, а не уход: уходящего Act сам сдвигает с места и заставляет
	 * прыгать прочь, посреди еды это сорвало бы сцену. Для режиссёра это та же вылазка.
	 */
	static void passing(ServerLevel level, Intruder me) {
		ServerPlayer target = me.act() == null ? null : me.act().target();
		if (target != null && target.isAlive() && !target.isRemoved() && target.level() == level && me.mimic() == null && due(level) && level.random.nextInt(3) == 0) {
			BlockPos camera = near(level, me);
			if (camera != null) {
				new SmashAct(level, target, camera).begin(me);
			}
		}
	}

	/** Рабочая камера рядом, к которой можно подойти. Без случайности и срока, поэтому проверяется тестом. null - нет такой */
	static BlockPos near(ServerLevel level, Intruder me) {
		for (GearState.Tablet tablet : GearState.of(level.getServer()).tablets()) {
			for (GearState.Cam cam : tablet.cams) {
				BlockPos pos = cam.pos.pos();
				if (cam.pos.dimension() == level.dimension() && cam.works(level.getGameTime()) && pos.closerToCenterThan(me.position(), NOTICES)
						&& level.isPositionEntityTicking(pos) && level.getBlockEntity(pos) instanceof TripodEntity tripod && !tripod.headless()
						&& Sight.nearest(level, pos.getCenter()) > 6 && !places(level, pos, tripod.yaw()).isEmpty()) {
					return pos;
				}
			}
		}
		return null;
	}

	/** null - камеры там нет или к ней не подступиться */
	static Smash at(ServerLevel level, Intruder me, BlockPos pos) {
		if (!ru.slaviki.horror.park.Atlas.live(level, pos) || !(level.getBlockEntity(pos) instanceof TripodEntity tripod) || tripod.headless()
				|| ru.slaviki.horror.two.Chapter.safe(level, pos)) {
			return null;
		}
		List<Vec3> places = places(level, pos, tripod.yaw());
		return places.isEmpty() ? null : new Smash(level, me, tripod, places);
	}

	/** Куда он придёт сначала. null - к камере не подступиться */
	static Vec3 first(ServerLevel level, TripodEntity tripod) {
		List<Vec3> places = places(level, tripod.getBlockPos(), tripod.yaw());
		if (places.isEmpty()) {
			LOG.info("Камера {}: вокруг негде встать", tripod.getBlockPos().toShortString());
			return null;
		}
		Vec3 front = watched(level, tripod.getBlockPos()) ? ahead(level, tripod) : null;
		return front != null ? front : places.getFirst();
	}

	/** Место в кадре, шагах в восьми-девяти перед объективом */
	private static Vec3 ahead(ServerLevel level, TripodEntity tripod) {
		BlockPos pos = tripod.getBlockPos();
		for (double far : new double[]{9, 8, 10.5, 7, 6}) {
			for (int turn : new int[]{0, 10, -10, 20, -20}) {
				Vec3 way = Vec3.directionFromRotation(0, tripod.yaw() + turn), spot = Vec3.atBottomCenterOf(pos).add(way.scale(far));
				for (int down = 1; down >= -1; down--) {
					Vec3 at = spot.add(0, down, 0);
					if (Sight.standable(level, BlockPos.containing(at)) && Sight.clear(level, tripod.lens().add(way.scale(.8)), at.add(0, 2.4, 0))) {
						return at;
					}
				}
			}
		}
		return null;
	}

	/** Где встать, лучшие первыми: прямо перед объективом, а если там занято, то с ближайшей к нему стороны */
	static List<Vec3> places(ServerLevel level, BlockPos pos, float yaw) {
		List<Vec3> places = new ArrayList<>();
		for (int i = 0; i < 24; i++) {
			Vec3 way = Vec3.directionFromRotation(0, yaw + (i + 1) / 2 * (i % 2 == 0 ? 15 : -15));
			for (int down = 0; down <= 1; down++) {      // камера бывает и на блоке: до неё он достаёт, стоя ниже
				Vec3 at = Vec3.atBottomCenterOf(pos.below(down)).add(way.scale(Feast.STAND));
				if (Sight.standable(level, BlockPos.containing(at)) && open(level, pos, way, at)) {
					places.add(at);
					break;
				}
			}
		}
		return places;
	}

	/** Помещается сгорбившись, и между ним и камерой ничего нет: иначе рука прошла бы сквозь стену */
	private static boolean open(ServerLevel level, BlockPos pos, Vec3 way, Vec3 at) {
		Vec3 pivot = Vec3.atBottomCenterOf(pos).add(way.scale(.75)).add(0, TripodEntity.PIVOT, 0);
		return level.noCollision(new AABB(at.x - .3, at.y + .6, at.z - .3, at.x + .3, at.y + 2.9, at.z + .3))
				&& Sight.clear(level, at.add(0, 2.2, 0), pivot) && Sight.clear(level, at.add(0, 1.1, 0), pivot);
	}

	private static boolean watched(ServerLevel level, BlockPos camera) {
		return level.players().stream().anyMatch(player -> camera.equals(Watch.camera(player)));
	}

	/** Съел */
	boolean ate() {
		return ate;
	}

	/** Не подойти: сорвалось не из-за людей */
	boolean refused() {
		return refused;
	}

	/** Камера уже в руке: дальше исход один */
	boolean holds() {
		return holds;
	}

	/** true - закончил: съел, сорвали или не подойти */
	boolean tick() {
		age++;
		String trouble = holds ? null : trouble();
		if (trouble != null) {
			LOG.info("Камера {}: {}, {}", camera.toShortString(), trouble, me.feasts() == null ? "не дошёл" : "бросил на тике " + (int) me.feastAge(0));
			stop();
			return true;
		}
		if (me.feasts() == null) {
			return comes();
		}
		me.getNavigation().stop();
		me.shuffle(stand, .2);
		me.turnTo(middle, 30);
		if (holds && legs() != null) {
			legs().grip(level.getGameTime() + 3);
		}
		for (int now = (int) me.feastAge(0); beat < now; ) {
			beat(++beat);
		}
		if (beat >= Feast.END) {
			stop();
			ate = true;
		}
		return ate;
	}

	/** Почему камеру ещё можно спасти. null - ничто не мешает */
	private String trouble() {
		return !ru.slaviki.horror.park.Atlas.live(level, camera) ? "участок с ней выгружен"
				: level.getBlockEntity(camera) != tripod ? "её убрали"
				: !tripod.works() ? "в ней села батарейка"
				: Sight.nearest(level, me.position()) < 3 ? "подошли вплотную"
				: null;
	}

	// ---------- дорога ----------

	private boolean comes() {
		if (age > PATIENCE) {
			return refuse("не дошёл за минуту");
		}
		me.look(tripod.lens(), 14);
		if (front != null) {
			shows();
			return false;
		}
		double left = me.position().subtract(stand).horizontalDistance();
		// чем ближе, тем ниже: в кадр он не влезает и заглядывает в него
		me.bend(.45f * (float) Mth.clamp((5.5 - me.position().subtract(middle).horizontalDistance()) / 3.1, 0, 1));
		if (settled == 0 && (left > NEAR || Math.abs(me.getY() - stand.y) > .6)) {
			if (me.getNavigation().isDone() && age >= retryAt) {
				retryAt = age + 10;
				Path path = me.getNavigation().createPath(BlockPos.containing(stand), 0);
				if (path != null && path.canReach() && me.getNavigation().moveTo(path, Intruder.WALK)) {
					lost = 0;
				} else if (left < closest - 3 && me.approach(stand, Intruder.WALK)) {
					closest = left;      // издалека видно не всю дорогу: подходит ближе и ищет снова, но по кругу не ходит
				} else if (++lost > 1 || closest == 0) {
					return next();
				}
			}
			return false;
		}
		settled++;
		me.getNavigation().stop();
		me.shuffle(stand, .15);
		me.turnTo(middle, 12);
		float off = Math.abs(Mth.wrapDegrees(me.yBodyRot - yawTo(me.position(), middle)));
		if (left < .05 && off < 2) {
			me.face(0, 0);
			me.feast(camera);
			LOG.info("Камера {}: встал перед ней в {}", camera.toShortString(), me.position());
		} else if (settled > SETTLES) {
			return next();
		}
		return false;
	}

	/** Сюда не встать: пробует следующее место. true - мест больше нет */
	private boolean next() {
		settled = lost = 0;
		closest = 0;
		retryAt = age + 4;
		stand = places.poll();
		return stand == null && refuse("ни к одному месту рядом с ней нет дороги");
	}

	private boolean refuse(String why) {
		LOG.info("Камера {}: отказ, {}; стоит в {}", camera.toShortString(), why, me.blockPosition().toShortString());
		Memory memory = Memory.of(level);
		memory.smashAt = level.getGameTime() + SULKS;
		memory.setDirty();
		refused = true;
		stop();
		return true;
	}

	/** Встаёт в кадре вдали, замечает объектив, наклоняет голову. Дальше пойдёт прямо в него */
	private void shows() {
		if (stared == 0 && me.position().subtract(front).horizontalDistance() > 1) {
			if (me.getNavigation().isDone() && age >= retryAt) {
				retryAt = age + 10;
				if (me.go(front, Intruder.WALK) || me.approach(front, Intruder.WALK)) {
					lost = 0;
				} else if (++lost > 2) {
					front = null;       // в кадр издалека не зайти: сразу к камере
					lost = 0;
				}
			}
			return;
		}
		me.getNavigation().stop();
		me.turnTo(middle, 9);
		stared++;
		me.face(0, stared > 18 ? .5f : 0);
		if (stared > STARES) {
			front = null;
			me.steps(Intruder.Steps.HEAVY);      // дальше его слышно и через микрофон камеры
			me.face(0, 0);
		}
	}

	// ---------- сцена ----------

	/** Один тик Feast. Каждый играется ровно один раз */
	private void beat(int t) {
		pose(t);
		if (t >= Feast.REACH && t < Feast.GRAB) {
			tripod.grip(level.getGameTime() + 3);      // с планшета её больше не повернуть
			if (t == Feast.REACH) {
				yaw = tripod.yaw();
				Alarms.panic(level, tripod);
			}
			float way = Mth.wrapDegrees(yawTo(middle, me.position()) - yaw);
			if (Math.abs(way) > 1 && t <= TURNED) {
				tripod.aim(yaw + way * Feast.smooth((t - Feast.REACH) / (float) (TURNED - Feast.REACH)), tripod.step());
			}
		}
		if (t == Feast.GRAB) {
			Memory memory = Memory.of(level);
			memory.smashAt = level.getGameTime() + DAY + level.random.nextInt(DAY);
			memory.setDirty();
			holds = true;
			tripod.behead();
			tripod.grip(level.getGameTime() + 3);
			level.playSound(null, camera, Things.CAMERA_TILT, SoundSource.BLOCKS, 1, .7f);
		} else if (t == Feast.TORN) {
			level.playSound(null, camera, Things.CAMERA_TILT, SoundSource.BLOCKS, 1.2f, .5f);
		}
		if (t >= Feast.BITE && (t - Feast.BITE) % Feast.EVERY == 0 && (t - Feast.BITE) / Feast.EVERY < Feast.BITES) {
			crunch((t - Feast.BITE) / Feast.EVERY);
		}
		if (t == Feast.BITE && legs() != null) {
			Alarms.bitten(level, legs());
		}
		if (t == Feast.EMPTY) {
			me.pleased();
		}
	}

	/** Осанка, голова и рот без тонкостей: руку, шею и челюсть по той же шкале ведёт клиент */
	private void pose(int t) {
		me.bend(Feast.bend(t));
		boolean shut = t >= Feast.BITE && (t - Feast.BITE) % Feast.EVERY < 5;
		me.face(t < Feast.TORN || t >= Feast.EMPTY ? 0 : shut ? .05f : Feast.smooth((t - Feast.TORN) / 20f), t > Feast.NOTICE + 8 && t < Feast.REACH ? .3f : 0);
		if (t < Feast.GRAB) {
			me.look(tripod.lens(), 12);
		} else if (t < Feast.LOOK) {
			me.look(at(0, 2.2, 4), 8);
		} else {
			me.look(at(t < (Feast.LOOK + Feast.END) / 2 ? 4 : -4, 2.6, 2.5), 7);       // оглядывается
		}
	}

	/** Точка в его осях: вбок, вверх, вперёд */
	private Vec3 at(double side, double up, double ahead) {
		Vec3 forward = Vec3.directionFromRotation(0, me.yBodyRot);
		return me.position().add(forward.scale(ahead)).add(forward.z * side, up, -forward.x * side);
	}

	private void crunch(int bite) {
		sound(SoundEvents.ITEM_BREAK, 1, .45f + level.random.nextFloat() * .15f);
		sound(bite % 2 == 0 ? IntruderSounds.BITE : IntruderSounds.CHEW, bite == 0 ? 1 : .6f, .9f + level.random.nextFloat() * .1f);
	}

	private void sound(SoundEvent sound, float volume, float pitch) {
		Vec3 mouth = at(0, 1.95, .8);
		level.playSound(null, mouth.x, mouth.y, mouth.z, sound, SoundSource.HOSTILE, volume, pitch);
	}

	/** Ноги того самого штатива. null - их уже сломали или участок выгружен */
	private TripodEntity legs() {
		return ru.slaviki.horror.park.Atlas.live(level, camera) && level.getBlockEntity(camera) instanceof TripodEntity left && left.headless() ? left : null;
	}

	/**
	 * Конец сцены, каким бы он ни был, можно звать дважды. Камера на штативе остаётся целой, а та, что уже в руке, пропала:
	 * канала нет, от штатива одно железо.
	 */
	void stop() {
		if (me.feasts() != null) {
			me.feast(null);
		}
		if (holds) {
			holds = false;
			if (legs() != null) {
				Alarms.eaten(level, legs());
			} else if (!ru.slaviki.horror.park.Atlas.live(level, camera)) {
				GearState.of(level.getServer()).removeCamera(GlobalPos.of(level.dimension(), camera));      // штатив доведёт своё, когда загрузится
			}
		}
		me.face(0, 0);
		me.bend(0);
		me.look(null, 10);
		me.getNavigation().stop();
	}

	private static float yawTo(Vec3 from, Vec3 to) {
		return (float) Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90;
	}
}
