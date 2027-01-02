package ru.slaviki.horror.frost;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import ru.slaviki.horror.wear.Wear;

/** Очки утепления из одежды и временных тёплых глотков. */
public final class Warmth {
	private static AttachmentType<Long> until;

	private Warmth() {}

	static void init() {
		if (until == null) {
			until = AttachmentRegistry.<Long>builder().persistent(Codec.LONG)
					.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly())
					.buildAndRegister(ResourceLocation.fromNamespaceAndPath(FrostInit.ID, "warm_until"));
		}
	}

	public static int of(ServerPlayer player) {
		init();
		int points = 0;
		var worn = Wear.items(player);
		for (Wear slot : Wear.values()) {
			if (slot.ordinal() >= worn.size()) continue;
			ItemStack stack = worn.get(slot.ordinal());
			if (!stack.isEmpty()) points += points(slot.key(), BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
		}
		for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			points += armorPoints(player.getItemBySlot(slot));
		}
		long end = ((AttachmentTarget) player).getAttachedOrElse(until, 0L);
		if (end > player.serverLevel().getGameTime()) points += 2;
		return points;
	}

	static int points(String slot, String id) {
		return switch (slot) {
			case "body" -> switch (id) {
				case "warm_suit" -> 5;
				case "sheepskin" -> 4;
				case "santa_coat", "snow_coat", "old_jacket" -> 3;
				default -> 0;
			};
			case "hat" -> id.equals("ushanka") || id.equals("old_hat") ? 2 : 1;
			case "legs" -> id.equals("felt_boots") || id.equals("old_boots") ? 2 : 0;
			case "hands" -> id.contains("mittens") ? 1 : 0;
			case "face" -> id.endsWith("_scarf") || id.equals("scarf") ? 1 : 0;
			default -> 0;
		};
	}

	static int armorPoints(ItemStack stack) {
		return stack.is(Items.LEATHER_HELMET) || stack.is(Items.LEATHER_CHESTPLATE) || stack.is(Items.LEATHER_LEGGINGS) || stack.is(Items.LEATHER_BOOTS) ? 1 : 0;
	}

	public static void drink(ServerPlayer player) {
		init();
		((AttachmentTarget) player).setAttached(until, player.serverLevel().getGameTime() + 20L * 60 * 3);
	}
}
