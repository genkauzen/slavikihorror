package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.gear.PluggedEntity;
import ru.slaviki.horror.gear.SearchlightBlock;
import ru.slaviki.horror.gear.SearchlightEntity;
import ru.slaviki.horror.gear.Things;

/** Голова прожектора: восемь сторон и наклон моделью блока не повернуть */
final class SearchlightRenderer implements BlockEntityRenderer<SearchlightEntity> {
	static final ResourceLocation YOKE = Things.id("block/searchlight_yoke");
	static final ResourceLocation HEAD = Things.id("block/searchlight_head");
	static final ResourceLocation LENS = Things.id("block/searchlight_lens");

	SearchlightRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(SearchlightEntity light, float partialTick, PoseStack pose, MultiBufferSource buffers, int packed, int overlay) {
		BlockState state = light.getBlockState();
		pose.pushPose();
		pose.translate(.5, SearchlightBlock.PIVOT, .5);
		pose.mulPose(Axis.YP.rotationDegrees(180 - SearchlightBlock.yaw(state)));
		pose.translate(-.5, -SearchlightBlock.PIVOT, -.5);
		// дуга только поворачивается, голова ещё и наклоняется
		TripodRenderer.model(YOKE, pose, buffers, 1, 1, 1, packed, overlay);
		pose.translate(.5, SearchlightBlock.PIVOT, .5);
		pose.mulPose(Axis.XP.rotationDegrees(-SearchlightBlock.pitch(state)));
		pose.translate(-.5, -SearchlightBlock.PIVOT, -.5);
		TripodRenderer.model(HEAD, pose, buffers, 1, 1, 1, packed, overlay);
		if (state.getValue(PluggedEntity.LIT)) {
			TripodRenderer.model(LENS, pose, buffers, 1, .96f, .82f, LightTexture.FULL_BRIGHT, overlay);
		}
		pose.popPose();
	}
}
