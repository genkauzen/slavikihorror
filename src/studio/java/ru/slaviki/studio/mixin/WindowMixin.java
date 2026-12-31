package ru.slaviki.studio.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Интерфейс всегда 480x270 точек, как в ролике: на границе записи планшет не прыгает */
@Mixin(Window.class)
public abstract class WindowMixin {
	@Shadow
	public abstract int getWidth();

	@Shadow
	public abstract int getHeight();

	@ModifyVariable(method = "setGuiScale", at = @At("HEAD"), argsOnly = true)
	private double studio$scale(double wanted) {
		return Math.max(1, Math.min(getWidth() / 480., getHeight() / 270.));
	}
}
