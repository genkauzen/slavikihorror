package ru.slaviki.horror.gear.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import ru.slaviki.horror.gear.Things;
import net.minecraft.Util;
import net.minecraft.util.Mth;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.night.Storm;

/** Обработка готового кадра до интерфейса. Свой проход, а не общий слот игры: его занимают паук и эндермен. */
public final class Fx {
	private static final Logger LOG = LogUtils.getLogger();

	private static final class Effect {
		PostChain chain;
		int width, height;
		boolean broken;
		/** Чей кадр лежит в цели ghost: после смены камеры старый не показываем */
		Glitch keeps;
	}

	/** Цепочка намертво привязана к своему буферу, а буферов бывает два: окно и кадр съёмки в студии */
	private record Key(String name, RenderTarget screen) {
	}

	private static final Map<Key, Effect> EFFECTS = new HashMap<>();

	private static final float LOW = 0.12F;
	private static long step, rolled;
	private static float seed, roll;
	private static boolean capturedThisFrame;

	private Fx() {
	}

	/** Мир нарисован, рук интерфейса ещё нет: на плёнку вместо них идёт тело */
	public static void beforeHands(Camera camera, float partial) {
		Minecraft mc = Minecraft.getInstance();
		capturedThisFrame = false;
		if (HeadCam.due() && !CameraView.active() && !MonitorCapture.active() && !camera.isDetached() && camera.getEntity() == mc.player && !mc.player.isSleeping()) {
			HeadCam.capture(TapeBody.shoot(camera, partial));
			capturedThisFrame = true;
		}
	}

	/** Мир и руки уже нарисованы, интерфейса ещё нет */
	public static void afterWorld(float ticks) {
		if (MonitorCapture.active()) {
			capturedThisFrame = false;
			return;
		}
		if (capturedThisFrame) {
			capturedThisFrame = false;
			HeadCam.pollOnly();
		} else {
			HeadCam.capture(Minecraft.getInstance().getMainRenderTarget());
		}
		spoil(Minecraft.getInstance().getMainRenderTarget(), ticks);
	}

	/** Испортить готовый кадр так, как его видит прибор. Студия зовёт это и для своих кадров */
	static void spoil(RenderTarget screen, float ticks) {
		if (MonitorCapture.active()) {
			return;
		}
		if (CameraView.active()) {
			draw("night", screen, signal(Minecraft.getInstance()), ticks);
		} else if (HeadCam.filming()) {
			draw("vhs", screen, HeadCam.noise(), ticks);
		}
	}

	/** Запустить night.json на произвольном TextureTarget (для настенного монитора) */
	public static void applyMonitorNight(RenderTarget screen, boolean night, float noise) {
		Minecraft mc = Minecraft.getInstance();
		Effect effect = EFFECTS.computeIfAbsent(new Key("night", screen), key -> new Effect());
		if (effect.chain == null && !effect.broken) {
			try {
				effect.chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), screen, Things.id("shaders/post/night.json"));
			} catch (Exception e) {
				effect.broken = true;
				LOG.error("Эффект night для монитора не загрузился", e);
			}
		}
		if (effect.chain == null) {
			return;
		}
		if (effect.width != screen.width || effect.height != screen.height) {
			effect.width = screen.width;
			effect.height = screen.height;
			effect.chain.resize(screen.width, screen.height);
			effect.keeps = null;
		}
		long now = Util.getMillis() / 50;
		if (now != step) {
			step = now;
			seed = (float) Math.random();
			if (now / 8 != rolled) {
				rolled = now / 8;
				roll = (float) Math.random();
			}
		}
		effect.chain.setUniform("Noise", noise);
		effect.chain.setUniform("Seed", seed);
		effect.chain.setUniform("Roll", roll);
		effect.chain.setUniform("Night", night ? 1 : 0);
		effect.chain.setUniform("Monitor", 1f);
		effect.chain.setUniform("Tear", 0f);
		effect.chain.setUniform("TearAt", 0f);
		effect.chain.setUniform("TearTall", 0f);
		effect.chain.setUniform("Smear", 0f);
		effect.chain.setUniform("Ghost", 0f);
		effect.chain.setUniform("Negative", 0f);
		RenderSystem.disableBlend();
		RenderSystem.disableDepthTest();
		RenderSystem.resetTextureMatrix();
		effect.chain.process(0f);
		screen.bindWrite(true);
	}

	private static float signal(Minecraft mc) {
		float near = CameraView.noise() * 0.845F;
		float storm = mc.level == null ? 0.0F : Storm.force(mc.level, 1.0F) * 0.35F;
		float low = 0.0F;
		TripodEntity camera = CameraView.tripod();
		if (camera != null) {
			low = Mth.clamp(1.0F - camera.part() / 0.12F, 0.0F, 1.0F) * 0.5F;
		}

		return 1.0F - (1.0F - near) * (1.0F - storm) * (1.0F - low);
	}

	private static void draw(String name, RenderTarget screen, float noise, float ticks) {
		Minecraft mc = Minecraft.getInstance();
		Effect effect = EFFECTS.computeIfAbsent(new Key(name, screen), key -> new Effect());
		if (effect.chain == null && !effect.broken) {
			try {
				effect.chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), screen, Things.id("shaders/post/" + name + ".json"));
			} catch (Exception e) {
				effect.broken = true;     // без эффекта играть можно, а падать из-за него нельзя
				LOG.error("Эффект {} не загрузился", name, e);
			}
		}
		if (effect.chain == null) {
			return;
		}
		if (effect.width != screen.width || effect.height != screen.height) {
			effect.width = screen.width;
			effect.height = screen.height;
			effect.chain.resize(screen.width, screen.height);
			effect.keeps = null;
		}
		long now = net.minecraft.Util.getMillis() / 50;      // зерно меняется 20 раз в секунду при любой частоте кадров
		if (now != step) {
			step = now;
			seed = (float) Math.random();
			if (now / 8 != rolled) {
				rolled = now / 8;
				roll = (float) Math.random();
			}
		}
		effect.chain.setUniform("Noise", noise);
		effect.chain.setUniform("Seed", seed);
		if (CameraView.active()) {
			glitch(effect, screen);
		} else if ("vhs".equals(name)) {
			effect.chain.setUniform("Time", (net.minecraft.Util.getMillis() % 1_000_000L) / 1000.0F);
		}
		RenderSystem.disableBlend();
		RenderSystem.disableDepthTest();
		RenderSystem.resetTextureMatrix();
		effect.chain.process(ticks);
		screen.bindWrite(true);
	}

	private static void glitch(Effect effect, RenderTarget screen) {
		Glitch glitch = CameraView.glitch();
		if (glitch.keeps()) {
			RenderTarget ghost = effect.chain.getTempTarget("ghost");
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, screen.frameBufferId);
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, ghost.frameBufferId);
			GlStateManager._glBlitFrameBuffer(0, 0, screen.width, screen.height, 0, 0, ghost.width, ghost.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
			effect.keeps = glitch;
			glitch.kept();
		}
		effect.chain.setUniform("Roll", roll);
		effect.chain.setUniform("Night", NightEye.on() ? 1 : 0);
		effect.chain.setUniform("Monitor", 0f);
		effect.chain.setUniform("Tear", glitch.tear());
		effect.chain.setUniform("TearAt", glitch.at());
		effect.chain.setUniform("TearTall", glitch.tall());
		effect.chain.setUniform("Smear", glitch.smear());
		effect.chain.setUniform("Ghost", effect.keeps == glitch ? glitch.ghost() : 0);
		effect.chain.setUniform("Negative", glitch.negative() ? 1 : 0);
	}

	private static void release(Effect effect) {
		if (effect.chain != null) {
			effect.chain.close();
			effect.chain = null;
			effect.width = 0;
		}
	}

	static void releaseTarget(RenderTarget screen) {
		EFFECTS.entrySet().removeIf(entry -> {
			if (entry.getKey().screen() == screen) {
				release(entry.getValue());
				return true;
			}
			return false;
		});
	}

	/** После F3+T шейдеры читаются заново */
	static void reload() {
		EFFECTS.values().forEach(effect -> {
			release(effect);
			effect.broken = false;
		});
	}

	static void close() {
		EFFECTS.values().forEach(Fx::release);
		EFFECTS.clear();
	}
}
