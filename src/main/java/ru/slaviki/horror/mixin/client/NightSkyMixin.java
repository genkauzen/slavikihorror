package ru.slaviki.horror.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.client.sky.NightSky;

@Mixin(LevelRenderer.class)
public abstract class NightSkyMixin {
	@Shadow private ClientLevel level;

	@ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getStarBrightness(F)F"))
	private float slaviki$hideVanillaStars(float brightness) {
		return NightSky.active(level) ? 0 : brightness;
	}

	/** Сразу после луны и до тёмного круга под горизонтом */
	@Inject(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getStarBrightness(F)F"))
	private void slaviki$drawNightSky(Matrix4f pose, Matrix4f projection, float partial, net.minecraft.client.Camera camera, boolean thickFog, Runnable fogCallback, CallbackInfo ci) {
		NightSky.draw(level, partial, pose, projection, camera.getPosition());
	}
}
