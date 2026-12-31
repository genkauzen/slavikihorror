package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.intruder.Intruder;

/** Голова камеры: поворот и наклон любые, красная лампа мигает, пока есть заряд */
final class TripodRenderer implements BlockEntityRenderer<TripodEntity> {
	static final ResourceLocation HEAD = Things.id("block/camera_head");
	static final ResourceLocation LAMP = Things.id("block/camera_lamp");

	TripodRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(TripodEntity camera, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		if (CameraView.isAt(camera.getBlockPos())) {
			return;     // смотрим изнутри этой камеры
		}
		Intruder eater = Meal.of(camera.getBlockPos());
		if (camera.taken(eater == null ? -1 : eater.feastAge(partialTick))) {
			return;     // головка у него в руке, на земле одни ноги. Соседний штатив его не касается
		}
		pose.pushPose();
		pose.translate(.5, TripodEntity.PIVOT, .5);
		pose.mulPose(Axis.YP.rotationDegrees(180 - camera.yaw(partialTick)));
		pose.mulPose(Axis.XP.rotationDegrees(-camera.pitch()));
		pose.translate(-.5, -TripodEntity.PIVOT, -.5);
		model(HEAD, pose, buffers, 1, 1, 1, light, overlay);
		if (camera.light()) {
			pose.pushPose();
			pose.translate(-3.4 / 16, 0, -.5 / 16);
			model(LAMP, pose, buffers, 1f, .96f, .82f, LightTexture.FULL_BRIGHT, overlay);
			pose.popPose();
		}
		if (camera.works() && blink(camera.getLevel().getGameTime(), camera.getBlockPos(), 30, 5)) {
			model(LAMP, pose, buffers, 1, .13f, .07f, LightTexture.FULL_BRIGHT, overlay);
		}
		pose.popPose();
	}

	/** Соседние приборы мигают вразнобой */
	static boolean blink(long time, BlockPos pos, int period, int on) {
		return Math.floorMod(time + pos.hashCode() * 7L, (long) period) < on;
	}

	static void model(ResourceLocation id, PoseStack pose, MultiBufferSource buffers, float r, float g, float b, int light, int overlay) {
		var mc = Minecraft.getInstance();
		var model = mc.getModelManager().getModel(id);
		if (model != null) {
			mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), null, model, r, g, b, light, overlay);
		}
	}
}
