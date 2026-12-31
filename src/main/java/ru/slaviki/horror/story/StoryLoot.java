package ru.slaviki.horror.story;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;

/** Детали генератора в чужих сундуках: шахты, лагеря, руины, подземелья. Свои таблицы лежат в data. */
final class StoryLoot {
	private static final String[] WHERE = {"mineshaft", "dungeon", "ruin", "camp", "outpost", "cabin", "hut", "stronghold", "village_toolsmith", "village_weaponsmith"};

	private StoryLoot() {
	}

	static void init() {
		LootTableEvents.MODIFY.register((key, table, source, registries) -> {
			String path = key.location().getPath();
			if (key.location().getNamespace().equals(StoryInit.ID) || !path.startsWith("chests/") && !path.contains("/chests/") && !path.contains("chest")) {
				return;
			}
			for (String word : WHERE) {
				if (path.contains(word)) {
					// две попытки: на вышку нужно три детали, на шахту в среднем выходит полторы на каждые два сундука
					for (int i = 0; i < 2; i++) {
						table.withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(.38f))
								.add(LootItem.lootTableItem(StoryInit.COIL)).add(LootItem.lootTableItem(StoryInit.LAMP)).add(LootItem.lootTableItem(StoryInit.FUSE)));
					}
					table.withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(.28f))
							.add(LootItem.lootTableItem(StoryInit.ZIP_ROPE).setWeight(2))
							.add(LootItem.lootTableItem(StoryInit.WAYMARK).setWeight(3).apply(SetItemCountFunction.setCount(UniformGenerator.between(2, 4)))));
					return;
				}
			}
		});
	}
}
