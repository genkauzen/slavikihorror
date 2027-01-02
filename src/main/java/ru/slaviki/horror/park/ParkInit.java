package ru.slaviki.horror.park;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.minecraft.world.level.material.MapColor;
import ru.slaviki.horror.park.build.CityKit;
import ru.slaviki.horror.park.build.FarmKit;
import ru.slaviki.horror.park.build.Kits;
import ru.slaviki.horror.park.build.SiteKit;
import ru.slaviki.horror.park.build.VillageKit;

public final class ParkInit implements ModInitializer {
	public static final String ID = "slaviki_park";

	public static final StructurePlacementType<AtlasPlacement> PLACEMENT = Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, id("atlas"), () -> AtlasPlacement.CODEC);
	public static final StructureType<AtlasStructure> STRUCTURE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, id("atlas"), () -> AtlasStructure.CODEC);

	/** Полосатый столбик с отражателем у трассы */
	public static final Block POST = block("road_post", new ThinBlock(metal().noOcclusion(), 6, 27));
	public static final Block POLE = block("lamp_pole", new ThinBlock(metal().noOcclusion(), 6, 16));
	public static final Block LAMP = block("street_lamp", new LampBlock(metal().noOcclusion().lightLevel(state -> state.getValue(LampBlock.LIT) ? 14 : 0)));
	public static final Block SIGN = block("road_sign", new SignBoard(metal().noOcclusion()));
	public static final BlockEntityType<SignEntity> SIGN_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("road_sign"), BlockEntityType.Builder.of(SignEntity::new, SIGN).build(null));

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	private static BlockBehaviour.Properties metal() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5f, 3).sound(SoundType.METAL);
	}

	private static Block block(String name, Block block) {
		Registry.register(BuiltInRegistries.BLOCK, id(name), block);
		Registry.register(BuiltInRegistries.ITEM, id(name), new BlockItem(block, new Item.Properties()));
		return block;
	}

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.FEATURE, id("earthworks"), new Earthworks());
		Registry.register(BuiltInRegistries.FEATURE, id("roadside"), new Roadside());
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.RAW_GENERATION, ResourceKey.create(Registries.PLACED_FEATURE, id("earthworks")));
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.VEGETAL_DECORATION, ResourceKey.create(Registries.PLACED_FEATURE, id("roadside")));
		Kits.add(new VillageKit());
		Kits.add(new CityKit());
		Kits.add(new SiteKit());
		Kits.add(new FarmKit());
		ParkWorld.init();
		ParkCommand.init();
		Atlas.ready();
	}
}
