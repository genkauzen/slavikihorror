package ru.slaviki.horror.wear;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.gear.Battery;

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
		return slot != Wear.BACK && slot != Wear.BELT;
	}

	@Override
	public boolean overrideOtherStackedOnMe(ItemStack belt, ItemStack cursor, Slot cell, ClickAction click, Player player, SlotAccess access) {
		if (slot != Wear.BELT || click != ClickAction.SECONDARY || !cell.allowModification(player)) return false;
		var next = belt.copy();
		if (cursor.isEmpty()) {
			var last = Belt.pop(next);
			if (last.isEmpty() || !access.set(last)) return false;
		} else {
			if (!Belt.put(next, cursor.copy()) || !cell.mayPlace(next)) return true;
			cursor.shrink(1);
		}
		cell.set(next);
		cell.setChanged();
		return true;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		if (slot != Wear.BELT) return;
		for (var item : stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems()) {
			lines.add(item.getHoverName());
			if (item.getItem() instanceof Battery.Device) Battery.tooltip(item, lines);
		}
		lines.add(Component.translatable("tooltip.slaviki_wear.pockets"));
		lines.add(Component.translatable("tooltip.slaviki_wear.change"));
	}

	private static final int DAY = 24000, STEP = 100;

	static void age(ServerPlayer player) {
		if (player.tickCount % STEP != 0 || !player.isAlive() || player.isSpectator() || player.hasInfiniteMaterials()) return;
		var current = Wear.items(player);
		ArrayList<ItemStack> next = null;
		boolean broke = false;
		for (int i = 0; i < current.size(); i++) {
			var item = current.get(i);
			if (!item.is(WearInit.OLD_JACKET) && !item.is(WearInit.OLD_HAT) && !item.is(WearInit.OLD_BOOTS)) continue;
			int age = item.getOrDefault(WearInit.WORN, 0) + STEP;
			if (next == null) next = new ArrayList<>(current);
			if (age >= DAY * 2) {
				next.set(i, ItemStack.EMPTY);
				broke = true;
			} else {
				var copy = item.copy();
				copy.set(WearInit.WORN, age);
				next.set(i, copy);
			}
		}
		if (next != null) {
			Wear.replace(player, next);
			if (broke) player.level().playSound(null, player, SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, .4f, .9f);
		}
	}

	public static boolean patched(ItemStack item) {
		return item.getOrDefault(WearInit.WORN, 0) >= DAY;
	}

	@Override
	public boolean isBarVisible(ItemStack item) {
		return item.has(WearInit.WORN);
	}

	@Override
	public int getBarWidth(ItemStack item) {
		return Math.max(1, Math.round(13f * (1 - item.getOrDefault(WearInit.WORN, 0) / (2f * DAY))));
	}

	@Override
	public int getBarColor(ItemStack item) {
		return patched(item) ? 0xc68847 : 0x8da455;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (slot == Wear.BACK && Wear.BACK.get(player).is(this) && player instanceof ServerPlayer server) {
			open(server);
			return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
		}
		var result = Wear.equip(player, hand);
		if (slot == Wear.BACK && result.getResult().consumesAction() && player instanceof ServerPlayer server) open(server);
		return result;
	}

	public static void open(ServerPlayer owner) {
		ItemStack sack = Wear.BACK.get(owner);
		int size = sack.is(WearInit.SACK) ? 9 : sack.is(WearInit.RUCKSACK) ? 27 : sack.is(WearInit.BACKPACK) ? 18 : 0;
		if (size == 0 || !owner.isAlive() || owner.isSpectator()) return;
		SimpleContainer contents = new SimpleContainer(size) {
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
			var menu = size == 9 ? new DispenserMenu(id, inventory, contents) : new ChestMenu(size == 27
					? net.minecraft.world.inventory.MenuType.GENERIC_9x3 : net.minecraft.world.inventory.MenuType.GENERIC_9x2, id, inventory, contents, size / 9);
			for (int i = 0; i < size; i++) {
				Slot old = menu.getSlot(i);
				Slot cell = new Slot(contents, i, old.x, old.y) {
					@Override
					public boolean mayPlace(ItemStack stack) {
						return stack.is(WearInit.BELT_RIG) ? Belt.empty(stack) : stack.getItem().canFitInsideContainerItems();
					}
				};
				cell.index = i;
				menu.slots.set(i, cell);
			}
			return menu;
		}, sack.getHoverName()));
	}
}
