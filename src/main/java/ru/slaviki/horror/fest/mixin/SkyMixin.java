package ru.slaviki.horror.fest.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.fest.client.SkyPainter;

@Mixin(LevelRenderer.class)
public abstract class SkyMixin {
	@Shadow private ClientLevel level;
	/** Кадр дошёл до обычного неба: в лаве и густом тумане ничего не дорисовываем */
	@Unique private boolean slaviki_fest$painting;

	@Inject(method = "renderSky", at = @At("HEAD"))
	private void slaviki_fest$reset(Matrix4f pose, Matrix4f projection, float partial, Camera camera, boolean thickFog, Runnable fog, CallbackInfo ci) {
		slaviki_fest$painting = false;
	}

	@Inject(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;getSunriseColor(FF)[F"))
	private void slaviki_fest$backdrop(Matrix4f pose, Matrix4f projection, float partial, Camera camera, boolean thickFog, Runnable fog, CallbackInfo ci) {
		slaviki_fest$painting = SkyPainter.active(level);
		if (slaviki_fest$painting) {
			float[] tint = RenderSystem.getShaderColor().clone();
			SkyPainter.backdrop(level, partial, pose);
			RenderSystem.setShaderColor(tint[0], tint[1], tint[2], tint[3]);
		}
	}

	@Inject(method = "renderSky", at = @At("TAIL"))
	private void slaviki_fest$scenery(Matrix4f pose, Matrix4f projection, float partial, Camera camera, boolean thickFog, Runnable fog, CallbackInfo ci) {
		if (slaviki_fest$painting) {
			SkyPainter.scenery(level, partial, pose, camera.getPosition());
			RenderSystem.depthMask(true);
		}
	}

	/** Большая луна, как на открытке */
	@ModifyConstant(method = "renderSky", constant = @Constant(floatValue = 20))
	private float slaviki_fest$bigMoon(float size) {
		return SkyPainter.active(level) ? 32 : size;
	}

	/** Вместо ванильных плоских облаков свои два слоя */
	@Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
	private void slaviki_fest$ownClouds(PoseStack pose, Matrix4f frustum, Matrix4f projection, float partial, double x, double y, double z, CallbackInfo ci) {
		if (SkyPainter.active(level)) {
			ci.cancel();
		}
	}
}
