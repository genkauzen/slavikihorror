package ru.slaviki.studio.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.studio.Scenes;

/** Пока идёт сцена, живая мышь в кадр не лезет */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Inject(method = {"onMove", "onPress", "onScroll", "grabMouse"}, at = @At("HEAD"), cancellable = true)
	private void studio$deaf(CallbackInfo ci) {
		if (Scenes.running()) {
			ci.cancel();
		}
	}
}
