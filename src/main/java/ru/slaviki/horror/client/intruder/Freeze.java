package ru.slaviki.horror.client.intruder;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.Things;

/**
 * Последний кадр камеры на голове. Её хозяина уже нет, а плёнка заела: картинка стоит, рвётся полосами и схлопывается в линию.
 * Снимается один раз прямо с готового кадра, поэтому на нём ровно то, что человек видел.
 */
final class Freeze {
	private static final int STRIPS = 40, COLLAPSE = 4;

	private static TextureTarget kept;
	/** Кадр снят; решено - уже проверили, есть ли на голове камера */
	private static boolean taken, decided;

	private Freeze() {
	}

	/** t - тиков от последнего мига, lasts - сколько плёнка держит кадр */
	static void draw(GuiGraphics gui, float t, float lasts) {
		Minecraft mc = Minecraft.getInstance();
		if (t < 0 || mc.player == null) {
			taken = decided = false;
			return;
		}
		if (!decided) {
			decided = true;
			var head = mc.player.getItemBySlot(EquipmentSlot.HEAD);
			if (head.is(Things.HEADCAM) && Battery.works(head)) {
				gui.flush();
				take(mc.getMainRenderTarget());
			}
		}
		if (!taken) {
			return;
		}
		int w = gui.guiWidth(), h = gui.guiHeight();
		gui.fill(0, 0, w, h, 0xFF000000);
		if (t > lasts) {
			return;
		}
		gui.flush();
		float flat = Mth.clamp((t - lasts + COLLAPSE) / COLLAPSE, 0, 1);
		float tall = h * Math.max(.006f, 1 - flat * flat * (3 - 2 * flat)), top = (h - tall) / 2;
		float wide = w * (1 - .55f * flat * flat * flat), side = (w - wide) / 2;
		int step = (int) (t * 1.4f);
		float torn = .25f + .75f * Mth.clamp(t / lasts, 0, 1);      // чем дольше стоит, тем хуже держится
		float jump = noise(step, 99) > .93f ? noise(step, 98) * .12f * torn : 0;
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, kept.getColorTextureId());
		RenderSystem.enableBlend();
		Matrix4f at = gui.pose().last().pose();
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		for (int i = 0; i < STRIPS; i++) {
			float v0 = i / (float) STRIPS, v1 = (i + 1f) / STRIPS;
			float slip = Math.abs(noise(step, i)) > 1 - .22f * torn ? noise(step, i + 50) * .09f * torn : noise(step, i + 150) * .002f;
			if (i > STRIPS - 5) {
				slip += .05f * (i - STRIPS + 5) * noise(step, 7);      // низ кадра у кассеты всегда рваный
			}
			float from = Mth.positiveModulo(v0 + jump, 1), till = from + 1f / STRIPS;
			int light = (int) (255 * Math.min(1, .96f + .08f * noise(step, i / 6 + 300) + flat));
			int color = 0xFF << 24 | light << 16 | (int) (light * .93f) << 8 | (int) (light * .9f);
			float y0 = top + tall * v0, y1 = top + tall * v1;
			buffer.addVertex(at, side, y0, 0).setUv(slip, 1 - from).setColor(color);
			buffer.addVertex(at, side, y1, 0).setUv(slip, 1 - till).setColor(color);
			buffer.addVertex(at, side + wide, y1, 0).setUv(1 + slip, 1 - till).setColor(color);
			buffer.addVertex(at, side + wide, y0, 0).setUv(1 + slip, 1 - from).setColor(color);
		}
		BufferUploader.drawWithShader(buffer.buildOrThrow());
		// снег в разрывах и белая линия, когда схлопнулось
		for (int i = 0; i < 26 * torn; i++) {
			int y = (int) (top + tall * (.5f + .5f * noise(step, i + 400))), x = (int) (w * (.5f + .5f * noise(step, i + 500)));
			gui.fill(x, y, x + 4 + (int) (26 * Math.abs(noise(step, i + 600))), y + 1, 0x66FFFFFF);
		}
		if (flat > .6f) {
			gui.fill((int) side, h / 2 - 1, (int) (side + wide), h / 2 + 1, (int) (255 * flat) << 24 | 0xF2F4EE);
		}
	}

	private static float noise(int step, int salt) {
		long hash = (step * 0x632BE59BD9B4E019L + salt + 1) * 0x9E3779B97F4A7C15L;
		hash ^= hash >>> 32;
		hash *= 0xD6E8FEB86659FD93L;
		return (hash >>> 40 & 0xFFFF) / 32767.5f - 1;
	}

	private static void take(RenderTarget main) {
		if (kept == null || kept.width != main.width || kept.height != main.height) {
			if (kept != null) {
				kept.destroyBuffers();
			}
			kept = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
		}
		int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, kept.frameBufferId);
		GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
		taken = true;
	}
}
