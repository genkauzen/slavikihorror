package ru.slaviki.horror.wear;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.HeadCamItem;

public enum Wear {
	HAT, FACE, DEVICE, BODY, HANDS, LEGS, BACK, BELT;

	public static final int FIRST = 46;
	private static final List<ItemStack> EMPTY = Collections.nCopies(values().length, ItemStack.EMPTY);
	private static final AttachmentType<List<ItemStack>> ITEMS = AttachmentRegistry.<List<ItemStack>>builder()
			.persistent(ItemStack.OPTIONAL_CODEC.listOf().xmap(Wear::slots, Wear::slots)).copyOnDeath()
			.syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.all())
			.buildAndRegister(WearInit.id("items"));

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static List<ItemStack> items(Player player) {
		return slots(((AttachmentTarget) player).getAttachedOrElse(ITEMS, EMPTY));
	}

	static List<ItemStack> slots(List<ItemStack> items) {
		if (items.size() == EMPTY.size()) return items;
		var result = new ArrayList<ItemStack>(EMPTY);
		for (int i = 0; i < Math.min(items.size(), values().length); i++) result.set(i, items.get(i));
		return List.copyOf(result);
	}

	public ItemStack get(Player player) {
		return items(player).get(ordinal());
	}

	public void set(Player player, ItemStack stack) {
		var next = new ArrayList<>(items(player));
		next.set(ordinal(), stack.isEmpty() ? ItemStack.EMPTY : stack);
		((AttachmentTarget) player).setAttached(ITEMS, List.copyOf(next));
	}

	static void replace(Player player, List<ItemStack> next) {
		((AttachmentTarget) player).setAttached(ITEMS, slots(List.copyOf(next)));
	}

	public static Wear slot(ItemStack stack) {
		return stack.getItem() instanceof Clothing item ? item.slot : stack.getItem() instanceof HeadCamItem ? DEVICE : null;
	}

	public boolean removable(Player player) {
		return player.isCreative() || !EnchantmentHelper.has(get(player), EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE);
	}

	public static InteractionResultHolder<ItemStack> equip(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		Wear place = slot(held);
		if (place == null || held.getCount() != 1 || !place.removable(player)) return InteractionResultHolder.fail(held);
		ItemStack old = place.get(player);
		if (player.level().isClientSide) return InteractionResultHolder.success(held);
		place.set(player, held.copy());
		player.setItemInHand(hand, old);
		return InteractionResultHolder.consume(old);
	}

	public static int insulation(Player player) {
		return BODY.get(player).is(WearInit.WARM_SUIT) ? 2 : 1;
	}

	public static void disguise(AttachmentTarget target, Player friend) {
		target.setAttached(ITEMS, friend == null ? EMPTY : items(friend).stream()
				.map(stack -> stack.isEmpty() ? ItemStack.EMPTY : stack.getItem().getDefaultInstance()).toList());
		target.setAttached(WearInit.SHOW, friend != null && WearInit.showArmor(friend));
	}

	public static void copyLook(AttachmentTarget mask, AttachmentTarget source) {
		var look = source.getAttachedOrElse(ITEMS, EMPTY);
		if (mask.getAttached(ITEMS) != look) mask.setAttached(ITEMS, look);
		boolean armor = source.getAttachedOrElse(WearInit.SHOW, false);
		if (mask.getAttachedOrElse(WearInit.SHOW, false) != armor) mask.setAttached(WearInit.SHOW, armor);
	}

	static void tick(ServerPlayer player) {
		Belt.tick(player);
		Clothing.age(player);
		ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
		if (helmet.getItem() instanceof HeadCamItem) {
			player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			if (DEVICE.get(player).isEmpty()) DEVICE.set(player, helmet);
			else player.getInventory().placeItemBackInInventory(helmet);
		}
		ItemStack camera = DEVICE.get(player);
		if (!camera.isEmpty()) {
			int before = Battery.charge(camera);
			camera.inventoryTick(player.level(), player, FIRST + DEVICE.ordinal(), false);
			if (Battery.charge(camera) != before) DEVICE.set(player, camera);
		}
	}
}
