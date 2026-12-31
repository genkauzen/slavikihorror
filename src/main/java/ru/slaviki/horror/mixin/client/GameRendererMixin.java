package ru.slaviki.horror.mixin.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.client.atmos.Atmosphere;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	/** Мир и рука уже нарисованы, интерфейс ещё нет */
	@Inject(method = "renderLevel", at = @At("TAIL"))
	private void slaviki$grade(DeltaTracker delta, CallbackInfo ci) {
		Atmosphere.grade();
	}
}
