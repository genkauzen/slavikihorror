package ru.slaviki.horror.frost.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.frost.client.FrostClient;

/** Дрожь рук от первого лица при переохлаждении */
@Mixin(ItemInHandRenderer.class)
abstract class HandShiverMixin {
	@Inject(method = "renderHandsWithItems", at = @At("HEAD"))
	private void frost$handShiver(float partial, PoseStack pose, MultiBufferSource.BufferSource buffers, LocalPlayer player, int light, CallbackInfo ci) {
		float strength = FrostClient.shiver();
		if (strength <= 0) return;
		float t = player.tickCount + partial;
		float burst = (float) Math.pow(Math.cos(t * .13), 2);
		float amp = .008f * strength * (.35f + .65f * burst);
		pose.translate(amp * Math.sin(t * 2.9), amp * Math.cos(t * 3.7), 0);
	}
}
