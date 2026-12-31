package ru.slaviki.horror.api;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Кого боятся приборы. Свой или чужой монстр подключается одной строкой: Threats.register(ТИП, new Threat(28, true)). */
public final class Threats {
	/** interference - с какого расстояния в блоках рация и камеры начинают трещать, onCamera - видит ли его датчик камеры */
	public record Threat(float interference, boolean onCamera) {
	}

	/** Умеет выглядеть своим. Датчик на такого молчит, а помехи от него слабые: их легко принять за погоду */
	public interface Masked {
		boolean masked();
	}

	public static boolean masked(Entity entity) {
		return entity instanceof Masked one && one.masked();
	}

	/** Насколько помехи на экране и в ушах слабее настоящей угрозы. Датчики и логика считают по interference, их это не меняет */
	public static final float SHOWN = .75f;

	private static final Map<EntityType<?>, Threat> ALL = new ConcurrentHashMap<>();

	private Threats() {
	}

	public static void register(EntityType<?> type, Threat threat) {
		ALL.put(type, threat);
	}

	/** null - прибору он безразличен */
	public static Threat of(Entity entity) {
		return ALL.get(entity.getType());
	}

	/** Сила помех в точке: 0 - чисто, 1 - он вплотную. Работает на обеих сторонах. На мимиков в чужом облике не срабатывает. */
	public static float interference(Level level, Vec3 at) {
		float worst = 0;
		for (Entity entity : level.getEntities((Entity) null, new AABB(at, at).inflate(48), e -> ALL.containsKey(e.getType()))) {
			Threat threat = of(entity);
			if (threat != null && !masked(entity)) {
				worst = Math.max(worst, 1 - (float) entity.position().distanceTo(at) / threat.interference);
			}
		}
		return Math.max(0, worst);
	}
}
