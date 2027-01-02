package ru.slaviki.horror.wear.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.intruder.Senses;
import ru.slaviki.horror.wear.Belt;
import ru.slaviki.horror.wear.Wear;
import ru.slaviki.horror.wear.WearInit;

@Mixin(Senses.class)
abstract class StepsMixin {
	@ModifyVariable(method = "hear", at = @At("HEAD"), argsOnly = true, remap = false)
	private double wear$steps(double radius, Player player, double original, Noise.Kind kind) {
		return kind == Noise.Kind.STEP && player.isSprinting() && Wear.BACK.get(player).is(WearInit.RUCKSACK)
				? radius * 1.2 : radius;
	}

	@Redirect(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack wear$tickGlow(ServerPlayer player) {
		return wear$lamp(player);
	}

	@Redirect(method = "concealed", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack wear$concealedGlow(Player player) {
		return wear$lamp(player);
	}

	@Redirect(method = "range", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack wear$rangeGlow(Player player) {
		return wear$lamp(player);
	}

	@Unique
	private static ItemStack wear$lamp(Player player) {
		ItemStack off = player.getOffhandItem();
		if (!Senses.glows(off)) {
			ItemStack belt = Belt.lamp(player);
			if (Flashlight.on(belt)) return belt;
		}
		return off;
	}
}
