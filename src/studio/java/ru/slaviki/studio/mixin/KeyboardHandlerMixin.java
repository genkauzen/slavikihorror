package ru.slaviki.studio.mixin;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.studio.Scenes;

/** И клавиатура тоже */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
	@Inject(method = {"keyPress", "charTyped"}, at = @At("HEAD"), cancellable = true)
	private void studio$deaf(CallbackInfo ci) {
		if (Scenes.running()) {
			ci.cancel();
		}
	}
}
