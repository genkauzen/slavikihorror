package ru.slaviki.horror.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** В мире музыки Minecraft нет: фон делают природа и Dread. Музыка главного меню остаётся. */
@Mixin(MusicManager.class)
public abstract class MusicManagerMixin {
	@Shadow
	@Final
	private Minecraft minecraft;
	@Shadow
	private SoundInstance currentMusic;

	@Shadow
	public abstract void stopPlaying();

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void slaviki$silence(CallbackInfo ci) {
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		ci.cancel();
		if (currentMusic != null) {
			stopPlaying();
		}
	}
}
