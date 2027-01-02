package ru.slaviki.horror.wear;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

public final class Clothing extends Item {
	public final Wear slot;
	public final String name;

	Clothing(String name, Wear slot) {
		super(new Properties().stacksTo(1));
		this.name = name;
		this.slot = slot;
	}

	@Override
	public boolean canFitInsideContainerItems() {
		return this != WearInit.SACK;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		var result = Wear.equip(player, hand);
		if (this == WearInit.SACK && result.getResult().consumesAction() && player instanceof ServerPlayer server) open(server);
		return result;
	}

	public static void open(ServerPlayer owner) {
		ItemStack sack = Wear.BACK.get(owner);
		if (!sack.is(WearInit.SACK) || !owner.isAlive() || owner.isSpectator()) return;
		SimpleContainer contents = new SimpleContainer(9) {
			@Override
			public boolean stillValid(Player player) {
				return player == owner && Wear.BACK.get(owner) == sack && owner.isAlive();
			}
		};
		sack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(contents.getItems());
		contents.addListener(container -> {
			if (contents.stillValid(owner)) {
				sack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents.getItems()));
				Wear.BACK.set(owner, sack);
			}
		});
		owner.openMenu(new SimpleMenuProvider((id, inventory, player) -> {
			var menu = new DispenserMenu(id, inventory, contents);
			for (int i = 0; i < 9; i++) {
				Slot old = menu.getSlot(i);
				Slot cell = new Slot(contents, i, old.x, old.y) {
					@Override
					public boolean mayPlace(ItemStack stack) {
						return stack.getItem().canFitInsideContainerItems();
					}
				};
				cell.index = i;
				menu.slots.set(i, cell);
			}
			return menu;
		}, sack.getHoverName()));
	}
}
