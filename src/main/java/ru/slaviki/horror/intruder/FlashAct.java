package ru.slaviki.horror.intruder;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Storm;

/**
 * Гроза, кромешная тьма. Молния, и посреди поля стоит он. Тьма. Вторая молния: он вдвое ближе. Третья: никого.
 * Не ходит вовсе, переносится только в полной темноте.
 */
public final class FlashAct extends Act {
	public static final String ID = "flash";
	private static final int FIRST = 30;
	private final Vec3 first;
	private Vec3 place;
	private int flash;
	private int next = FIRST;
	private boolean closer;

	private FlashAct(Stage s, Vec3 at) {
		super(ID, s.level(), s.target());
		first = place = at;
	}

	/** Снежная гроза. Его силуэт прячет только настоящая ночь */
	static boolean weather(Stage s) {
		return s.night() && Storm.force(s.level(), 1) > .8f && ru.slaviki.horror.night.Weather.now() != ru.slaviki.horror.night.Weather.Kind.PLAIN;
	}

	static FlashAct plan(Stage s) {
		Vec3 at = spot(s.level(), s.target(), 13, 22);
		return at == null ? null : new FlashAct(s, at);
	}

	/** Темно, далеко от всех, весь на виду и по возможности прямо перед глазами: из дома это место за окном */
	private static Vec3 spot(net.minecraft.server.level.ServerLevel level, net.minecraft.server.level.ServerPlayer who, double min, double max) {
		Vec3 eye = who.getEyePosition(), look = who.getViewVector(1).multiply(1, 0, 1).normalize();
		return Stage.spot(level, who.position(), min, max, p -> {
			double front = p.subtract(who.position()).normalize().dot(look);
			return !dark(level, p) || Sight.nearest(level, p) < 10 || !Sight.clear(level, eye, p.add(0, 3, 0), 1) || !Sight.clear(level, eye, p.add(0, 1.6, 0), 1)
					? 0 : front < .75 ? .05 : front + level.random.nextDouble() * .2;
		});
	}

	private static boolean dark(net.minecraft.server.level.ServerLevel level, Vec3 p) {
		return level.getBrightness(LightLayer.BLOCK, net.minecraft.core.BlockPos.containing(p.add(0, 1, 0))) < 2;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return first;
	}

	@Override
	public Vec3 entry() {
		return first;
	}

	@Override
	protected void run() {
		hold(place);
		me.turnTo(target.position(), 40);
		me.look(target.getEyePosition(), 40);
		if (cornered(8) || !dark(level, me.position())) {
			scared(.3f);
			leave(Intruder.RUN);
			return;
		}
		if (at < next) {
			return;
		}
		if (at == next) {
			strike();
			flash++;
			if (flash < 3) {
				scared(.3f);
				if (flash == 2) {
					sting(target);
					me.face(.7f, .3f);
				}
			}
			return;
		}
		if (at < next + 26) {
			return;     // вспышка мерцает: в это время не двигается
		}
		next = at + 45 + random.nextInt(50);
		if (flash == 1) {
			double now = me.distanceTo(target);
			Vec3 to = spot(level, target, Math.max(10, now * .4), Math.max(12, now * .6));
			if (to != null) {
				place = to;
				me.moveTo(to.x, to.y, to.z);
			} else {
				flash = 2;      // ближе негде встать: сразу пусто
			}
		}
		if (flash >= 2) {
			if (closer || Memory.of(level).phase(level) < 3 || random.nextInt(2) == 0) {
				gone();
			} else {
				follow(HuntAct.ID);
			}
			closer = true;
		}
	}

	/** В темноте отходит за спину леса; следующая молния освещает пустое поле */
	private void gone() {
		Vec3 away = Stage.spot(level, me.position(), 14, 30, p -> !dark(level, p) || Sight.nearest(level, p) < 18 || Sight.figure(level, target.getEyePosition(), p) ? 0 : 1 + random.nextDouble());
		if (away != null) {
			me.moveTo(away.x, away.y, away.z);
		}
		later(40, this::strike);
		leave(Intruder.RUN);
	}

	/** Бьёт позади него, чтобы вышел силуэт. Молния ненастоящая: ничего не поджигает и никого не ранит. */
	private void strike() {
		Vec3 behind = place.add(place.subtract(target.position()).multiply(1, 0, 1).normalize().scale(16));
		LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
		if (bolt != null) {
			bolt.moveTo(behind.x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) behind.x, (int) behind.z), behind.z);
			bolt.setVisualOnly(true);
			level.addFreshEntity(bolt);
		}
	}
}
