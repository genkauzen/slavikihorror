package ru.slaviki.horror.frost;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.voice.Radios;

public final class FrostInit implements ModInitializer {
	public static final String ID = "slaviki_frost";
	public static final SoundEvent SIREN = sound("siren");
	public static final SoundEvent ICE_RING = sound("ice_ring");
	public static final SoundEvent WOOD_CRACK = sound("wood_crack");
	public static final SoundEvent HEARTBEAT = sound("heartbeat");
	public static final SoundEvent TELETYPE = sound("teletype");
	public static final Block STOVE = block("stove", new Stove(BlockBehaviour.Properties.of().strength(3).sound(SoundType.METAL)
			.noOcclusion().lightLevel(state -> state.getValue(Stove.LIT) ? 15 : 0)));
	public static final Block THERMOMETER = block("thermometer", new Thermometer(BlockBehaviour.Properties.of().strength(.4f).noCollission().sound(SoundType.GLASS)));
	public static final Item THERMOS = Registry.register(BuiltInRegistries.ITEM, id("thermos"), new ThermosItem(new Item.Properties().stacksTo(1)));

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	private static SoundEvent sound(String name) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
	}

	private static Block block(String name, Block block) {
		Registry.register(BuiltInRegistries.BLOCK, id(name), block);
		Registry.register(BuiltInRegistries.ITEM, id(name), new BlockItem(block, new Item.Properties()));
		return block;
	}

	@Override
	public void onInitialize() {
		Frosts.init();
		Warmth.init();
		ThermosItem.init();
		News.init();
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> {
			tab.accept(STOVE);
			tab.accept(THERMOMETER);
		});
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(THERMOS));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(level instanceof ServerLevel world) || !(player instanceof ServerPlayer reader) || player.isSpectator()
					|| !Atlas.on() || !player.canInteractWithBlock(hit.getBlockPos(), 1)) return InteractionResult.PASS;
			if (player.getItemInHand(hand).is(Radios.RADIO) && News.open(reader, hit.getBlockPos())) return InteractionResult.SUCCESS;
			return InteractionResult.PASS;
		});
	}
}
