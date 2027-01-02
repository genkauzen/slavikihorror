package ru.slaviki.horror.wear.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.wear.*;

@Mixin(InventoryMenu.class)
abstract class MenuMixin extends AbstractContainerMenu {
	protected MenuMixin() {
		super(null, 0);
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void wear$add(Inventory inventory, boolean active, Player player, CallbackInfo ci) {
		for (Wear place : Wear.values()) addSlot(new WearSlot(player, place));
	}

	@Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
	private void wear$move(Player player, int index, CallbackInfoReturnable<ItemStack> ci) {
		if (index < 9 || index >= slots.size()) return;
		Slot from = getSlot(index);
		if (!from.hasItem() || !from.mayPickup(player)) return;
		ItemStack stack = from.getItem();
		Wear place = Wear.slot(stack);
		int start = Wear.FIRST + (place == null ? 0 : place.ordinal());
		if (!(from instanceof WearSlot) && (place == null || getSlot(start).hasItem())) return;
		ItemStack copy = stack.copy();
		boolean moved = from instanceof WearSlot ? moveItemStackTo(stack, 9, 45, false)
				: moveItemStackTo(stack, start, start + 1, false);
		if (moved) {
			if (stack.isEmpty()) from.setByPlayer(ItemStack.EMPTY);
			else from.setChanged();
			from.onTake(player, stack);
		}
		ci.setReturnValue(moved ? copy : ItemStack.EMPTY);
	}

	@Override
	public boolean clickMenuButton(Player player, int button) {
		if (!(player instanceof ServerPlayer server) || player.isSpectator() || !player.isAlive()) return false;
		if (button == 0) WearInit.toggle(server);
		else if (button == 1) Clothing.open(server);
		else if (button == 2) Belt.toggle(server);
		else return false;
		return true;
	}
}
