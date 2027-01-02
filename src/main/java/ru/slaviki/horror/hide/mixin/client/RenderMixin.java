package ru.slaviki.horror.hide.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.hide.HideInit;

@Mixin(PlayerRenderer.class)
abstract class RenderMixin {
	@Inject(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("HEAD"), cancellable = true)
	private void hide$render(AbstractClientPlayer p, float yaw, float delta, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
		switch (HideInit.pose(p)) {
			case HideInit.LOCKER, HideInit.CRATE, HideInit.BAG, HideInit.SNOW -> ci.cancel();
			case HideInit.TABLE -> {
				pose.translate(0, -.31, 0);
				pose.scale(.78f, .7f, .78f);
			}
			case HideInit.CAB -> pose.translate(0, -.33, 0);
		}
	}
}
