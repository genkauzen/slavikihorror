package ru.slaviki.studio.mixin;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.studio.Studio;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Shadow
	private static float fogRed;
	@Shadow
	private static float fogGreen;
	@Shadow
	private static float fogBlue;

	@Inject(method = "setupColor", at = @At("TAIL"))
	private static void studio$color(CallbackInfo ci) {
		Studio.Fog fog = Studio.fog;
		if (fog != null) {
			fogRed = fog.r();
			fogGreen = fog.g();
			fogBlue = fog.b();
			RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0);
		}
	}

	@Inject(method = "setupFog", at = @At("TAIL"))
	private static void studio$distance(CallbackInfo ci) {
		Studio.Fog fog = Studio.fog;
		if (fog != null) {
			RenderSystem.setShaderFogStart(fog.start());
			RenderSystem.setShaderFogEnd(fog.end());
			RenderSystem.setShaderFogShape(FogShape.SPHERE);
		}
	}
}
