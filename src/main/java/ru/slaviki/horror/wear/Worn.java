package ru.slaviki.horror.wear;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.gear.HeadCamItem;

public final class Worn {
	private Worn() {}

	public static ItemStack device(Player player) {
		ItemStack device = Wear.DEVICE.get(player);
		if (!device.isEmpty()) return device;
		ItemStack old = player.getItemBySlot(EquipmentSlot.HEAD);
		return old.getItem() instanceof HeadCamItem ? old : ItemStack.EMPTY;
	}

	public static int insulation(Player player) {
		return Wear.insulation(player);
	}
}
