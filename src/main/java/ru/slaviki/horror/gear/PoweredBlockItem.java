package ru.slaviki.horror.gear;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

/** Блок на батарейке: в сумке заряд не тратит, поставленный уносит свой заряд с собой */
public class PoweredBlockItem extends BlockItem implements Battery.Device {
	private final int capacity;

	public PoweredBlockItem(Block block, int capacity, Properties properties) {
		super(block, properties.component(Things.CHARGE, capacity));
		this.capacity = capacity;
	}

	@Override
	public int capacity() {
		return capacity;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return Battery.barVisible(stack);
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Battery.barWidth(stack);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return Battery.barColor(stack);
	}

	@Override
	public boolean overrideStackedOnOther(ItemStack stack, Slot slot, ClickAction action, Player player) {
		return Battery.clickedOnBattery(stack, slot, player);
	}

	@Override
	public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
		return Battery.clickedWithBattery(stack, other, slot, player);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		super.appendHoverText(stack, context, lines, flag);
		Battery.tooltip(stack, lines);
		if (getBlock() instanceof TripodBlock) {
			lines.add(Component.translatable("item.slaviki_gear.camera.hint").withStyle(ChatFormatting.GRAY));
		}
	}
}
