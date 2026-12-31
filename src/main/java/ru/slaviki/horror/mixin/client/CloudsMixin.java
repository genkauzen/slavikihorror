package ru.slaviki.horror.mixin.client;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.client.sky.SleighView;

/** Упряжка летит по чистой луне. Без высоты облака не рисует ни игра, ни Sodium. */
@Mixin(DimensionSpecialEffects.class)
public class CloudsMixin {
	@Inject(method = "getCloudHeight", at = @At("RETURN"), cancellable = true)
	private void slaviki$open(CallbackInfoReturnable<Float> info) {
		if (SleighView.flying()) {
			info.setReturnValue(Float.NaN);
		}
	}
}
