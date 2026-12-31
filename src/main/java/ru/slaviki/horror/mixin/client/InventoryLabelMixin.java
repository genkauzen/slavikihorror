package ru.slaviki.horror.mixin.client;

import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(InventoryScreen.class)
public abstract class InventoryLabelMixin {
	@ModifyConstant(method = "renderLabels", constant = @Constant(intValue = 0x404040))
	private int slaviki$label(int color) {
		return 0xB8A587;
	}
}
