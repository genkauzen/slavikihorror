package ru.slaviki.horror.voice.mixin.client;

import java.util.UUID;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import de.maxhenkel.voicechat.voice.client.TalkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.client.intruder.Masks;

/** Двойник говорит записью, а не через чат, поэтому значок над ним не загорался, и это выдавало его без всяких улик */
@Pseudo
@Mixin(value = TalkCache.class, remap = false)
abstract class TalkMixin {
	@ModifyReturnValue(method = "isTalking(Ljava/util/UUID;)Z", at = @At("RETURN"), require = 0)
	private boolean slaviki_radio$mask(boolean talks, @Local(argsOnly = true) UUID who) {
		return talks || Masks.speaks(who);
	}
}
