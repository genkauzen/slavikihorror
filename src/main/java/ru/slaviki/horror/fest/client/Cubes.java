package ru.slaviki.horror.fest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.fest.FestInit;

/** Цветные и текстурные брусочки для рисовальщиков блоков. */
final class Cubes {
	static final ResourceLocation WHITE = FestInit.id("textures/white.png");

	private Cubes() {
	}

	static VertexConsumer of(MultiBufferSource buffers, ResourceLocation texture) {
		return buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
	}

	static void box(VertexConsumer out, PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1, int color, int light) {
		PoseStack.Pose p = pose.last();
		float u = Math.min(1, Math.max(x1 - x0, z1 - z0)), v = Math.min(1, y1 - y0);
		face(out, p, color, light, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, u, u);
		face(out, p, color, light, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, u, u);
		face(out, p, color, light, 0, 0, -1, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, u, v);
		face(out, p, color, light, 0, 0, 1, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, u, v);
		face(out, p, color, light, -1, 0, 0, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1, u, v);
		face(out, p, color, light, 1, 0, 0, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0, u, v);
	}

	private static void face(VertexConsumer out, PoseStack.Pose p, int color, int light, float nx, float ny, float nz,
			float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz, float u, float v) {
		vertex(out, p, ax, ay, az, color, 0, 0, light, nx, ny, nz);
		vertex(out, p, bx, by, bz, color, u, 0, light, nx, ny, nz);
		vertex(out, p, cx, cy, cz, color, u, v, light, nx, ny, nz);
		vertex(out, p, dx, dy, dz, color, 0, v, light, nx, ny, nz);
	}

	private static void vertex(VertexConsumer out, PoseStack.Pose p, float x, float y, float z, int color, float u, float v, int light, float nx, float ny, float nz) {
		// для лампочек свет полный и нормаль вверх, чтобы бока не темнели
		boolean bright = light == LightTexture.FULL_BRIGHT;
		out.addVertex(p, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
				.setNormal(p, bright ? 0 : nx, bright ? 1 : ny, bright ? 0 : nz);
	}
}
