package ru.slaviki.horror.wear.mixin.client;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import ru.slaviki.horror.client.atmos.Beam;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.wear.Belt;

@Mixin(Beam.class)
abstract class BeltBeamMixin {
	@Redirect(method = "frame", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack wear$beam(LivingEntity entity) {
		ItemStack off = entity.getOffhandItem();
		if (!Flashlight.on(off) && entity instanceof Player player) {
			ItemStack belt = Belt.lamp(player);
			if (Flashlight.on(belt)) return belt;
		}
		return off;
	}
}
