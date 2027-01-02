package ru.slaviki.horror.ride.mixin.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.ride.Vehicle;

@Mixin(PlayerModel.class)
abstract class HandsMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void ride$grip(LivingEntity rider, float a, float b, float age, float head, float pitch, CallbackInfo ci) {
		if (!(rider.getVehicle() instanceof Vehicle v) || v.getControllingPassenger() != rider) return;
		PlayerModel<?> model = (PlayerModel<?>)(Object)this;
		float reach = v.kind.cab() ? -1.18f : -1.34f;
		model.leftArm.setRotation(reach + v.steer * .19f, .11f, 0);
		model.rightArm.setRotation(reach - v.steer * .19f, -.11f, 0);
		model.leftSleeve.copyFrom(model.leftArm);
		model.rightSleeve.copyFrom(model.rightArm);
	}
}
