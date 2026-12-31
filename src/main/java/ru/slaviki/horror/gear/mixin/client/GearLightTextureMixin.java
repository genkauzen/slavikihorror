package ru.slaviki.horror.gear.mixin.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.gear.client.MonitorCapture;
import ru.slaviki.horror.gear.client.NightEye;

/** Ночной режим камеры. Приоритет выше, чем у темноты мода (client.LightTextureMixin): она уже затемнила таблицу, мы пишем свою поверх. */
@Mixin(value = LightTexture.class, priority = 1100)
public abstract class GearLightTextureMixin {
	@Shadow
	@Final
	private NativeImage lightPixels;

	@Inject(method = "updateLightTexture", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"))
	private void slaviki$night(float partialTick, CallbackInfo ci) {
		if (MonitorCapture.active()) {
			MonitorCapture.lightmap(lightPixels);
		} else {
			NightEye.lightmap(lightPixels);
		}
	}
}
