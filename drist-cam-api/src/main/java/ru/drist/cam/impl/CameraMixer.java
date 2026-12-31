package ru.drist.cam.impl;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import ru.drist.cam.api.CameraFrame;
import ru.drist.cam.api.CameraPose;
import ru.drist.cam.api.DristCam;

/** Складывает слои всех модов в один сдвиг. Работает только в потоке рендера. */
public final class CameraMixer {
	private static final Logger LOG = LogUtils.getLogger();
	private static final int MAX_SHAKES = 32;
	private static final List<Shake> SHAKES = new ArrayList<>();
	private static final CameraPose TOTAL = new CameraPose();
	private static final CameraPose LAYER = new CameraPose();
	private static long last;
	private static float clock;

	private CameraMixer() {
	}

	private static final class Shake {
		final Vec3 pos;
		final float strength;
		final float radius;
		final float seconds;
		float age;

		Shake(Vec3 pos, float strength, float radius, float seconds) {
			this.pos = pos;
			this.strength = strength;
			this.radius = radius;
			this.seconds = seconds;
		}
	}

	public static void shake(Vec3 pos, float strength, float radius, float seconds) {
		if (!Float.isFinite(strength + radius + seconds) || strength <= 0 || seconds <= 0) {
			return;
		}
		Shake shake = new Shake(pos, Math.min(strength, 2), radius, Math.min(seconds, 20));
		Minecraft.getInstance().execute(() -> {
			if (SHAKES.size() < MAX_SHAKES) {
				SHAKES.add(shake);
			}
		});
	}

	public static void reset() {
		SHAKES.clear();
		TOTAL.clear();
	}

	public static CameraPose current() {
		return TOTAL;
	}

	/** Раз в кадр, до поворота камеры */
	public static CameraPose update(Player player, float partialTick, boolean firstPerson) {
		long now = Util.getNanos();
		float seconds = Minecraft.getInstance().isPaused() ? 0 : Mth.clamp((now - last) / 1e9f, 0, .1f);
		last = now;
		clock = (clock + seconds) % 3600;
		TOTAL.clear();
		CameraFrame frame = new CameraFrame(player, partialTick, seconds, firstPerson);
		DristCam.layers().forEach((id, effect) -> {
			float weight = DristCam.getWeight(id);
			if (weight <= 0) {
				return;
			}
			LAYER.clear();
			try {
				effect.apply(frame, LAYER);
			} catch (RuntimeException e) {
				// сломанный слой выключаем, игра и остальные слои живут дальше
				LOG.error("Слой камеры {} выключен", id, e);
				DristCam.unregister(id);
				return;
			}
			if (LAYER.isFinite()) {
				TOTAL.add(LAYER, weight);
			}
		});
		shakes(player.getEyePosition(partialTick), seconds);
		// сколько бы слоёв ни сложилось, играть должно быть можно
		TOTAL.yaw = soft(TOTAL.yaw, 8);
		TOTAL.pitch = soft(TOTAL.pitch, 10);
		TOTAL.roll = soft(TOTAL.roll, 18);
		TOTAL.forward = soft(TOTAL.forward, .15f);
		TOTAL.up = soft(TOTAL.up, .18f);
		TOTAL.left = soft(TOTAL.left, .15f);
		TOTAL.fov = soft(TOTAL.fov, 25);
		return TOTAL;
	}

	private static void shakes(Vec3 eye, float seconds) {
		float power = 0;
		for (var it = SHAKES.iterator(); it.hasNext(); ) {
			Shake s = it.next();
			s.age += seconds;
			if (s.age >= s.seconds) {
				it.remove();
				continue;
			}
			float fade = 1 - s.age / s.seconds;
			float near = s.pos == null ? 1 : (float) Mth.clamp(1 - s.pos.distanceTo(eye) / Math.max(s.radius, .01f), 0, 1);
			power += s.strength * fade * fade * near;
		}
		if (power > .001f) {
			power = soft(power, 1.5f);
			TOTAL.yaw += noise(clock * 13, 1) * 2.2f * power;
			TOTAL.pitch += noise(clock * 15, 2) * 2.6f * power;
			TOTAL.roll += noise(clock * 11, 3) * 3.5f * power;
			TOTAL.up += noise(clock * 14, 4) * .05f * power;
		}
	}

	/** Почти без изменений у нуля, плавно упирается в limit */
	static float soft(float value, float limit) {
		return limit * (float) Math.tanh(value / limit);
	}

	/** Плавный шум от -1 до 1 */
	public static float noise(float t, int seed) {
		int i = Mth.floor(t);
		float f = t - i;
		f = f * f * (3 - 2 * f);
		return Mth.lerp(f, hash(i, seed), hash(i + 1, seed));
	}

	private static float hash(int i, int seed) {
		int h = i * 374761393 + seed * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		return ((h ^ (h >>> 16)) & 0xFFFF) / 32767.5f - 1;
	}
}
