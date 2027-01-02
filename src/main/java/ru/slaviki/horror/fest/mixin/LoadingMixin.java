package ru.slaviki.horror.fest.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.fest.client.Tips;

@Mixin({LevelLoadingScreen.class, ReceivingLevelScreen.class})
public abstract class LoadingMixin {
	@Inject(method = "render", at = @At("TAIL"))
	private void slaviki_fest$tip(GuiGraphics graphics, int mouseX, int mouseY, float partial, CallbackInfo ci) {
		Tips.render(graphics);
	}
}
