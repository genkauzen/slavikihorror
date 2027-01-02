package ru.slaviki.horror.fest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import ru.slaviki.horror.fest.FestInit;
import ru.slaviki.horror.fest.FirBlock;
import ru.slaviki.horror.fest.FirEntity;

/** Ёлка из ярусов: растёт по ступеням, на ветках шары, на третьей - огни и звезда. */
final class FirRenderer implements BlockEntityRenderer<FirEntity> {
	private static final ResourceLocation NEEDLE = FestInit.id("textures/block/needle.png"), SNOW = FestInit.id("textures/block/snow.png"),
			WOOD = FestInit.id("textures/block/wood.png"), POT = FestInit.id("textures/block/cloth_red.png");
	private static final int[] BALL = {0xFFD8453C, 0xFFE2AE45, 0xFF4B7FD0, 0xFFC4D0DC, 0xFF4E9A62, 0xFF9B66BE, 0xFFF0F4FA, 0xFFE38BAE};
	private static final int[] LAMP = {0xFFFFD24A, 0xFFFF6A52, 0xFF6AA8FF, 0xFF6BE58A};

	FirRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(FirEntity fir, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		int stage = fir.getBlockState().getValue(FirBlock.STAGE);
		float size = switch (stage) {
			case 0 -> .45f;
			case 1 -> 1f;
			case 2 -> 1.75f;
			default -> 2.75f;
		};
		pose.pushPose();
		pose.translate(.5, 0, .5);
		if (stage == 0) {
			Cubes.box(Cubes.of(buffers, POT), pose, -.16f, 0, -.16f, .16f, .2f, .16f, -1, light);
		}
		float foot = stage == 0 ? .2f : size * .12f;
		Cubes.box(Cubes.of(buffers, WOOD), pose, -size * .045f - .02f, stage == 0 ? .2f : 0, -size * .045f - .02f, size * .045f + .02f, foot + size * .3f, size * .045f + .02f, -1, light);
		int tiers = stage + 2;
		float tall = (size - foot * .5f) / tiers;
		for (int i = 0; i < tiers; i++) {
			float wide = size * .42f * (1 - i / (float) (tiers + .6f)), y = foot + i * tall * .86f;
			pose.pushPose();
			pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(i * 31));
			Cubes.box(Cubes.of(buffers, NEEDLE), pose, -wide, y, -wide, wide, y + tall * .5f, wide, -1, light);
			Cubes.box(Cubes.of(buffers, NEEDLE), pose, -wide * .65f, y + tall * .5f, -wide * .65f, wide * .65f, y + tall, wide * .65f, -1, light);
			// снег лежит по краю яруса
			Cubes.box(Cubes.of(buffers, SNOW), pose, -wide * .98f, y + tall * .5f, -wide * .98f, -wide * .55f, y + tall * .56f, -wide * .6f, -1, light);
			Cubes.box(Cubes.of(buffers, SNOW), pose, wide * .45f, y + tall * .5f, wide * .55f, wide * .98f, y + tall * .56f, wide * .98f, -1, light);
			pose.popPose();
		}
		VertexConsumer plain = Cubes.of(buffers, Cubes.WHITE);
		int[] balls = fir.balls();
		float top = foot + (tiers - 1) * tall * .86f + tall;
		for (int i = 0; i < balls.length; i++) {
			// золотой угол: шары расходятся по всей кроне, как бы их ни вешали
			float h = .08f + .8f * ((i * .381966f) % 1), a = i * 2.39996f;
			float r = size * .42f * (1 - h * .82f) + .05f, y = foot + h * (top - foot);
			float x = Mth.cos(a) * r, z = Mth.sin(a) * r, k = .065f;
			Cubes.box(plain, pose, x - k, y - k, z - k, x + k, y + k, z + k, BALL[balls[i]], light);
			Cubes.box(plain, pose, x - .015f, y + k, z - .015f, x + .015f, y + k + .04f, z + .015f, 0xFFD8B860, light);
		}
		if (stage >= 2) {
			long time = fir.getLevel() == null ? 0 : fir.getLevel().getGameTime();
			for (int i = 0; i < stage * 14; i++) {
				float h = i / (stage * 14f), a = i * 1.15f;
				float r = size * .44f * (1 - h * .82f) + .02f, y = foot + h * (top - foot) + .06f;
				boolean on = (time / 12 + i) % 3 != 0;
				float x = Mth.cos(a) * r, z = Mth.sin(a) * r, k = .022f;
				Cubes.box(plain, pose, x - k, y - k, z - k, x + k, y + k, z + k, on ? LAMP[i % LAMP.length] : 0xFF4A4030, on ? LightTexture.FULL_BRIGHT : light);
			}
		}
		if (stage == 3) {
			Cubes.box(plain, pose, -.04f, top, -.04f, .04f, top + .26f, .04f, 0xFFFFD860, LightTexture.FULL_BRIGHT);
			Cubes.box(plain, pose, -.13f, top + .09f, -.035f, .13f, top + .17f, .035f, 0xFFFFD860, LightTexture.FULL_BRIGHT);
			Cubes.box(plain, pose, -.035f, top + .09f, -.13f, .035f, top + .17f, .13f, 0xFFFFD860, LightTexture.FULL_BRIGHT);
		}
		pose.popPose();
	}

	@Override
	public boolean shouldRenderOffScreen(FirEntity fir) {
		return true;
	}
}
