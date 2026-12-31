package ru.slaviki.horror.mixin.client;

import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Цвета декабря: вода свинцовая, рыжая осенняя листва побурела. Оттенок местности остаётся, хвоя не меняется. */
@Mixin(Biome.class)
public abstract class WinterColorMixin {
	@Inject(method = "getWaterColor", at = @At("RETURN"), cancellable = true)
	private void slaviki$lead(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(slaviki$mix(cir.getReturnValue(), 0x465860, .75f));
	}

	@Inject(method = "getFoliageColor", at = @At("RETURN"), cancellable = true)
	private void slaviki$withered(CallbackInfoReturnable<Integer> cir) {
		int c = cir.getReturnValue();
		// насколько листва рыжая: зелёной не касаемся
		float red = Math.clamp(((c >> 16 & 255) - (c >> 8 & 255)) / 60f, 0, 1);
		if (red > 0) {
			cir.setReturnValue(slaviki$mix(c, 0x5C5146, .82f * red));
		}
	}

	@Unique
	private static int slaviki$mix(int own, int to, float share) {
		int out = 0;
		for (int shift = 16; shift >= 0; shift -= 8) {
			int a = own >> shift & 255, b = to >> shift & 255;
			out |= Math.round(a + (b - a) * share) << shift;
		}
		return out;
	}
}
