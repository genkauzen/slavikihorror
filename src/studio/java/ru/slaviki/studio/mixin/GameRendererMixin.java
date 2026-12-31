package ru.slaviki.studio.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.studio.Studio;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Shadow
	@Final
	Minecraft minecraft;

	@Inject(method = "getFov", at = @At("HEAD"), cancellable = true)
	private void studio$fov(Camera camera, float partialTick, boolean useSetting, CallbackInfoReturnable<Double> cir) {
		Studio.Cam cam = Studio.current(partialTick);
		if (cam != null) {
			cir.setReturnValue((double) cam.fov());
		}
	}

	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void studio$capture(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
		if (renderLevel && Studio.beforeRender(minecraft, delta)) {
			ci.cancel();
		}
	}
}
