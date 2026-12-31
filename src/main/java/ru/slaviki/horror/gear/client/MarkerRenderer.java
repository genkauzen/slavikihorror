package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.MarkerEntity;
import ru.slaviki.horror.gear.Things;

/** Лампа GPS-метки: редкая вспышка своего цвета, видна издалека и в полной темноте */
final class MarkerRenderer implements BlockEntityRenderer<MarkerEntity> {
	static final ResourceLocation LAMP = Things.id("block/marker_lamp");

	MarkerRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(MarkerEntity marker, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		if (marker.works() && TripodRenderer.blink(marker.getLevel().getGameTime(), marker.getBlockPos(), 40, 6)) {
			int rgb = marker.color().rgb;
			TripodRenderer.model(LAMP, pose, buffers, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, LightTexture.FULL_BRIGHT, overlay);
		}
	}

	@Override
	public int getViewDistance() {
		return 96;
	}
}
