package ru.slaviki.horror.mixin.client;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(Gui.class)
public abstract class GuiMixin {
	/** Уровень опыта костяной, как полоса под ним */
	@ModifyConstant(method = "renderExperienceLevel", constant = @Constant(intValue = 8453920))
	private int slaviki$level(int color) {
		return 0xCCB896;
	}
}
