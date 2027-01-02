package ru.slaviki.horror.home;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;

/** Меню тела (54 слота как в сундуке + 36 игрока), но с кнопкой «Забрать всё» и умным Shift-кликом для брони и левой руки. */
public final class CorpseMenu extends ChestMenu {
	private final Corpse corpse;

	public CorpseMenu(int id, Inventory playerInv, Corpse corpse) {
		super(HomeInit.CORPSE_MENU, id, playerInv, corpse.items, Corpse.SLOTS / 9);
		this.corpse = corpse;
	}

	private CorpseMenu(int id, Inventory playerInv, Container clientDummy) {
		super(HomeInit.CORPSE_MENU, id, playerInv, clientDummy, Corpse.SLOTS / 9);
		this.corpse = null;
	}

	public static CorpseMenu client(int id, Inventory playerInv) {
		return new CorpseMenu(id, playerInv, new SimpleContainer(Corpse.SLOTS));
	}

	public Corpse corpse() {
		return corpse;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		if (index >= 36 && index <= 40 && index < slots.size()) {
			Slot slot = slots.get(index);
			if (slot.hasItem()) {
				ItemStack stack = slot.getItem();
				Inventory inv = player.getInventory();
				if (index == 40 && inv.getItem(40).isEmpty()) {
					inv.setItem(40, stack.copy());
					slot.set(ItemStack.EMPTY);
					slot.setChanged();
					return ItemStack.EMPTY;
				}
				if (index >= 36 && index < 40) {
					EquipmentSlot equip = equipSlot(player, stack);
					if (equip != null && equip.isArmor()) {
						int armorIdx = equip.getIndex(36);
						if (inv.getItem(armorIdx).isEmpty()) {
							inv.setItem(armorIdx, stack.copy());
							slot.set(ItemStack.EMPTY);
							slot.setChanged();
							return ItemStack.EMPTY;
						}
					}
				}
			}
		}
		return super.quickMoveStack(player, index);
	}

	static EquipmentSlot equipSlot(Player player, ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		if (stack.getItem() instanceof Equipable eq) {
			return eq.getEquipmentSlot();
		}
		EquipmentSlot slot = player.getEquipmentSlotForItem(stack);
		return slot.isArmor() ? slot : null;
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		if (!player.level().isClientSide && corpse != null && corpse.isAlive() && corpse.items.isEmpty() && corpse.experience() == 0) {
			DeathTrack.corpseLooted(corpse);
			corpse.discard();
		}
	}
}
