package ru.slaviki.horror.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.client.fall.DownView;

/** Лежащий не держит вещь перед глазами: руки уходят вниз и возвращаются, когда он встаёт */
@Mixin(value = ItemInHandRenderer.class, priority = 500)
public abstract class DownHandsMixin {
	@Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
	private void slaviki$down(float partial, PoseStack pose, MultiBufferSource.BufferSource buffers, LocalPlayer player, int light, CallbackInfo ci) {
		float low = DownView.view(partial).low();
		if (low > .6f) {
			ci.cancel();
		} else if (low > 0) {
			pose.translate(0, -low * 1.3f, 0);
		}
	}
}
