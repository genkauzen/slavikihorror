package ru.slaviki.horror.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractFurnaceScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Подписи на наших тёмных окнах светлые. Чужие и не перерисованные окна остаются как были. */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerLabelMixin {
	@ModifyConstant(method = "renderLabels", constant = @Constant(intValue = 0x404040))
	private int slaviki$label(int color) {
		Object self = this;
		return self instanceof ContainerScreen || self instanceof CraftingScreen || self instanceof AbstractFurnaceScreen ? 0xB8A587 : color;
	}
}
