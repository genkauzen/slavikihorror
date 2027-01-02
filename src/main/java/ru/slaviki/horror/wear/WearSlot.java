package ru.slaviki.horror.wear;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class WearSlot extends Slot {
	public final Wear place;
	private final Player owner;
	public boolean visible;

	public WearSlot(Player owner, Wear place) {
		super(new SimpleContainer(1), 0, 180, 24 + 18 * place.ordinal());
		this.owner = owner;
		this.place = place;
	}

	@Override
	public boolean isActive() {
		return !owner.level().isClientSide || visible;
	}

	@Override
	public ItemStack getItem() {
		return place.get(owner);
	}

	@Override
	public void set(ItemStack stack) {
		place.set(owner, stack);
	}

	@Override
	public ItemStack remove(int count) {
		ItemStack taken = getItem().split(count);
		setChanged();
		return taken;
	}

	@Override
	public void setChanged() {
		place.set(owner, getItem());
	}

	@Override
	public boolean mayPlace(ItemStack stack) {
		return Wear.slot(stack) == place;
	}

	@Override
	public boolean mayPickup(Player player) {
		return owner == player && place.removable(player);
	}

	@Override
	public int getMaxStackSize() {
		return 1;
	}
}
