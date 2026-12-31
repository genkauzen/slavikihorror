package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.home.HomeNet;
import ru.slaviki.horror.home.client.HomeClient;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputHomeMixin extends Input {
	/** В укрытии и в сцене ноги не идут. Shift остаётся: по нему сервер выпускает. */
	@Inject(method = "tick", at = @At("TAIL"))
	private void slavikiHome$still(boolean slow, float factor, CallbackInfo ci) {
		if (HomeClient.scene() || HomeClient.kind() != HomeNet.NONE) {
			forwardImpulse = 0;
			leftImpulse = 0;
			up = down = left = right = jumping = false;
		}
	}
}
