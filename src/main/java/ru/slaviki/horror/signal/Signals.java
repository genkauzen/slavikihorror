package ru.slaviki.horror.signal;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import ru.slaviki.horror.SlavikiHorror;

/** Вещи против него: ракета, колокольчик на леске, обманка. Все по желанию, без них вечер тот же. */
public final class Signals {
	public static final Item FLARE = Registry.register(BuiltInRegistries.ITEM, id("flare"), new FlareItem(new Item.Properties().stacksTo(8)));
	public static final Block BELL = Registry.register(BuiltInRegistries.BLOCK, id("bell_line"),
			new BellLine(BlockBehaviour.Properties.of().noCollission().noOcclusion().instabreak().sound(SoundType.WOOD).pushReaction(PushReaction.DESTROY)));
	public static final Item BELL_ITEM = Registry.register(BuiltInRegistries.ITEM, id("bell_line"), new BlockItem(BELL, new Item.Properties()));

	private Signals() {
	}

	private static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, name);
	}

	public static void init() {
		Flares.init();
		Decoy.init();
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> {
			tab.accept(FLARE);
			tab.accept(BELL_ITEM);
		});
	}
}
