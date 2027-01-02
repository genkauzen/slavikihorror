package ru.slaviki.horror.wear;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;

public final class WearInit implements ModInitializer {
	public static final String ID = "slaviki_wear";
	static final AttachmentType<Boolean> SHOW = AttachmentRegistry.<Boolean>builder()
			.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
			.buildAndRegister(id("show_armor"));
	private static final List<Clothing> ALL = new ArrayList<>();
	public static final Clothing WARM_SUIT = add(Wear.BODY, "warm_suit");
	public static final Clothing SACK = add(Wear.BACK, "sack");

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	private static Clothing add(Wear place, String name) {
		Clothing item = new Clothing(name, place);
		ALL.add(item);
		return Registry.register(BuiltInRegistries.ITEM, id(name), item);
	}

	public static boolean showArmor(Player player) {
		return ((AttachmentTarget) player).getAttachedOrElse(SHOW, false);
	}

	public static void toggle(ServerPlayer player) {
		((AttachmentTarget) player).setAttached(SHOW, !showArmor(player));
	}

	@Override
	public void onInitialize() {
		for (String name : List.of("santa_hat", "kokoshnik", "ushanka", "antlers")) add(Wear.HAT, name);
		for (String name : List.of("beard", "hare_mask", "wolf_mask", "ski_mask", "aviators")) add(Wear.FACE, name);
		for (String name : List.of("santa_coat", "snow_coat", "sheepskin", "garland", "epaulette")) add(Wear.BODY, name);
		for (String color : List.of("red", "blue", "green", "white", "yellow", "purple")) {
			if (!color.equals("yellow") && !color.equals("purple")) add(Wear.HAT, color + "_hat");
			add(Wear.FACE, color + "_scarf");
		}
		add(Wear.HANDS, "santa_mittens");
		add(Wear.HANDS, "mittens");
		add(Wear.LEGS, "felt_boots");
		add(Wear.BACK, "backpack");
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.COMBAT).register(tab -> ALL.forEach(tab::accept));
		ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(Wear::tick));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (WarmRecipe.open(server)) handler.player.awardRecipesByKey(List.of(id("warm_suit")));
		});
		LootTableEvents.MODIFY.register((key, table, source, registries) -> {
			String pool;
			if (key.equals(BuiltInLootTables.IGLOO_CHEST)) pool = "polar";
			else if (key.equals(BuiltInLootTables.VILLAGE_TAIGA_HOUSE)) pool = "masks";
			else if (key.equals(BuiltInLootTables.VILLAGE_SNOWY_HOUSE)) pool = "santa";
			else return;
			table.withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(.35f))
					.add(NestedLootTable.lootTableReference(ResourceKey.create(Registries.LOOT_TABLE, id("chests/" + pool)))));
		});
	}
}
