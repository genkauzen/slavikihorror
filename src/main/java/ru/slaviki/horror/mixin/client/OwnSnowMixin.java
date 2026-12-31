package ru.slaviki.horror.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.client.atmos.Atmosphere;

/** Зимой снег рисуем сами: ванильные полосы дождя и снега, брызги и шум ливня выключены */
@Mixin(LevelRenderer.class)
public abstract class OwnSnowMixin {
	@Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
	private void slaviki$ownSnow(LightTexture light, float partial, double x, double y, double z, CallbackInfo ci) {
		if (Atmosphere.ownSnow()) {
			ci.cancel();
		}
	}

	@Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
	private void slaviki$noSplash(Camera camera, CallbackInfo ci) {
		if (Atmosphere.ownSnow()) {
			ci.cancel();
		}
	}
}
