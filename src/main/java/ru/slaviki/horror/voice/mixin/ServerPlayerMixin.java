package ru.slaviki.horror.voice.mixin;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.gear.Watch;
import ru.slaviki.horror.intruder.IntruderSounds;
import ru.slaviki.horror.voice.Voice;

/** Крик Intruder игра отдаёт прямо в уши жертве, мимо мира. Включённая рация и камера рядом его всё равно ловят. */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
	@Inject(method = "playNotifySound", at = @At("HEAD"))
	private void slaviki_radio$scream(SoundEvent sound, SoundSource kind, float volume, float pitch, CallbackInfo info) {
		ServerPlayer me = (ServerPlayer) (Object) this;
		Voice voice = Voice.current();
		// кто смотрит в камеру, тому кричит планшет, а звук планшета дальше не идёт
		if (voice != null && (sound == IntruderSounds.SCREAMER || sound == IntruderSounds.LUNGE) && Watch.camera(me) == null) {
			voice.sound(me.serverLevel(), me, me.getX(), me.getEyeY(), me.getZ(), BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), kind, volume, pitch, me.getRandom().nextLong(), 0);
		}
		if (kind != SoundSource.MUSIC && Watch.camera(me) == null) {
			var key = BuiltInRegistries.SOUND_EVENT.getKey(sound);
			if (key != null) {
				ru.slaviki.horror.gear.TapeMic.soundDirect(me, key.toString(), kind, volume, pitch);
			}
		}
	}
}
