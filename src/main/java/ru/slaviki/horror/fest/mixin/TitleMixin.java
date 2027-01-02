package ru.slaviki.horror.fest.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.fest.client.MenuScene;

/** Вместо крутящейся панорамы своя сцена. Кнопки (и их FancyMenu) остаются как были. */
@Mixin(TitleScreen.class)
public abstract class TitleMixin {
	@Inject(method = "renderPanorama", at = @At("HEAD"), cancellable = true)
	private void slaviki_fest$village(GuiGraphics graphics, float partial, CallbackInfo ci) {
		MenuScene.render(graphics);
		ci.cancel();
	}
}
