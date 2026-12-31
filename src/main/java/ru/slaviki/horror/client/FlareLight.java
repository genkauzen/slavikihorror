package ru.slaviki.horror.client;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.signal.Flares;

/** Ракета на экране: сам огонь и красный свет на всём, над чем открыто небо */
public final class FlareLight {
	private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(1, .22f, .12f), 4), PALE = new DustParticleOptions(new Vector3f(1, .75f, .55f), 2.2f);

	private static final class Shot {
		final Vec3 from;
		int age;

		Shot(Vec3 from) {
			this.from = from;
		}
	}

	private static final List<Shot> SHOTS = new ArrayList<>();
	private static float light;

	private FlareLight() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Flares.Lit.TYPE, (lit, context) -> SHOTS.add(new Shot(lit.from())));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SHOTS.clear());
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null || mc.isPaused()) {
				return;
			}
			SHOTS.forEach(shot -> burn(mc.level, shot));
			SHOTS.removeIf(shot -> shot.age > Flares.LIFE);
			float sum = 0;
			Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
			for (Shot shot : SHOTS) {
				sum = Math.max(sum, Flares.glow(shot.age) * Flares.reach(Flares.at(shot.from, shot.age).subtract(eye).horizontalDistance()));
			}
			light = sum;
		});
	}

	private static void burn(ClientLevel level, Shot shot) {
		Vec3 at = Flares.at(shot.from, ++shot.age), was = Flares.at(shot.from, shot.age - 1);
		if (shot.age < Flares.RISE) {
			for (int i = 0; i < 4; i++) {
				Vec3 p = was.lerp(at, i / 4.);
				level.addAlwaysVisibleParticle(PALE, true, p.x, p.y, p.z, 0, 0, 0);
			}
			level.addAlwaysVisibleParticle(ParticleTypes.SMOKE, true, was.x, was.y, was.z, 0, 0, 0);
			return;
		}
		if (shot.age == Flares.RISE) {
			level.playLocalSound(at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, SoundSource.PLAYERS, 6, .8f, true);
		}
		if (Flares.glow(shot.age) < .15f) {
			return;
		}
		for (int i = 0; i < 3; i++) {
			level.addAlwaysVisibleParticle(i == 0 ? PALE : RED, true, at.x + (level.random.nextDouble() - .5) * .5, at.y + (level.random.nextDouble() - .5) * .5, at.z + (level.random.nextDouble() - .5) * .5, 0, 0, 0);
		}
		if (shot.age % 3 == 0) {
			level.addAlwaysVisibleParticle(ParticleTypes.LAVA, true, at.x, at.y, at.z, 0, 0, 0);
			level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, at.x, at.y + .6, at.z, 0, .03, 0);
		}
	}

	/** Красный свет с неба у камеры, 0..1 */
	public static float light() {
		return SHOTS.isEmpty() ? 0 : light;
	}
}
