package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.home.client.HomeClient;
import ru.slaviki.horror.home.client.Overlays;

@Mixin(Gui.class)
public abstract class GuiHomeMixin {
	/** В сцене интерфейса нет вовсе */
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$scene(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
		if (HomeClient.scene()) {
			Overlays.scene(graphics, delta.getGameTimeDeltaPartialTick(true));
			ci.cancel();
		}
	}

	/** Шкала шума и подсказка у тела поверх мира */
	@Inject(method = "renderCameraOverlays", at = @At("TAIL"))
	private void slavikiHome$meter(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
		Overlays.meter(graphics);
		Overlays.corpseHint(graphics);
	}
}
