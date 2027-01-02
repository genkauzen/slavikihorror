package ru.slaviki.horror.ride.mixin;

import java.util.Collection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerRecipeBook;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import ru.slaviki.horror.ride.Unlocks;

@Mixin(ServerRecipeBook.class)
abstract class BlueprintMixin {
	// Gear при входе выдаёт все рецепты мода.
	@ModifyVariable(method = "addRecipes", at = @At("HEAD"), argsOnly = true)
	private Collection<RecipeHolder<?>> ride$filter(Collection<RecipeHolder<?>> recipes, Collection<RecipeHolder<?>> original, ServerPlayer player) {
		return recipes.stream().filter(r -> !Unlocks.locked(player.server, r)).toList();
	}
}
