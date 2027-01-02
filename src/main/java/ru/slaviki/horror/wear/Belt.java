package ru.slaviki.horror.wear;

import java.util.ArrayList;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.gear.Whistle;
import ru.slaviki.horror.voice.Radios;

public final class Belt {
	private static final ResourceLocation THERMOS = ResourceLocation.fromNamespaceAndPath("slaviki_frost", "thermos");
	// Air сравнивает рации по ссылке. Сам компонент контейнера менять изнутри нельзя.
	private record Radio(ItemContainerContents source, ItemStack stack) {}
	private static final AttachmentType<Radio> ACTIVE = AttachmentRegistry.<Radio>builder().buildAndRegister(WearInit.id("active_radio"));

	private Belt() {}

	static void init() {
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) -> player.isSpectator()
				? InteractionResultHolder.pass(player.getItemInHand(hand)) : use(player, player.getItemInHand(hand)));
	}

	private static int pocket(ItemStack item) {
		if (item.is(Radios.RADIO)) return 0;
		if (item.is(Flashlight.ITEM) || item.is(Whistle.ITEM)) return 1;
		if (Battery.isBattery(item) || item.has(DataComponents.FOOD)
				|| THERMOS.equals(BuiltInRegistries.ITEM.getKey(item.getItem()))) return 2;
		return -1;
	}

	private static ItemContainerContents contents(ItemStack belt) {
		return belt.is(WearInit.BELT_RIG) ? belt.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
				: ItemContainerContents.EMPTY;
	}

	public static boolean empty(ItemStack belt) {
		return contents(belt).nonEmptyStream().findAny().isEmpty();
	}

	public static ItemStack get(ItemStack belt, int index) {
		var source = contents(belt);
		if (source == ItemContainerContents.EMPTY) return ItemStack.EMPTY;
		for (var item : source.nonEmptyItems()) if (pocket(item) == index) return item;
		return ItemStack.EMPTY;
	}

	// Порядок в контейнере сохраняет очерёдность укладки.
	public static boolean put(ItemStack belt, ItemStack from) {
		int index = pocket(from);
		if (!belt.is(WearInit.BELT_RIG) || index < 0 || !get(belt, index).isEmpty() || !from.getItem().canFitInsideContainerItems()) return false;
		var items = new ArrayList<>(contents(belt).stream().toList());
		if (items.size() >= 3) return false;
		items.add(from.split(1));
		belt.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
		return true;
	}

	static ItemStack pop(ItemStack belt) {
		var items = new ArrayList<>(contents(belt).stream().toList());
		if (items.isEmpty()) return ItemStack.EMPTY;
		var last = items.removeLast();
		if (items.isEmpty()) belt.remove(DataComponents.CONTAINER);
		else belt.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
		last.remove(Radios.LIVE);
		return last;
	}

	public static ItemStack radio(Player player) {
		var belt = Wear.BELT.get(player);
		var source = contents(belt);
		if (source == ItemContainerContents.EMPTY) {
			if (!player.level().isClientSide) {
				var target = (AttachmentTarget) player;
				if (target.getAttached(ACTIVE) != null) target.removeAttached(ACTIVE);
			}
			return ItemStack.EMPTY;
		}
		if (player.level().isClientSide) return get(belt, 0);
		var target = (AttachmentTarget) player;
		var active = target.getAttached(ACTIVE);
		if (active == null || active.source != source) {
			active = new Radio(source, get(belt, 0).copy());
			target.setAttached(ACTIVE, active);
		}
		return active.stack;
	}

	private static void save(Player player, ItemStack device) {
		var belt = Wear.BELT.get(player);
		int index = pocket(device);
		var source = contents(belt);
		var current = get(belt, index);
		if (index < 0 || !current.is(device.getItem()) || ItemStack.matches(current, device)) return;
		var target = (AttachmentTarget) player;
		var active = target.getAttached(ACTIVE);
		ItemStack keepRadio = index != 0 && active != null && active.source == source ? active.stack : null;
		var updated = ItemContainerContents.fromItems(source.stream()
				.map(item -> {
					int slot = pocket(item);
					if (slot == index) return device;
					if (slot == 0 && keepRadio != null) return keepRadio;
					return item;
				}).toList());
		var next = belt.copy();
		next.set(DataComponents.CONTAINER, updated);
		if (index == 0) target.setAttached(ACTIVE, new Radio(updated, device));
		else if (keepRadio != null) target.setAttached(ACTIVE, new Radio(updated, keepRadio));
		Wear.BELT.set(player, next);
	}

	static InteractionResultHolder<ItemStack> use(Player player, ItemStack held) {
		var belt = Wear.BELT.get(player);
		if (!player.isShiftKeyDown() || !belt.is(WearInit.BELT_RIG)) return InteractionResultHolder.pass(held);
		if (held.is(Radios.RADIO) && get(belt, 0).isEmpty()) {
			if (!player.level().isClientSide) {
				var next = belt.copy();
				if (put(next, held)) Wear.BELT.set(player, next);
			}
			return InteractionResultHolder.sidedSuccess(held, player.level().isClientSide);
		}
		if (Battery.isBattery(held)) {
			var radio = get(belt, 0);
			if (radio.is(Radios.RADIO) && Battery.charge(radio) < Battery.capacity(radio)) {
				if (!player.level().isClientSide) {
					var live = radio(player);
					if (Battery.refill(live, held, player)) {
						live.set(Radios.ON, true);
						save(player, live);
					}
				}
				return InteractionResultHolder.sidedSuccess(held, player.level().isClientSide);
			}
			var light = lamp(player);
			if (light.is(Flashlight.ITEM) && Battery.charge(light) < Battery.capacity(light)) {
				if (!player.level().isClientSide) {
					var copy = light.copy();
					if (Battery.refill(copy, held, player)) save(player, copy);
				}
				return InteractionResultHolder.sidedSuccess(held, player.level().isClientSide);
			}
		}
		return InteractionResultHolder.pass(held);
	}

	public static ItemStack lamp(Player player) {
		return get(Wear.BELT.get(player), 1);
	}

	public static void toggle(ServerPlayer player) {
		var light = lamp(player).copy();
		if (!light.is(Flashlight.ITEM)) return;
		Flashlight.toggle(light, player);
		save(player, light);
	}

	public static void tick(ServerPlayer player) {
		if (!Wear.BELT.get(player).is(WearInit.BELT_RIG)) return;
		long time = player.level().getGameTime();
		var radio = radio(player);
		if (!radio.isEmpty()) {
			if (time % 40 == 0) radio.inventoryTick(player.level(), player, -1, false);
			save(player, radio);
		}
		if (time % 20 == 0 && Flashlight.on(lamp(player))) {
			var light = lamp(player).copy();
			light.inventoryTick(player.level(), player, -1, false);
			save(player, light);
		}
	}
}
