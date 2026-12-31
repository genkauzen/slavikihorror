package ru.slaviki.horror.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.client.intruder.Masks;
import ru.slaviki.horror.client.intruder.VeilsClient;
import ru.slaviki.horror.gear.client.CameraView;
import ru.slaviki.horror.intruder.Veils;

/** В чужом облике он первые шаги машет не той рукой; у «не того» зомби руки висят вдоль тела, а голова тянется к камере */
@Mixin(HumanoidModel.class)
public abstract class WrongArmsMixin {
	@Shadow
	@Final
	public ModelPart head;
	@Shadow
	@Final
	public ModelPart rightArm;
	@Shadow
	@Final
	public ModelPart leftArm;
	@Unique
	private boolean slaviki$uncanny;

	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void slaviki$wrongArms(LivingEntity who, float swing, float amount, float age, float yaw, float pitch, CallbackInfo ci) {
		if (VeilsClient.has(who.getId(), Veils.Kind.UNCANNY)) {
			slaviki$uncanny = true;
			rightArm.xRot = .04f;
			leftArm.xRot = .04f;
			rightArm.yRot = 0f;
			leftArm.yRot = 0f;
			rightArm.zRot = .06f;
			leftArm.zRot = -.06f;
			if (CameraView.active()) {
				Vec3 lens = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
				Vec3 to = lens.subtract(who.getEyePosition());
				double flat = to.horizontalDistance();
				if (flat > .05) {
					float lookYaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
					head.yRot = Mth.clamp(Mth.wrapDegrees(lookYaw - Mth.wrapDegrees(who.yBodyRot)), -95f, 95f) * Mth.DEG_TO_RAD;
					head.xRot = Mth.clamp((float) -Math.toDegrees(Math.atan2(to.y, flat)), -55f, 55f) * Mth.DEG_TO_RAD;
				}
				head.zRot = .14f;
			}
			return;
		}
		slaviki$uncanny = false;
		float wrong = Masks.wrong(who);
		if (wrong > 0) {
			float back = Mth.cos(swing * .6662f) * amount * 2 * wrong;
			boolean right = who.getMainArm() == HumanoidArm.RIGHT;
			rightArm.xRot += back * held(who, right);
			leftArm.xRot -= back * held(who, !right);
		}
	}

	/** AbstractZombieModel.setupAnim вызывает AnimationUtils.animateZombieArms после super.setupAnim, поэтому сбрасываем руки перед отрисовкой */
	@Inject(method = "bodyParts()Ljava/lang/Iterable;", at = @At("HEAD"))
	private void slaviki$uncannyArms(CallbackInfoReturnable<Iterable<ModelPart>> cir) {
		if (slaviki$uncanny) {
			rightArm.xRot = .04f;
			leftArm.xRot = .04f;
			rightArm.yRot = 0f;
			leftArm.yRot = 0f;
			rightArm.zRot = .06f;
			leftArm.zRot = -.06f;
		}
	}

	/** С вещью в руке игра машет вполсилы */
	private static float held(LivingEntity who, boolean main) {
		return who.getItemInHand(main ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND).isEmpty() ? 1 : .5f;
	}
}
