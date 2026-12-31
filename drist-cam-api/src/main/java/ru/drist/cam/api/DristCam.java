package ru.drist.cam.api;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import ru.drist.cam.impl.CameraMixer;

/** Камера на клиенте. С сервера трясти камеру через {@link DristCamServer}. */
public final class DristCam {
	private static final Map<ResourceLocation, CameraEffect> LAYERS = new ConcurrentHashMap<>();
	private static final Map<ResourceLocation, Float> WEIGHTS = new ConcurrentHashMap<>();

	private DristCam() {
	}

	/** Добавить слой или заменить слой с тем же id */
	public static void register(ResourceLocation id, CameraEffect effect) {
		LAYERS.put(id, effect);
	}

	public static void unregister(ResourceLocation id) {
		LAYERS.remove(id);
		WEIGHTS.remove(id);
	}

	/** Сила слоя, в том числе чужого: 0 выключает, 1 обычная */
	public static void setWeight(ResourceLocation id, float weight) {
		WEIGHTS.put(id, Math.max(0, weight));
	}

	public static float getWeight(ResourceLocation id) {
		return WEIGHTS.getOrDefault(id, 1f);
	}

	public static Map<ResourceLocation, CameraEffect> layers() {
		return Map.copyOf(LAYERS);
	}

	/** Тряска: strength 1 - сильный удар рядом, 0.1 - шаг тяжёлого существа */
	public static void shake(float strength, float seconds) {
		CameraMixer.shake(null, strength, 0, seconds);
	}

	/** Тряска из точки: слабеет к краю радиуса и пропадает, если отойти */
	public static void shakeAt(Vec3 pos, float strength, float radius, float seconds) {
		CameraMixer.shake(pos, strength, radius, seconds);
	}
}
