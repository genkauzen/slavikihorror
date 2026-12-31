package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.gear.Harness;
import ru.slaviki.horror.gear.Snowshoes;
import ru.slaviki.horror.gear.Things;

/** Снегоступы на ногах и пояс на поясе: друзьям видно, кто во что одет */
final class WornRenderer {
	static final ResourceLocation SHOE = Things.id("item/snowshoe_worn");
	private static final ResourceLocation BELT = Things.id("textures/models/harness.png");
	private static HumanoidModel<LivingEntity> belt;

	private WornRenderer() {
	}

	static void init() {
		ArmorRenderer.register(WornRenderer::shoes, Snowshoes.ITEM);
		ArmorRenderer.register(WornRenderer::harness, Harness.ITEM);
	}

	private static void shoes(PoseStack pose, MultiBufferSource buffers, ItemStack stack, LivingEntity who, EquipmentSlot slot, int light, HumanoidModel<LivingEntity> body) {
		for (ModelPart leg : new ModelPart[]{body.rightLeg, body.leftLeg}) {
			pose.pushPose();
			leg.translateAndRotate(pose);
			// у тела игрока верх внизу и лицо к северу; подошва - 12 точек ниже бедра
			pose.translate(leg == body.rightLeg ? -.6 / 16 : .6 / 16, 12 / 16., 0);      // чуть врозь, чтобы не задевали друг друга
			pose.mulPose(Axis.ZP.rotationDegrees(180));
			pose.translate(-.5, 0, -.5);
			TripodRenderer.model(SHOE, pose, buffers, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
		}
	}

	private static void harness(PoseStack pose, MultiBufferSource buffers, ItemStack stack, LivingEntity who, EquipmentSlot slot, int light, HumanoidModel<LivingEntity> body) {
		if (belt == null) {
			belt = new HumanoidModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
		}
		body.copyPropertiesTo(belt);
		belt.setAllVisible(false);
		belt.body.visible = belt.rightLeg.visible = belt.leftLeg.visible = true;
		ArmorRenderer.renderPart(pose, buffers, light, stack, belt, BELT);
	}
}
