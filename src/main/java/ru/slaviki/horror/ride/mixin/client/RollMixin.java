package ru.slaviki.horror.ride.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.ride.RideInit;

@Mixin(PlayerRenderer.class)
abstract class RollMixin {
	@Inject(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V", at = @At("TAIL"))
	private void ride$roll(AbstractClientPlayer player, PoseStack pose, float age, float yaw, float partial, float scale, CallbackInfo ci) {
		float left = player.getAttachedOrElse(RideInit.ROLL, 0L) - player.level().getGameTime() - partial;
		if (left <= 0 || left > 12) return;
		pose.translate(0, .9, 0);
		pose.mulPose(Axis.XP.rotationDegrees(left * 30));
		pose.translate(0, -.9, 0);
	}
}
