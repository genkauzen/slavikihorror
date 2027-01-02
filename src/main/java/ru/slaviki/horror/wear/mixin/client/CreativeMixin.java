package ru.slaviki.horror.wear.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.wear.Wear;

@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeMixin {
	@ModifyExpressionValue(method = "selectTab", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;size()I"))
	private int wear$vanillaSlots(int count) {
		return Math.min(count, Wear.FIRST);
	}
}
