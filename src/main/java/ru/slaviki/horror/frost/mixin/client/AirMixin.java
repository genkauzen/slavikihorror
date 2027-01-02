package ru.slaviki.horror.frost.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.frost.client.FrostClient;
import ru.slaviki.horror.night.Haze;

@Mixin(value = Haze.class, remap = false)
abstract class AirMixin {
	@ModifyReturnValue(method = "now", at = @At("RETURN"))
	private static Haze.Air frost$calm(Haze.Air air) {
		return FrostClient.still() ? new Haze.Air(.65f, .07f, 1, .02f) : air;
	}
}
