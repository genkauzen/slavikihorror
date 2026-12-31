package ru.slaviki.horror.mixin.client;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.client.HeldLight;
import ru.slaviki.horror.gear.client.NightEye;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
	@Inject(method = "getPackedLightCoords", at = @At("RETURN"), cancellable = true)
	private void slaviki$held(Entity entity, float partialTick, CallbackInfoReturnable<Integer> cir) {
		if (NightEye.warm(entity)) {
			cir.setReturnValue(LightTexture.FULL_BRIGHT);
			return;
		}
		var pos = entity.getLightProbePosition(partialTick);
		cir.setReturnValue(HeldLight.brighten(cir.getReturnValue(), pos.x, pos.y, pos.z));
	}
}
