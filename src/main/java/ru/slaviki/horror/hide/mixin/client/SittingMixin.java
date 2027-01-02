package ru.slaviki.horror.hide.mixin.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.hide.HideInit;

@Mixin(PlayerModel.class)
abstract class SittingMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void hide$sit(LivingEntity entity, float a, float b, float age, float head, float pitch, CallbackInfo ci) {
		if (!(entity instanceof Player p) || HideInit.pose(p) != HideInit.TABLE) return;
		PlayerModel<?> model = (PlayerModel<?>) (Object) this;
		model.leftLeg.setRotation(-1.24f, -.18f, 0);
		model.rightLeg.setRotation(-1.24f, .18f, 0);
		model.leftPants.copyFrom(model.leftLeg);
		model.rightPants.copyFrom(model.rightLeg);
	}
}
