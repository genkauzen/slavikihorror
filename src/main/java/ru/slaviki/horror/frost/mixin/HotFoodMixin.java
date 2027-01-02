package ru.slaviki.horror.frost.mixin;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.frost.Frosts;
import ru.slaviki.horror.frost.ThermosItem;

@Mixin(LivingEntity.class)
abstract class HotFoodMixin {
	@Inject(method = "completeUsingItem", at = @At("HEAD"))
	private void frost$hotMeal(CallbackInfo ci) {
		if (!((Object) this instanceof ServerPlayer player)) return;
		ItemStack food = player.getUseItem();
		if (food.isEmpty() || !food.has(DataComponents.FOOD)) return;
		if (!ThermosItem.hotMeal(BuiltInRegistries.ITEM.getKey(food.getItem()).getPath())) return;
		Frosts.relieve(player, 1f / 3);
	}
}
