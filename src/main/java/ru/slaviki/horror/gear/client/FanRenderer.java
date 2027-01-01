package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.FanBlock;
import ru.slaviki.horror.gear.FanEntity;
import ru.slaviki.horror.gear.Things;

/** Голова вентилятора водит из стороны в сторону, лопасти крутятся */
final class FanRenderer implements BlockEntityRenderer<FanEntity> {
	static final ResourceLocation HEAD = Things.id("block/fan_head");
	static final ResourceLocation BLADES = Things.id("block/fan_blades");
	/** Высота оси лопастей */
	private static final float AXLE = 9.5f / 16;

	FanRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(FanEntity fan, float partial, PoseStack pose, MultiBufferSource buffers, int packed, int overlay) {
		pose.pushPose();
		pose.translate(.5, AXLE, .5);
		pose.mulPose(Axis.YP.rotationDegrees(180 - fan.getBlockState().getValue(FanBlock.FACING).toYRot() + fan.swing(partial)));
		pose.translate(-.5, -AXLE, -.5);
		TripodRenderer.model(HEAD, pose, buffers, 1, 1, 1, packed, overlay);
		pose.translate(.5, AXLE, .5);
		pose.mulPose(Axis.ZP.rotationDegrees(fan.turn(partial)));
		pose.translate(-.5, -AXLE, -.5);
		TripodRenderer.model(BLADES, pose, buffers, 1, 1, 1, packed, overlay);
		pose.popPose();
	}
}
