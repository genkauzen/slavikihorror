package ru.slaviki.horror.gear;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Предмет на батарейке */
public class PoweredItem extends Item implements Battery.Device {
	private final int capacity;

	public PoweredItem(int capacity, Properties properties) {
		super(properties.stacksTo(1).component(Things.CHARGE, capacity));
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

	/** Заряд меняется в руке, рука при этом дёргаться не должна */
	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack, ItemStack newStack) {
		return false;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		Battery.tooltip(stack, lines);
	}
}
