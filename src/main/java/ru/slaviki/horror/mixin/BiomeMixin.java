package ru.slaviki.horror.mixin;

import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.night.Winter;

/** Зимой дождя нет нигде: вместо ливня густой снег, даже в тёплом краю. Кроме оттепели */
@Mixin(Biome.class)
public abstract class BiomeMixin {
	@Inject(method = "getPrecipitationAt", at = @At("RETURN"), cancellable = true)
	private void slaviki$snowOnly(CallbackInfoReturnable<Biome.Precipitation> cir) {
		if (Winter.now() < .5f) {
			return;
		}
		// в оттепель наоборот: мелкий дождь и там, где всегда снег
		boolean thaw = ru.slaviki.horror.night.Weather.now() == ru.slaviki.horror.night.Weather.Kind.THAW;
		if (cir.getReturnValue() == (thaw ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN)) {
			cir.setReturnValue(thaw ? Biome.Precipitation.RAIN : Biome.Precipitation.SNOW);
		}
	}
}
