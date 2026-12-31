package ru.slaviki.horror.story.build;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import ru.slaviki.horror.story.StoryInit;

/** Лес гуще, чем в самой игре: высокие сосны с голыми стволами и ели-шпили. Посев неровный: где-то чаща, где-то прогалина */
public final class Woods {
	private Woods() {
	}

	/** Весь лес заповедника: сюда ложится первый снег */
	private static final String[] PARK = {"minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow", "minecraft:snowy_plains", "minecraft:taiga", "minecraft:snowy_taiga",
			"minecraft:old_growth_spruce_taiga", "minecraft:old_growth_pine_taiga", "minecraft:grove", "terralith:valley_clearing", "terralith:shield_clearing", "terralith:siberian_taiga",
			"terralith:siberian_grove", "terralith:shield", "terralith:snowy_shield", "terralith:forested_highlands", "terralith:snowy_maple_forest", "terralith:haze_mountain",
			"terralith:wintry_forest", "terralith:wintry_lowlands", "terralith:ice_marsh", "terralith:highlands", "terralith:rocky_mountains"};

	public static void init() {
		Registry.register(BuiltInRegistries.FEATURE, StoryInit.id("snow_cover"), new SnowCover());
		BiomeModifications.addFeature(BiomeSelectors.includeByKey(keys(PARK)), GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
				ResourceKey.create(Registries.PLACED_FEATURE, StoryInit.id("snow_cover")));
		plant("woods_field", "minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow", "terralith:valley_clearing", "terralith:shield_clearing");
		plant("woods_taiga", "minecraft:snowy_plains", "terralith:siberian_taiga", "terralith:siberian_grove");
		plant("woods_old", "minecraft:old_growth_spruce_taiga", "minecraft:snowy_taiga", "terralith:shield", "terralith:snowy_shield", "terralith:forested_highlands",
				"terralith:snowy_maple_forest", "terralith:haze_mountain");
	}

	@SuppressWarnings("unchecked")
	private static ResourceKey<Biome>[] keys(String... biomes) {
		ResourceKey<Biome>[] keys = new ResourceKey[biomes.length];
		for (int i = 0; i < biomes.length; i++) {
			keys[i] = ResourceKey.create(Registries.BIOME, ResourceLocation.parse(biomes[i]));
		}
		return keys;
	}

	private static void plant(String feature, String... biomes) {
		BiomeModifications.addFeature(BiomeSelectors.includeByKey(keys(biomes)), GenerationStep.Decoration.VEGETAL_DECORATION,
				ResourceKey.create(Registries.PLACED_FEATURE, StoryInit.id(feature)));
	}
}
