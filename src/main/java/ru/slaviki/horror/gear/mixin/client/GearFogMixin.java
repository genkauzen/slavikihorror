package ru.slaviki.horror.gear.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.gear.client.MonitorCapture;
import ru.slaviki.horror.gear.client.NightEye;

/** Дымка перед краем загруженных у камеры чанков */
@Mixin(FogRenderer.class)
public abstract class GearFogMixin {
	@Inject(method = "setupFog", at = @At("TAIL"))
	private static void slaviki$haze(Camera camera, FogRenderer.FogMode mode, float distance, boolean thick, float partialTick, CallbackInfo ci) {
		if (mode == FogRenderer.FogMode.FOG_TERRAIN) {
			if (MonitorCapture.active()) {
				MonitorCapture.fog();
			} else {
				NightEye.fog();
			}
		}
	}
}
