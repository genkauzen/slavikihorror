package ru.slaviki.horror.wear.mixin.client;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import ru.slaviki.horror.client.HeldLight;
import ru.slaviki.horror.client.atmos.Atmosphere;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.wear.Belt;

@Mixin(HeldLight.class)
abstract class BeltLightMixin {
	@Redirect(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack wear$light(LivingEntity entity) {
		ItemStack off = entity.getOffhandItem();
		if (!Atmosphere.customSky() && entity instanceof Player player) {
			ItemStack belt = Belt.lamp(player);
			if (Flashlight.on(belt) && !off.is(Items.LAVA_BUCKET)
					&& !(off.getItem() instanceof BlockItem block && block.getBlock().defaultBlockState().getLightEmission() > 12)) {
				return belt;
			}
		}
		return off;
	}
}
