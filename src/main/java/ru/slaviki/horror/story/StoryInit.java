package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.story.build.Spots;
import ru.slaviki.horror.story.build.StoryStructure;

/** Модуль «места и история»: вышки и их сеть, замок, малые места, записки, журнал, финал */
public class StoryInit implements ModInitializer {
	public static final String ID = "slaviki_story";
	private static final List<Item> ITEMS = new ArrayList<>();

	public static final Block TERMINAL = device("terminal", new TerminalBlock(metal(SoundType.WOOD)));
	public static final Block RADIO = device("radio", new RadioBlock(metal(SoundType.WOOD)));
	public static final Block GENERATOR = device("generator", new GeneratorBlock(metal(SoundType.METAL)));
	public static final Block FUSE_BOX = device("fuse_box", new FuseBoxBlock(wall()));
	public static final Block LIGHT_SWITCH = device("light_switch", new LightSwitchBlock(wall()));
	public static final Block CABLE = device("cable", new CableBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(.3f)
			.sound(SoundType.WOOL).noOcclusion().noCollission().pushReaction(PushReaction.DESTROY)));
	public static final Block CAGE_LAMP = device("cage_lamp", new CageLampBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1, 6)
			.sound(SoundType.LANTERN).noOcclusion().lightLevel(state -> state.getValue(CageLampBlock.LIT) ? 15 : 0).pushReaction(PushReaction.DESTROY)));
	public static final Block DESK = device("desk", new PropBlock(wood(), false));
	public static final Block CHART = device("chart", new ChartBlock(wood().noCollission().pushReaction(PushReaction.DESTROY)));
	public static final Block PANELLING = device("panelling", new PanelBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2, 3).sound(SoundType.WOOD).ignitedByLava()));
	public static final Block TABLE = device("table", new PropBlock(wood(), false));
	public static final Block CABINET = device("cabinet", new CabinetBlock(wood().sound(SoundType.METAL)));
	public static final Block FILES = device("files", new PropBlock(wood().strength(.3f).noCollission().pushReaction(PushReaction.DESTROY), false));
	/** Часы вышки: стоят на четверти третьего */
	public static final Block CLOCK = device("clock", new PropBlock(wood().strength(.5f).noCollission().pushReaction(PushReaction.DESTROY), true));
	private static BlockBehaviour.Properties light(int glow) {
		return BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).strength(.2f).sound(SoundType.LANTERN).noOcclusion()
				.lightLevel(state -> state.getValue(CageLampBlock.LIT) ? glow : 0).pushReaction(PushReaction.DESTROY);
	}

	public static final Block GARLAND = device("garland", new ru.slaviki.horror.story.yule.GarlandBlock(light(7).noCollission()));
	public static final Block TREE = device("yule_tree", new ru.slaviki.horror.story.yule.TreeBlock(light(9)));
	/** Предмет помнит обёртку: его свёрток остаётся его свёртком и в руках */
	public static final Block GIFT = device("gift", new ru.slaviki.horror.story.yule.GiftBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED)
			.strength(.3f).sound(SoundType.WOOL).noOcclusion().ignitedByLava().pushReaction(PushReaction.DESTROY)));
	/** Столбик тропы с отражателем */
	public static final Block WAYMARK = device("waymark", new ru.slaviki.horror.story.trail.WaymarkBlock(wood().strength(.8f).pushReaction(PushReaction.DESTROY)));
	/** Фотоловушка на столбе */
	public static final Block TRAP = device("photo_trap", new ru.slaviki.horror.story.trail.TrapBlock(wood().pushReaction(PushReaction.DESTROY)));
	/** Снеговик: ночью смотрит туда, где он */
	public static final Block SNOWMAN = device("snowman", new ru.slaviki.horror.story.yule.SnowmanBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
			.strength(.5f).sound(SoundType.SNOW).noOcclusion().pushReaction(PushReaction.DESTROY)));
	/** Мешок Деда Мороза: предмета нет, его не унести */
	public static final Block SACK = block("sack", new ru.slaviki.horror.story.yule.SackBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED)
			.strength(1.2f).sound(SoundType.WOOL).noOcclusion().noCollission().noLootTable().pushReaction(PushReaction.BLOCK)));
	/** Опора канатного спуска */
	public static final Block ZIP_POST = device("zip_post", new ru.slaviki.horror.story.zip.ZipPostBlock(wood().pushReaction(PushReaction.BLOCK)));
	/** Сапоги не по ноге: стоят на его вышке в ряд */
	public static final Block BOOTS = device("boots", new PropBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).strength(.3f).sound(SoundType.WOOL)
			.noOcclusion().noCollission().pushReaction(PushReaction.DESTROY), false));
	/** Рация его вышки: с виду такая же, но в сеть вышек не входит */
	public static final Block DEAD_RADIO = block("dead_radio", new PropBlock(wood().noLootTable(), false));
	public static final Block DESK_LAMP = device("desk_lamp", new DeskLampBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(.5f)
			.sound(SoundType.LANTERN).noOcclusion().lightLevel(state -> state.getValue(CageLampBlock.LIT) ? 12 : 0).pushReaction(PushReaction.DESTROY)));
	public static final Block SARCOPHAGUS = block("sarcophagus", new SarcophagusBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
			.strength(50, 1200).sound(SoundType.POLISHED_DEEPSLATE).noOcclusion().pushReaction(PushReaction.BLOCK)));
	public static final Block DOOR_BELL = block("bell", new DoorBellBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
			.strength(.5f).noCollission().noOcclusion().sound(SoundType.LANTERN).pushReaction(PushReaction.DESTROY)));

	public static final Item ZIP_ROPE = item("zip_rope", new ru.slaviki.horror.story.zip.ZipRopeItem(new Item.Properties().stacksTo(16)));
	public static final Item TOY = item("toy", new ru.slaviki.horror.story.yule.ToyItem(new Item.Properties().stacksTo(1)));
	public static final Item COIL = item("coil", new Item(new Item.Properties().stacksTo(16)));
	public static final Item LAMP = item("lamp", new Item(new Item.Properties().stacksTo(16)));
	public static final Item FUSE = item("fuse", new Item(new Item.Properties().stacksTo(16)));
	public static final Item NOTE = item("note", new NoteItem(new Item.Properties().stacksTo(1)));
	public static final Item MEMO = item("memo", new MemoItem(new Item.Properties().stacksTo(1)));
	public static final Item JOURNAL = item("journal", new JournalItem(new Item.Properties().stacksTo(1)));
	public static final Item LEDGER = item("ledger", new Item(relic()));
	public static final Item DOOR_BELL_ITEM = item("bell", new BlockItem(DOOR_BELL, relic()));
	public static final Item SOIL = item("soil", new Item(relic()));

	public static final BlockEntityType<DeviceEntity> DEVICE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("device"),
			BlockEntityType.Builder.of(DeviceEntity::new, TERMINAL, RADIO, GENERATOR, FUSE_BOX, LIGHT_SWITCH).build(null));

	public static final BlockEntityType<CabinetBlock.Drawers> DRAWERS = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("cabinet"),
			BlockEntityType.Builder.of(CabinetBlock.Drawers::new, CABINET).build(null));

	public static final BlockEntityType<ru.slaviki.horror.story.trail.WaymarkBlock.Reflector> REFLECTOR = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("reflector"),
			BlockEntityType.Builder.of(ru.slaviki.horror.story.trail.WaymarkBlock.Reflector::new, WAYMARK).build(null));

	public static final BlockEntityType<ru.slaviki.horror.story.trail.TrapBlock.Card> CARD = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("photo_trap"),
			BlockEntityType.Builder.of(ru.slaviki.horror.story.trail.TrapBlock.Card::new, TRAP).build(null));

	public static final BlockEntityType<ru.slaviki.horror.story.yule.SnowmanBlock.Eyes> EYES = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("snowman"),
			BlockEntityType.Builder.of(ru.slaviki.horror.story.yule.SnowmanBlock.Eyes::new, SNOWMAN).build(null));

	public static final BlockEntityType<ru.slaviki.horror.story.yule.GiftBlock.Tag> GIFT_TAG = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("gift"),
			BlockEntityType.Builder.of(ru.slaviki.horror.story.yule.GiftBlock.Tag::new, GIFT).build(null));

	public static final BlockEntityType<ru.slaviki.horror.story.zip.ZipPost> ZIP_POST_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("zip_post"),
			BlockEntityType.Builder.of(ru.slaviki.horror.story.zip.ZipPost::new, ZIP_POST).build(null));
	public static final net.minecraft.world.entity.EntityType<ru.slaviki.horror.story.zip.ZipRoller> ZIP_ROLLER = Registry.register(BuiltInRegistries.ENTITY_TYPE, id("zip_roller"),
			net.minecraft.world.entity.EntityType.Builder.<ru.slaviki.horror.story.zip.ZipRoller>of(ru.slaviki.horror.story.zip.ZipRoller::new, net.minecraft.world.entity.MobCategory.MISC)
					.sized(.6f, 2.3f).clientTrackingRange(10).updateInterval(20).fireImmune().noSummon().build("zip_roller"));
	/** С какой опоры начали тянуть моток */
	public static final DataComponentType<net.minecraft.core.BlockPos> ZIP_FROM = component("zip_from", DataComponentType.<net.minecraft.core.BlockPos>builder()
			.persistent(net.minecraft.core.BlockPos.CODEC).networkSynchronized(net.minecraft.core.BlockPos.STREAM_CODEC));

	/** Какая это записка; нет - ещё не прочитана */
	public static final DataComponentType<Integer> NOTE_ID = component("note", DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
	/** Где её нашли: от этого зависит, из какой она стопки */
	public static final DataComponentType<String> NOTE_PLACE = component("place", DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));

	/** Какая это ёлочная игрушка, 0..11 */
	public static final DataComponentType<Integer> TOY_KIND = component("toy", DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

	/** Памятка поста: канал, потом парами сторона света и расстояние до соседних вышек */
	public static final DataComponentType<List<Integer>> POST = component("post", DataComponentType.<List<Integer>>builder()
			.persistent(Codec.INT.listOf()).networkSynchronized(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16))));

	public static final StructureType<StoryStructure> PLACE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, id("place"), () -> StoryStructure.CODEC);
	public static final StructurePieceType PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, id("place"), (StructurePieceType.ContextlessType) PlacePiece::new);
	public static final StructurePieceType THICKET = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, id("thicket"), (StructurePieceType.ContextlessType) ru.slaviki.horror.story.build.ThicketPiece::new);
	public static final StructurePieceType TRAIL = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, id("trail"), (StructurePieceType.ContextlessType) ru.slaviki.horror.story.trail.TrailPiece::new);
	public static final StructurePlacementType<Spots> SPOTS = Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, id("spots"), () -> Spots.CODEC);
	public static final StructurePlacementType<ru.slaviki.horror.story.build.Nooks> NOOKS = Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, id("nooks"), () -> ru.slaviki.horror.story.build.Nooks.CODEC);
	public static final net.minecraft.world.level.storage.loot.functions.LootItemFunctionType<TowerMap> TOWER_MAP = Registry.register(BuiltInRegistries.LOOT_FUNCTION_TYPE, id("tower_map"),
			new net.minecraft.world.level.storage.loot.functions.LootItemFunctionType<>(TowerMap.CODEC));
	/** Значок вышки на ванильной карте */
	public static final net.minecraft.core.Holder<net.minecraft.world.level.saveddata.maps.MapDecorationType> TOWER_MARK = Registry.registerForHolder(BuiltInRegistries.MAP_DECORATION_TYPE, id("tower"),
			new net.minecraft.world.level.saveddata.maps.MapDecorationType(id("tower"), true, 0x7A2A1C, true, false));
	public static final LootItemConditionType RELIC = Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, id("relic_missing"), new LootItemConditionType(RelicMissing.CODEC));

	public static final SoundEvent SWITCH = sound("switch");
	public static final SoundEvent PART = sound("generator.part");
	public static final SoundEvent COAL = sound("generator.coal");
	public static final SoundEvent CRANK = sound("generator.crank");
	public static final SoundEvent START = sound("generator.start");
	public static final SoundEvent STOP = sound("generator.stop");
	public static final SoundEvent HUM = sound("generator.hum");
	public static final SoundEvent TAPE = sound("terminal.tape");
	public static final SoundEvent STONE = sound("tomb.stone");
	public static final SoundEvent CANDLE = sound("tomb.candle");
	public static final SoundEvent DOOR_BELL_RING = sound("bell");
	public static final SoundEvent PENCIL = sound("journal.pencil");
	public static final SoundEvent PAPER = sound("note.paper");

	public static final SoundEvent TUMBLER = sound("radio.tumbler");
	public static final SoundEvent KNOB = sound("radio.knob");
	public static final SoundEvent WARMUP = sound("radio.warmup");
	public static final SoundEvent HISS = sound("radio.hiss");
	public static final SoundEvent RADIO_KEY = sound("radio.key");
	public static final SoundEvent RADIO_TAIL = sound("radio.tail");
	public static final SoundEvent STATIC = sound("radio.static");
	/** Приёмник поймал прежнюю смену */
	public static final SoundEvent SHIFT = sound("radio.shift");
	/** Мачта стонет под весом или в бурю */
	public static final SoundEvent MAST = sound("mast");
	public static final SoundEvent FAR_MORSE = sound("radio.far_morse");
	public static final SoundEvent KNOCK = sound("radio.knock");
	public static final SoundEvent BREAKER = sound("breaker");
	public static final SoundEvent BLOWN = sound("blown");
	public static final SoundEvent LIGHT_SWITCH_CLICK = sound("light_switch");

	public static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath(ID, name);
	}

	private static BlockBehaviour.Properties metal(SoundType sound) {
		return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5f, 6).sound(sound).noOcclusion()
				.lightLevel(state -> state.getValue(DeviceBlock.LIT) ? 5 : 0).pushReaction(PushReaction.BLOCK);
	}

	private static BlockBehaviour.Properties wood() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2, 3).sound(SoundType.WOOD).noOcclusion().ignitedByLava();
	}

	private static BlockBehaviour.Properties wall() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5f, 6).sound(SoundType.METAL).noOcclusion().noCollission()
				.pushReaction(PushReaction.DESTROY);
	}

	private static Item.Properties relic() {
		return new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.UNCOMMON);
	}

	private static Block block(String name, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK, id(name), block);
	}

	private static Block device(String name, Block block) {
		block(name, block);
		item(name, new BlockItem(block, new Item.Properties()));
		return block;
	}

	private static Item item(String name, Item item) {
		ITEMS.add(item);
		return Registry.register(BuiltInRegistries.ITEM, id(name), item);
	}

	private static <T> DataComponentType<T> component(String name, DataComponentType.Builder<T> builder) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id(name), builder.build());
	}

	private static SoundEvent sound(String name) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
	}

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.ITEM, id("sarcophagus"), new BlockItem(SARCOPHAGUS, new Item.Properties()));
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(tab -> {
			ITEMS.forEach(tab::accept);
			tab.accept(SARCOPHAGUS);
		});
		StoryNet.init();
		Goals.init();
		ru.slaviki.horror.story.build.Woods.init();
		RadioStation.init();
		ru.slaviki.horror.story.watch.NightWatch.init();
		StoryLoot.init();
		Park.init();
		ru.slaviki.horror.story.yule.Yule.init();
		ru.slaviki.horror.story.trail.Trails.init();
		ru.slaviki.horror.story.yule.SnowmanBlock.init();
		ru.slaviki.horror.story.trail.TrapBlock.init();
		Places.init();
		ru.slaviki.horror.story.build.OldLand.init();
		ru.slaviki.horror.story.zip.Zip.init();
		HisTower.init();
		Cozy.init();
		StoryCommand.init();
		ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof DeviceEntity) {
				Towers.of(level).join(level, entity.getBlockPos(), entity.getBlockState());
			}
		});
		ServerTickEvents.END_WORLD_TICK.register(level -> Towers.of(level).tick(level));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Story.of(server).tick(server);
			if (server.getTickCount() % 5 == 0) {
				var watch = ru.slaviki.horror.story.watch.NightWatch.of(server);
				if (server.getTickCount() % 20 == 0) {
					watch.tick(server.overworld());
				}
				watch.scan(server.overworld());
			}
			Goals.tick(server);
			ru.slaviki.horror.story.yule.Yule.of(server).tick(server.overworld());
			ru.slaviki.horror.story.yule.Feast.of(server).tick(server.overworld());
			ru.slaviki.horror.story.trail.Haunt.tick(server.overworld());
			ru.slaviki.horror.story.trail.TrapBlock.tick(server.overworld());
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				Story.of(player.server).died(player);
				if (source.is(ru.slaviki.horror.home.Comeback.INTRUDER)) {
					ru.slaviki.horror.story.yule.Yule.of(player.server).took(player);
				}
			}
		});
		// последнюю ночь не проспать
		EntitySleepEvents.ALLOW_SLEEPING.register((player, pos) ->
				player instanceof ServerPlayer server && Finale.active(server.serverLevel()) ? Player.BedSleepingProblem.OTHER_PROBLEM : null);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && level instanceof ServerLevel serverLevel && player instanceof ServerPlayer server) {
				net.minecraft.core.BlockPos hitPos = hit.getBlockPos();
				if (level.getBlockState(hitPos).getBlock() instanceof ShutterBlock && level.getBlockState(hitPos).getValue(ShutterBlock.OPEN)) {
					Story.of(serverLevel).shutter(server);
				} else if (player.getItemInHand(hand).is(net.minecraft.world.item.Items.LANTERN)
						&& level.getBlockState(hitPos).is(net.minecraft.world.level.block.Blocks.CHAIN)
						&& Sites.inside(serverLevel, hitPos, Sites.WELL)) {
					net.minecraft.core.BlockPos bottom = hitPos;
					while (level.getBlockState(bottom.below()).is(net.minecraft.world.level.block.Blocks.CHAIN)) {
						bottom = bottom.below();
					}
					net.minecraft.core.BlockPos hang = bottom.below();
					if (level.getBlockState(hang).canBeReplaced()) {
						level.setBlock(hang, net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState()
								.setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true), 3);
						player.getItemInHand(hand).consume(1, player);
						level.playSound(null, hang, net.minecraft.sounds.SoundEvents.CHAIN_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, .8f, 1f);
						Story story = Story.of(serverLevel);
						story.board().wellLit(serverLevel, story, hang);
						return InteractionResult.CONSUME;
					}
				}
			}
			return InteractionResult.PASS;
		});
	}
}
