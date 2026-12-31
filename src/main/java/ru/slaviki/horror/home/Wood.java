package ru.slaviki.horror.home;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/** Все виды ванильных досок: из каждого свой шкаф, ставни и люк */
public enum Wood {
	OAK(Blocks.OAK_PLANKS, Blocks.OAK_TRAPDOOR, BlockSetType.OAK),
	SPRUCE(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_TRAPDOOR, BlockSetType.SPRUCE),
	BIRCH(Blocks.BIRCH_PLANKS, Blocks.BIRCH_TRAPDOOR, BlockSetType.BIRCH),
	JUNGLE(Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_TRAPDOOR, BlockSetType.JUNGLE),
	ACACIA(Blocks.ACACIA_PLANKS, Blocks.ACACIA_TRAPDOOR, BlockSetType.ACACIA),
	DARK_OAK(Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_TRAPDOOR, BlockSetType.DARK_OAK),
	MANGROVE(Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_TRAPDOOR, BlockSetType.MANGROVE),
	CHERRY(Blocks.CHERRY_PLANKS, Blocks.CHERRY_TRAPDOOR, BlockSetType.CHERRY),
	BAMBOO(Blocks.BAMBOO_PLANKS, Blocks.BAMBOO_TRAPDOOR, BlockSetType.BAMBOO),
	CRIMSON(Blocks.CRIMSON_PLANKS, Blocks.CRIMSON_TRAPDOOR, BlockSetType.CRIMSON),
	WARPED(Blocks.WARPED_PLANKS, Blocks.WARPED_TRAPDOOR, BlockSetType.WARPED);

	public final Block planks;
	public final Block trapdoor;
	public final BlockSetType set;

	Wood(Block planks, Block trapdoor, BlockSetType set) {
		this.planks = planks;
		this.trapdoor = trapdoor;
		this.set = set;
	}

	public String id() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}
}
