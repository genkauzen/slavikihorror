package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerHomeMixin {
	/** Вместо экрана смерти - возвращение. В хардкоре всё по-старому. */
	@Inject(method = "shouldShowDeathScreen", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$noDeathScreen(CallbackInfoReturnable<Boolean> cir) {
		if (!((LocalPlayer) (Object) this).level().getLevelData().isHardcore()) {
			cir.setReturnValue(false);
		}
	}
}
