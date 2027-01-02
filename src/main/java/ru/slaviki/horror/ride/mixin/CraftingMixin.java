package ru.slaviki.horror.ride.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import ru.slaviki.horror.ride.Unlocks;

@Mixin(CraftingMenu.class)
abstract class CraftingMixin {
	@Redirect(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/inventory/ResultContainer;setRecipeUsed(Lnet/minecraft/world/level/Level;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/crafting/RecipeHolder;)Z"))
	private static boolean ride$check(ResultContainer result, Level level, ServerPlayer player, RecipeHolder<?> recipe) {
		if (!Unlocks.locked(player.server, recipe)) return result.setRecipeUsed(level, player, recipe);
		player.displayClientMessage(Component.translatable("ride.locked"), true);
		return false;
	}
}
