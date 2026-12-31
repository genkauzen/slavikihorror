package ru.slaviki.horror.gear.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/** Камера на ремне: отстаёт от резкого поворота, доезжает и качается, при ударе о землю клюёт вниз. Сдвиг в долях запаса по краям кадра. */
final class Strap {
	/** Какая часть картинки остаётся, остальное - запас под качание */
	static final float KEEP = .9f;
	private static final float SPRING = 170, DAMP = 9;
	private float x, y, vx, vy;
	private float yaw, pitch;
	private double fall;
	private long at;

	void move(LocalPlayer player, float partial, long now) {
		float newYaw = player.getViewYRot(partial), newPitch = player.getViewXRot(partial);
		double newFall = player.getDeltaMovement().y;
		float time = (now - at) / 1000f;
		if (time > .5f) {
			x = y = vx = vy = 0;
		} else {
			x -= Mth.wrapDegrees(newYaw - yaw) * .035f;
			y += (newPitch - pitch) * .035f;
			if (player.onGround() && fall < -.3) {
				vy += (float) fall * 22;
			}
			for (float left = time; left > 0; left -= .01f) {
				float step = Math.min(.01f, left);
				vx += (-x * SPRING - vx * DAMP) * step;
				vy += (-y * SPRING - vy * DAMP) * step;
				x += vx * step;
				y += vy * step;
			}
		}
		x = Mth.clamp(x, -1, 1);
		y = Mth.clamp(y, -1, 1);
		yaw = newYaw;
		pitch = newPitch;
		fall = newFall;
		at = now;
	}

	/** Дыхание: чуть-чуть, даже когда стоишь */
	float x() {
		return Mth.clamp(x + (float) Math.sin(at * .0011) * .07f, -1, 1);
	}

	float y() {
		return Mth.clamp(y + (float) Math.sin(at * .0019) * .1f, -1, 1);
	}
}
