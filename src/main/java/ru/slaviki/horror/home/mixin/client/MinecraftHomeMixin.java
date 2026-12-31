package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.home.client.HomeClient;
import ru.slaviki.horror.home.client.WardrobeClient;

@Mixin(Minecraft.class)
public abstract class MinecraftHomeMixin {
	/** В сцене ничего не нажимается: ни ударить, ни открыть инвентарь. Esc и пробел живут отдельно. */
	@Inject(method = "handleKeybinds", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$frozen(CallbackInfo ci) {
		if (HomeClient.scene()) {
			ci.cancel();
		}
	}

	/** За створку берёмся вместо обычного действия правой кнопкой */
	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$door(CallbackInfo ci) {
		if (!HomeClient.scene() && WardrobeClient.press()) {
			ci.cancel();
		}
	}
}
