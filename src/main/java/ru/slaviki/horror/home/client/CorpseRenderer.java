package ru.slaviki.horror.home.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.ResolvableProfile;
import ru.slaviki.horror.home.Corpse;

/** Скин хозяина, лежит на спине, руки-ноги у каждого тела раскинуты по-своему */
final class CorpseRenderer extends EntityRenderer<Corpse> {
	private final PlayerModel<LivingEntity> wide;
	private final PlayerModel<LivingEntity> slim;

	CorpseRenderer(EntityRendererProvider.Context context) {
		super(context);
		wide = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
		slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
		wide.young = false;
		slim.young = false;
	}

	@Override
	public boolean shouldRender(Corpse corpse, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
		return !HomeClient.dreams(corpse) && super.shouldRender(corpse, frustum, x, y, z);
	}

	@Override
	public void render(Corpse corpse, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
		PlayerSkin skin = skin(corpse);
		PlayerModel<LivingEntity> model = skin.model() == PlayerSkin.Model.SLIM ? slim : wide;
		pose(model, RandomSource.create(corpse.poseSeed()));
		pose.pushPose();
		pose.translate(0, .14, 0);
		pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
		// лицом вверх: модель стоит по -Y (ноги вниз), кладём на спину и центрируем по длине
		pose.mulPose(Axis.XP.rotationDegrees(90));
		pose.translate(0, -.9375 + .001, 0);
		pose.scale(-.9375f, -.9375f, .9375f);
		pose.translate(0, -1.5, 0);
		model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, OverlayTexture.NO_OVERLAY, -1);
		pose.popPose();
		super.render(corpse, yaw, partialTick, pose, buffers, light);
	}

	private static void pose(PlayerModel<LivingEntity> model, RandomSource random) {
		set(model.head, 0, between(random, -.6f, .6f), between(random, -.2f, .2f));
		set(model.rightArm, between(random, -.25f, 0), 0, between(random, .15f, 1.3f));
		set(model.leftArm, between(random, -.25f, 0), 0, -between(random, .15f, 1.3f));
		set(model.rightLeg, between(random, -.08f, 0), 0, between(random, .02f, .3f));
		set(model.leftLeg, between(random, -.08f, 0), 0, -between(random, .02f, .3f));
		model.hat.copyFrom(model.head);
		model.rightSleeve.copyFrom(model.rightArm);
		model.leftSleeve.copyFrom(model.leftArm);
		model.rightPants.copyFrom(model.rightLeg);
		model.leftPants.copyFrom(model.leftLeg);
		model.jacket.copyFrom(model.body);
	}

	private static float between(RandomSource random, float from, float to) {
		return from + random.nextFloat() * (to - from);
	}

	private static void set(ModelPart part, float x, float y, float z) {
		part.setRotation(x, y, z);
	}

	private static PlayerSkin skin(Corpse corpse) {
		ResolvableProfile profile = corpse.profile();
		return profile == null ? DefaultPlayerSkin.get(corpse.getUUID())
				: Minecraft.getInstance().getSkinManager().getInsecureSkin(profile.gameProfile());
	}

	@Override
	public ResourceLocation getTextureLocation(Corpse corpse) {
		return skin(corpse).texture();
	}

	/** Имя над телом только когда смотришь на него */
	@Override
	protected boolean shouldShowName(Corpse corpse) {
		return Minecraft.getInstance().crosshairPickEntity == corpse;
	}
}
