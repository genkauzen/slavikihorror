package ru.slaviki.horror.two.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.two.client.Mist;

/** Мгла и порывы снега второй главы только сокращают даль, чужой туман не разгоняют */
@Mixin(FogRenderer.class)
public abstract class FogMixin {
	@Inject(method = "setupFog", at = @At("TAIL"))
	private static void two$mist(Camera camera, FogRenderer.FogMode mode, float far, boolean thick, float partial, CallbackInfo ci) {
		float mist = Mist.far(partial);
		if (mist < RenderSystem.getShaderFogEnd()) {
			RenderSystem.setShaderFogStart(Math.min(RenderSystem.getShaderFogStart(), mode == FogRenderer.FogMode.FOG_SKY ? 0 : mist * .12f));
			RenderSystem.setShaderFogEnd(mist);
		}
	}
}
