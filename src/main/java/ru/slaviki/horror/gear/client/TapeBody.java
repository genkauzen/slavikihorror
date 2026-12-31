package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import ru.slaviki.horror.gear.Tape;

/**
 * Камера на лбу снимает настоящее тело сразу в буфер плёнки 424x240 одним проходом blit
 * (без промежуточного Retina-буфера и лишнего масштабирования).
 */
public final class TapeBody {
	private static final double BACK = .28, UP = .12;
	private static final int FINE = 1;
	private static RenderTarget film;
	private static boolean drawing;

	private TapeBody() {
	}

	public static boolean drawing() {
		return drawing;
	}

	static RenderTarget shoot(Camera camera, float partial) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		RenderTarget screen = mc.getMainRenderTarget();
		if (film == null) {
			film = new TextureTarget(Tape.WIDTH * FINE, Tape.HEIGHT * FINE, true, Minecraft.ON_OSX);
		}
		film.clear(Minecraft.ON_OSX);
		copy(screen, film);
		film.bindWrite(true);

		float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
		Vec3 at = player.getPosition(partial).subtract(camera.getPosition()).subtract(Vec3.directionFromRotation(0, yaw).scale(BACK)).subtract(0, UP, 0);
		var view = RenderSystem.getModelViewStack();
		view.pushMatrix();
		view.mul(new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf())));
		RenderSystem.applyModelViewMatrix();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		var renderers = mc.getEntityRenderDispatcher();
		var buffers = mc.renderBuffers().bufferSource();
		buffers.endBatch();
		drawing = true;
		renderers.setRenderShadow(false);
		try {
			renderers.render(player, at.x, at.y, at.z, yaw, partial, new PoseStack(), buffers, renderers.getPackedLightCoords(player, partial));
			buffers.endBatch();
		} finally {
			drawing = false;
			renderers.setRenderShadow(mc.options.entityShadows().get());
			view.popMatrix();
			RenderSystem.applyModelViewMatrix();
			screen.bindWrite(true);
		}
		return film;
	}

	private static void copy(RenderTarget from, RenderTarget to) {
		GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, from.frameBufferId);
		GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
		GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, GL11C.GL_COLOR_BUFFER_BIT, GL11C.GL_LINEAR);
	}

	static void close() {
		if (film != null) {
			film.destroyBuffers();
			film = null;
		}
	}
}
