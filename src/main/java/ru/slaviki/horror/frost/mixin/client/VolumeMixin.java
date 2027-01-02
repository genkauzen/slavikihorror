package ru.slaviki.horror.frost.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.frost.FrostInit;
import ru.slaviki.horror.frost.client.FrostClient;

@Mixin(SoundEngine.class)
abstract class VolumeMixin {
	@ModifyReturnValue(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"))
	private float frost$hush(float volume, @Local(argsOnly = true) SoundInstance sound) {
		var id = sound.getLocation();
		if (id.equals(FrostInit.HEARTBEAT.getLocation()) || id.equals(FrostInit.SIREN.getLocation())) return volume;
		if (FrostClient.still()) {
			if (id.equals(SoundEvents.SNOW_STEP.getLocation()) || id.equals(SoundEvents.POWDER_SNOW_STEP.getLocation())) volume *= 1.8f;
			if (sound.getSource() == SoundSource.WEATHER || id.getPath().contains("wind")) volume *= .12f;
		}
		return volume * (1 - .8f * FrostClient.numb());
	}
}
