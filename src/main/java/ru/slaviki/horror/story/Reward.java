package ru.slaviki.horror.story;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Награды: батарейки приходят из модуля снаряжения через тег, поэтому модули не зависят друг от друга */
final class Reward {
	private static final TagKey<Item> BATTERIES = tag("batteries");

	private Reward() {
	}

	private static TagKey<Item> tag(String name) {
		return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("slavikihorror", name));
	}

	private static Item first(TagKey<Item> tag, Item otherwise) {
		return BuiltInRegistries.ITEM.getTag(tag).flatMap(set -> set.stream().findFirst()).map(Holder::value).orElse(otherwise);
	}

	private static void give(ServerPlayer player, Item item, int count) {
		ItemStack stack = new ItemStack(item, count);
		if (!player.addItem(stack)) {
			player.drop(stack, false);
		}
	}

	static Item battery() {
		return first(BATTERIES, Items.COPPER_INGOT);
	}

	private static Item part(ServerPlayer player) {
		return switch (player.getRandom().nextInt(3)) {
			case 0 -> StoryInit.COIL;
			case 1 -> StoryInit.LAMP;
			default -> StoryInit.FUSE;
		};
	}

	static void task(ServerPlayer player, Task task) {
		give(player, first(BATTERIES, Items.COPPER_INGOT), task.act < 3 ? 2 : 3);
		switch (task) {
			case READ_NOTE, SEARCH_CAMP -> give(player, Items.BREAD, 3);
			case START_GENERATOR, LEAVE_LINE -> give(player, part(player), 1);
			case FIND_CASTLE, THREE_THINGS -> give(player, Items.GOLDEN_CARROT, 2);
			default -> {
			}
		}
	}

	static void errand(ServerPlayer player, Errand errand) {
		switch (player.getRandom().nextInt(4)) {
			case 0 -> give(player, Items.GOLDEN_CARROT, 1);
			case 1 -> give(player, part(player), 1);
			case 2 -> give(player, Items.COOKED_BEEF, 3);
			default -> give(player, first(BATTERIES, Items.COPPER_INGOT), 2);
		}
	}
}
