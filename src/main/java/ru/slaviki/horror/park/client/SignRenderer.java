package ru.slaviki.horror.park.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import org.joml.Matrix4f;
import ru.slaviki.horror.park.Crossings;
import ru.slaviki.horror.park.ParkInit;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.park.SignEntity;

/** Указатель: два столба, синяя доска с белой каймой, строки со стрелками. У Зарянска строка закрашена: его не должно быть на картах */
final class SignRenderer implements BlockEntityRenderer<SignEntity> {
	private static final net.minecraft.resources.ResourceLocation WHITE = net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/misc/white.png");
	private static final float WIDE = 1.45f, ROW = .36f, LOW = 1.35f;
	private final Font font;

	SignRenderer(BlockEntityRendererProvider.Context context) {
		font = context.getFont();
	}

	@Override
	public void render(SignEntity sign, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		var state = sign.getBlockState();
		if (!state.is(ParkInit.SIGN)) {
			return;
		}
		int rows = Math.max(1, sign.lines().size());
		float high = rows * ROW + .12f;
		pose.pushPose();
		pose.translate(.5, 0, .5);
		pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(HorizontalDirectionalBlock.FACING).toYRot()));
		VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
		for (int side = -1; side <= 1; side += 2) {
			box(pose, solid, side * .95f - .05f, 0, -.05f, side * .95f + .05f, LOW + high, .05f, 0xFF5E6466, light);
		}
		box(pose, solid, -WIDE, LOW, .05f, WIDE, LOW + high, .1f, 0xFFC9CED0, light);
		box(pose, solid, -WIDE + .05f, LOW + .05f, .1f, WIDE - .05f, LOW + high - .05f, .105f, 0xFF274A78, light);
		// снег на верхней кромке
		box(pose, solid, -WIDE, LOW + high, .02f, WIDE, LOW + high + .06f, .14f, 0xFFF2F6FA, light);
		for (int i = 0; i < sign.lines().size(); i++) {
			Crossings.Line line = sign.lines().get(i);
			float y = LOW + high - .1f - i * ROW;
			pose.pushPose();
			pose.translate(-WIDE + .14f, y, .112f);
			arrow(pose, solid, line.way(), light);
			pose.popPose();
			Component name = Component.translatable("place.slaviki_park." + line.to().id()), far = Component.translatable("sign.slaviki_park.far", line.far() / 10 * 10);
			text(pose, buffers, name, -WIDE + .5f, y, 1.55f, light, false);
			text(pose, buffers, far, WIDE - .14f, y, .7f, light, true);
			if (line.to() == Place.ZARYANSK) {
				box(pose, solid, -WIDE + .46f, y - .22f, .114f, WIDE - .8f, y - .06f, .118f, 0xFF1B2F4B, light);
			}
		}
		pose.popPose();
	}

	private void text(PoseStack pose, MultiBufferSource buffers, Component text, float x, float y, float most, int light, boolean right) {
		float scale = Math.min(.026f, most / Math.max(1, font.width(text)));
		pose.pushPose();
		pose.translate(x, y - .03f - (.026f - scale) * 4, .113f);
		pose.scale(scale, -scale, scale);
		font.drawInBatch(text, right ? -font.width(text) : 0, 0, 0xFFF4F7FA, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, Math.max(light, LightTexture.pack(2, 0)));
		pose.popPose();
	}

	private static void arrow(PoseStack pose, VertexConsumer out, int way, int light) {
		pose.translate(.13f, -.14f, 0);
		pose.mulPose(Axis.ZP.rotationDegrees(way * -90));
		box(pose, out, -.025f, -.1f, 0, .025f, .05f, .002f, 0xFFF4F7FA, light);
		for (int i = 0; i < 4; i++) {
			box(pose, out, -.1f + i * .025f, .02f + i * .022f, 0, .1f - i * .025f, .045f + i * .022f, .002f, 0xFFF4F7FA, light);
		}
	}

	private static void box(PoseStack pose, VertexConsumer out, float x1, float y1, float z1, float x2, float y2, float z2, int color, int light) {
		float[][] faces = {{x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, 0, 0, 1}, {x2, y1, z1, x1, y1, z1, x1, y2, z1, x2, y2, z1, 0, 0, -1}, {x1, y2, z2, x2, y2, z2, x2, y2, z1, x1, y2, z1, 0, 1, 0},
				{x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, 0, -1, 0}, {x2, y1, z2, x2, y1, z1, x2, y2, z1, x2, y2, z2, 1, 0, 0}, {x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, -1, 0, 0}};
		Matrix4f at = pose.last().pose();
		for (float[] f : faces) {
			for (int i = 0; i < 4; i++) {
				out.addVertex(at, f[i * 3], f[i * 3 + 1], f[i * 3 + 2]).setColor(color).setUv(i % 3 == 0 ? 0 : 1, i < 2 ? 0 : 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), f[12], f[13], f[14]);
			}
		}
	}

	@Override
	public int getViewDistance() {
		return 96;
	}
}
