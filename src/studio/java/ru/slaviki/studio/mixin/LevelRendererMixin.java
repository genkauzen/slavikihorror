package ru.slaviki.studio.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.studio.Studio;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	/** В тумане студии нет ни неба, ни облаков: только цвет тумана */
	@Inject(method = {"renderSky", "renderClouds"}, at = @At("HEAD"), cancellable = true)
	private void studio$noSky(CallbackInfo ci) {
		if (Studio.fog != null) {
			ci.cancel();
		}
	}

	/** Буфер обводки мобов размером с окно сбивает область рисования кадра */
	@Inject(method = "shouldShowEntityOutlines", at = @At("HEAD"), cancellable = true)
	private void studio$noOutlines(CallbackInfoReturnable<Boolean> cir) {
		if (Studio.capturing) {
			cir.setReturnValue(false);
		}
	}
}
