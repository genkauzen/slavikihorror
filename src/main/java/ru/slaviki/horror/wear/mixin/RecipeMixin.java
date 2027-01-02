package ru.slaviki.horror.wear.mixin;

import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.wear.WarmRecipe;
import ru.slaviki.horror.wear.WearInit;

@Mixin(ShapedRecipe.class)
abstract class RecipeMixin {
	@Inject(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z", at = @At("RETURN"), cancellable = true)
	private void wear$gate(CraftingInput input, Level level, CallbackInfoReturnable<Boolean> ci) {
		if (ci.getReturnValueZ() && level.getServer() != null
				&& ((ShapedRecipe) (Object) this).getResultItem(level.registryAccess()).is(WearInit.WARM_SUIT)
				&& !WarmRecipe.open(level.getServer())) ci.setReturnValue(false);
	}
}
