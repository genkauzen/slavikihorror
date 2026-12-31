package ru.slaviki.horror.voice.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.maxhenkel.voicechat.voice.client.MicrophoneActivationType;
import de.maxhenkel.voicechat.voice.client.MicrophoneProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.voice.client.RadioKey;

/** Кнопка рации открывает микрофон и в режиме «нажми и говори», и при активации голосом. Без чата этот миксин не применяется. */
@Pseudo
@Mixin(value = MicrophoneProcessor.class, remap = false)
abstract class MicrophoneMixin {
	@Shadow
	public abstract boolean isMuted();

	@Shadow
	public abstract MicrophoneActivationType getActivationType();

	@ModifyExpressionValue(method = "process", at = @At(value = "INVOKE", target = "Lde/maxhenkel/voicechat/voice/client/MicrophoneProcessor;processInternal([SZ)Z"),
			require = 0)
	private boolean slaviki_radio$open(boolean speaking) {
		// выключенный микрофон рация не включает
		boolean button = getActivationType() == MicrophoneActivationType.PTT;
		// станция в эфире пять минут: у кого микрофон сам ловит голос, тому помогать не надо, иначе в эфир уйдёт и тишина
		return speaking || RadioKey.held() && (button || !isMuted()) || RadioKey.onAir() && button;
	}
}
