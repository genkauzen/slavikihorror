package ru.slaviki.horror.gear.client;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Нажимает за студию кнопки планшета. В его пакете, потому что экран не открыт наружу. */
public final class StudioTablet {
	private StudioTablet() {
	}

	public static void turn(float degrees, int steps) {
		CameraView.aim(degrees, steps);
	}

	public static void map() {
		var screen = Minecraft.getInstance().screen;
		if (screen != null) {
			screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
		}
	}

	/** Последний кадр плёнки, как он уйдёт на кассету */
	public static void tape(java.nio.file.Path out) {
		try {
			var frames = HeadCam.snapshot();
			java.nio.file.Files.write(out, frames.getLast().jpeg());
		} catch (java.io.IOException e) {
			throw new IllegalStateException(e);
		}
	}

	public static void hud(net.minecraft.client.gui.GuiGraphics graphics, net.minecraft.client.DeltaTracker delta) {
		HeadCam.hud(graphics, delta);
	}

	public static void reel(java.nio.file.Path out) {
		var frames = HeadCam.snapshot();
		if (frames.isEmpty()) {
			throw new IllegalStateException("Плёнка пуста");
		}
		try (var stream = new java.io.DataOutputStream(java.nio.file.Files.newOutputStream(out))) {
			ru.slaviki.horror.gear.Tape.write(stream, frames);
		} catch (java.io.IOException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Клавиша ночного режима */
	public static void night() {
		var screen = Minecraft.getInstance().screen;
		if (screen != null) {
			screen.keyPressed(GLFW.GLFW_KEY_N, 0, 0);
		}
	}

	/** Шейдеры перечитаны */
	public static void forget() {
		Fx.reload();
	}

	/** Та же порча картинки, что в игре, но на кадр съёмки */
	public static void effect(com.mojang.blaze3d.pipeline.RenderTarget target, float ticks) {
		Fx.spoil(target, ticks);
	}
}
