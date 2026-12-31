package ru.slaviki.horror.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.client.DarkNight;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Shadow
	private static float fogRed;
	@Shadow
	private static float fogGreen;
	@Shadow
	private static float fogBlue;

	@Inject(method = "setupColor", at = @At("TAIL"))
	private static void slaviki$night(Camera camera, float partialTick, ClientLevel level, int distance, float darken, CallbackInfo ci) {
		float by = DarkNight.sky(level);
		if (by < 1) {
			fogRed *= by;
			fogGreen *= by;
			fogBlue *= by;
			if (level != null && camera.getPosition().y < level.getSeaLevel() - 4) {
				fogRed = Math.max(fogRed, 0.012f);
				fogGreen = Math.max(fogGreen, 0.014f);
				fogBlue = Math.max(fogBlue, 0.018f);
			}
			RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0);
		}
	}
}
