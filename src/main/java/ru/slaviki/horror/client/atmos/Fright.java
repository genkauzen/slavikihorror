package ru.slaviki.horror.client.atmos;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import ru.drist.cam.api.DristCam;
import ru.slaviki.horror.client.DarkNight;
import ru.slaviki.horror.client.intruder.VeilsClient;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.Sight;

/**
 * Испуг: игрок сам разглядел Intruder, и на миг проваливаются цвет, края и звук леса.
 * За стеной, в темноте и в чужом облике картинка молчит: экран не должен работать радаром.
 */
public final class Fright {
	/** Столько тиков надо его не видеть, чтобы вздрогнуть снова */
	private static final int FORGET = 20 * 14;
	private static final double CLOSE = 14;
	private static final int RISE = 2, HOLD = 10, FADE = 28;

	private static ClientLevel level;
	private static int unseen = FORGET;
	private static int age = RISE + HOLD + FADE;

	private Fright() {
	}

	static void tick(Minecraft mc) {
		if (mc.level != level) {
			level = mc.level;
			unseen = FORGET;
			age = RISE + HOLD + FADE;
		}
		if (mc.isPaused()) {
			return;
		}
		age++;
		double near = sees(mc);
		if (near < 0) {
			unseen++;
			return;
		}
		if (unseen >= FORGET) {
			age = 0;
			if (near < CLOSE) {
				DristCam.shake(.18f, .24f);
			}
		}
		unseen = 0;
	}

	private static double sees(Minecraft mc) {
		double best = -1;
		for (Entity entity : mc.level.entitiesForRendering()) {
			// друг, Санта и сугроб пугать не должны: иначе экран выдаст подмену
			if (entity instanceof Intruder body && !body.isInvisible() && body.mimic() == null && body.guise() == Intruder.Guise.NONE
					&& VeilsClient.mask(body.getId()) == null) {
				Vec3 face = body.eyes();
				if (Sight.notices(mc.player, face, Math.max(DarkNight.at(mc.level, face), DarkNight.flash()))) {
					double far = mc.player.getEyePosition().distanceTo(face);
					if (best < 0 || far < best) {
						best = far;
					}
				}
			}
		}
		return best;
	}

	/** 0..1 */
	static float force(float partial) {
		float t = age + partial;
		float x = t < RISE ? t / RISE : 1 - Mth.clamp((t - RISE - HOLD) / FADE, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/** Во столько раз тише лес и ветер */
	static float quiet() {
		return 1 - .75f * force(0);
	}
}
