package ru.slaviki.horror.home;

import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

/** Модуль «дом»: укрытия, ставни, люк, тело, возвращение, сон, редкие мобы */
public class HomeInit implements ModInitializer {
	public static final String ID = "slaviki_home";

	public static final Map<Wood, Block> WARDROBES = new EnumMap<>(Wood.class);
	public static final Map<Wood, Block> SHUTTERS = new EnumMap<>(Wood.class);
	public static final Map<Wood, Block> HATCHES = new EnumMap<>(Wood.class);
	public static final Map<Wood, Block> AWNINGS = new EnumMap<>(Wood.class);
	private static final Map<Block, Wood> WOOD_OF = new IdentityHashMap<>();
	public static final Block MUD = block("mud_trail", new MudBlock(BlockBehaviour.Properties.of().noCollission().instabreak()
			.noLootTable().replaceable().noOcclusion().sound(SoundType.MUD).pushReaction(PushReaction.DESTROY)));

	public static final Block CLAWS = block("claw_marks", new ClawBlock(BlockBehaviour.Properties.of().noCollission().instabreak()
			.noLootTable().replaceable().noOcclusion().sound(SoundType.WOOD).pushReaction(PushReaction.DESTROY)));

	private static final Block[] WARDROBE_BLOCKS = wardrobes();

	public static final EntityType<Corpse> CORPSE = Registry.register(BuiltInRegistries.ENTITY_TYPE, id("corpse"),
			EntityType.Builder.<Corpse>of(Corpse::new, MobCategory.MISC).sized(.98f, .4f).clientTrackingRange(8)
					.fireImmune().noSummon().build("corpse"));

	public static final net.minecraft.world.inventory.MenuType<CorpseMenu> CORPSE_MENU = Registry.register(BuiltInRegistries.MENU, id("corpse"),
			new net.minecraft.world.inventory.MenuType<>(CorpseMenu::client, net.minecraft.world.flag.FeatureFlags.VANILLA_SET));

	public static final BlockEntityType<WardrobeEntity> WARDROBE_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
			id("wardrobe"), BlockEntityType.Builder.of(WardrobeEntity::new, WARDROBE_BLOCKS).build(null));

	public static final SoundEvent WARDROBE_OPEN = sound("wardrobe.open");
	public static final SoundEvent WARDROBE_CLOSE = sound("wardrobe.close");
	public static final SoundEvent DRAG = sound("scene.drag");
	public static final SoundEvent CREAK = sound("scene.creak");
	/** Фон всей сцены возвращения */
	public static final SoundEvent AFTER = sound("scene.after");

	static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath(ID, name);
	}

	private static SoundEvent sound(String name) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
	}

	private static Block block(String name, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK, id(name), block);
	}

	public static Wood woodOf(Block block) {
		return WOOD_OF.get(block);
	}

	private static void wooden(Map<Wood, Block> into, String suffix, Function<Wood, Block> make) {
		for (Wood wood : Wood.values()) {
			Block block = block(wood.id() + "_" + suffix, make.apply(wood));
			Registry.register(BuiltInRegistries.ITEM, id(wood.id() + "_" + suffix), new BlockItem(block, new Item.Properties()));
			into.put(wood, block);
			WOOD_OF.put(block, wood);
		}
	}

	private static Block[] wardrobes() {
		wooden(WARDROBES, "wardrobe", wood -> new WardrobeBlock(like(wood).dynamicShape()));
		return WARDROBES.values().toArray(Block[]::new);
	}

	private static BlockBehaviour.Properties like(Wood wood) {
		return BlockBehaviour.Properties.ofFullCopy(wood.planks).noOcclusion()
				.isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false)
				.pushReaction(PushReaction.BLOCK);
	}

	@Override
	public void onInitialize() {
		StraightPanes.init();
		wooden(SHUTTERS, "shutter", wood -> new ShutterBlock(like(wood)));
		wooden(AWNINGS, "awning", wood -> new AwningBlock(like(wood)));
		wooden(HATCHES, "hatch", wood -> new HatchBlock(wood.set, like(wood)));
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> {
			for (Map<Wood, Block> set : java.util.List.of(WARDROBES, SHUTTERS, AWNINGS, HATCHES)) {
				set.values().forEach(tab::accept);
			}
		});
		UseBlockCallback.EVENT.register(ShutterBlock::throughGlass);
		HomeNet.init();
		Tea.init();
		Sit.init();
		HomeHiding.init();
		Din.init();
		Wardrobes.init();
		CoatHooks.init();
		Comeback.init();
		net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, registries, env) -> DeathTrack.registerCommands(dispatcher));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> Corpse.forget());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.onGround()) {
					Corpse.footing(player);
				}
			}
		});
	}
}
