package ru.slaviki.horror.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.client.atmos.Shelter;

/** Дома погода и лес звучат глухо, рядом с Intruder лес молчит */
@Mixin(SoundEngine.class)
public abstract class ShelterVolumeMixin {
	@ModifyReturnValue(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"))
	private float slaviki$shelter(float volume, @Local(argsOnly = true) SoundInstance sound) {
		return sound.getSource() == SoundSource.WEATHER ? volume * Shelter.weather()
				: sound.getLocation().getNamespace().equals("ambientsounds") ? volume * Shelter.nature(sound.getLocation().getPath()) : volume;
	}
}
