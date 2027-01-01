package ru.slaviki.horror.gear;

import java.util.UUID;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import ru.slaviki.horror.SlavikiHorror;

/** Всё, что регистрирует модуль снаряжения */
public final class Things {
	public static final int DAY = 24000;

	/** По этим вещам друга видно на карте. Рация добавляется сюда своим модулем. */
	public static final TagKey<Item> TRACKABLE = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "trackable"));

	/** Заряд в тиках работы */
	public static final DataComponentType<Integer> CHARGE = component("charge", ExtraCodecs.NON_NEGATIVE_INT, ByteBufCodecs.VAR_INT);
	public static final DataComponentType<UUID> TABLET_ID = component("tablet", UUIDUtil.CODEC, UUIDUtil.STREAM_CODEC);
	public static final DataComponentType<Tape.Label> TAPE = component("tape", Tape.Label.CODEC, Tape.Label.STREAM);

	public static final SoundEvent BATTERY_INSERT = sound("battery.insert");
	public static final SoundEvent CAMERA_TILT = sound("camera.tilt");
	public static final SoundEvent CAMERA_LINK = sound("camera.link");
	public static final SoundEvent TABLET_ON = sound("tablet.on");
	public static final SoundEvent FAN_LOOP = sound("fan.loop");
	public static final SoundEvent TABLET_SWITCH = sound("tablet.switch");
	public static final SoundEvent TABLET_OFF = sound("tablet.off");
	public static final SoundEvent TABLET_ALARM = sound("tablet.alarm");
	public static final SoundEvent SENSOR = sound("sensor");
	public static final SoundEvent TABLET_DENIED = sound("tablet.denied");
	public static final SoundEvent STATIC = sound("static");
	public static final SoundEvent TAPE_EJECT = sound("tape.eject");
	public static final SoundEvent TAPE_INSERT = sound("tape.insert");

	public static final Block TRIPOD = block("camera", new TripodBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.lightLevel(state -> state.getValue(TripodBlock.LIT) ? 13 : 0)
			.strength(.4f).sound(SoundType.COPPER).noOcclusion().pushReaction(PushReaction.DESTROY)));
	public static final Block MARKER = block("marker", new MarkerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE)
			.strength(.3f).sound(SoundType.COPPER).noOcclusion().pushReaction(PushReaction.DESTROY)));
	public static final Block SENSOR_BLOCK = block("sensor", new SensorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(.3f).sound(SoundType.COPPER).noOcclusion().noCollission().pushReaction(PushReaction.DESTROY)
			.lightLevel(state -> state.getValue(SensorBlock.BLINKS) % 2 * 3)));
	public static final Block MONITOR_BLOCK = block("monitor", new MonitorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(.6f).sound(SoundType.COPPER).noOcclusion().pushReaction(PushReaction.DESTROY)
			.lightLevel(state -> state.getValue(MonitorBlock.ON) ? 4 : 0)));
	public static final Block HEATER = block("heater", new HeaterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
			.strength(.6f).sound(SoundType.COPPER).noOcclusion().pushReaction(PushReaction.DESTROY)
			.lightLevel(state -> state.getValue(PluggedEntity.LIT) ? 6 : 0)));
	public static final Block WEATHER_STATION = block("weather_station", new WeatherStationBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
			.strength(.4f).sound(SoundType.COPPER).noOcclusion().noCollission().pushReaction(PushReaction.DESTROY)));
	public static final Block SEARCHLIGHT = block("searchlight", new SearchlightBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(.6f).sound(SoundType.COPPER).noOcclusion().pushReaction(PushReaction.DESTROY)
			.lightLevel(state -> state.getValue(PluggedEntity.LIT) ? 10 : 0)));
	public static final Block FAN = block("fan", new FanBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
			.strength(.4f).sound(SoundType.COPPER).noOcclusion().pushReaction(PushReaction.DESTROY)));
	/** Работающие обогреватели, прожекторы и вентиляторы */
	public static final Running WARM = new Running(), BEAMS = new Running(), WIND = new Running();
	public static final BlockEntityType<FanEntity> FAN_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("fan"),
			FabricBlockEntityTypeBuilder.create(FanEntity::new, FAN).build());
	public static final BlockEntityType<HeaterEntity> HEATER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("heater"),
			FabricBlockEntityTypeBuilder.create(HeaterEntity::new, HEATER).build());
	public static final BlockEntityType<WeatherStationEntity> WEATHER_STATION_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("weather_station"),
			FabricBlockEntityTypeBuilder.create(WeatherStationEntity::new, WEATHER_STATION).build());
	public static final BlockEntityType<SearchlightEntity> SEARCHLIGHT_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("searchlight"),
			FabricBlockEntityTypeBuilder.create(SearchlightEntity::new, SEARCHLIGHT).build());
	public static final BlockEntityType<TripodEntity> TRIPOD_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera"),
			FabricBlockEntityTypeBuilder.create(TripodEntity::new, TRIPOD).build());
	public static final BlockEntityType<MarkerEntity> MARKER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("marker"),
			FabricBlockEntityTypeBuilder.create(MarkerEntity::new, MARKER).build());

	public static final BlockEntityType<SensorEntity> SENSOR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("sensor"),
			FabricBlockEntityTypeBuilder.create(SensorEntity::new, SENSOR_BLOCK).build());
	public static final BlockEntityType<MonitorEntity> MONITOR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("monitor"),
			FabricBlockEntityTypeBuilder.create(MonitorEntity::new, MONITOR_BLOCK).build());

	public static final Item BATTERY = item("battery", new Item(new Item.Properties()));
	public static final Item CAMERA_ITEM = item("camera", new PoweredBlockItem(TRIPOD, TripodEntity.CAPACITY, new Item.Properties().stacksTo(1)));
	public static final Item TABLET = item("tablet", new TabletItem(new Item.Properties()));
	public static final Item MARKER_ITEM = item("marker", new PoweredBlockItem(MARKER, MarkerEntity.CAPACITY, new Item.Properties().stacksTo(16)));
	public static final Item SENSOR_ITEM = item("sensor", new BlockItem(SENSOR_BLOCK, new Item.Properties().stacksTo(16)));
	public static final Item MONITOR_ITEM = item("monitor", new BlockItem(MONITOR_BLOCK, new Item.Properties().stacksTo(4)));
	public static final Item HEATER_ITEM = item("heater", new BlockItem(HEATER, new Item.Properties().stacksTo(4)));
	public static final Item FAN_ITEM = item("fan", new BlockItem(FAN, new Item.Properties().stacksTo(4)));
	public static final Item WEATHER_STATION_ITEM = item("weather_station", new BlockItem(WEATHER_STATION, new Item.Properties().stacksTo(4)));
	public static final Item SEARCHLIGHT_ITEM = item("searchlight", new BlockItem(SEARCHLIGHT, new Item.Properties().stacksTo(4)));
	public static final Item HEADCAM = item("headcam", new HeadCamItem(new Item.Properties()));
	public static final Item TAPE_ITEM = item("tape", new TapeItem(new Item.Properties().stacksTo(1).fireResistant()));
	public static final Item MANUAL = item("manual", new ManualItem(new Item.Properties().stacksTo(1)));

	private Things() {
	}

	public static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath(Gear.ID, name);
	}

	static <T> DataComponentType<T> component(String name, Codec<T> codec, StreamCodec<? super RegistryFriendlyByteBuf, T> stream) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id(name), DataComponentType.<T>builder().persistent(codec).networkSynchronized(stream).build());
	}

	private static SoundEvent sound(String name) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
	}

	private static Block block(String name, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK, id(name), block);
	}

	static Item item(String name, Item item) {
		return Registry.register(BuiltInRegistries.ITEM, id(name), item);
	}

	static void init() {
		MonitorEntity.init();
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> {
			for (Item item : new Item[]{BATTERY, TABLET, CAMERA_ITEM, SENSOR_ITEM, MONITOR_ITEM, MARKER_ITEM, HEADCAM, MANUAL,
					HEATER_ITEM, FAN_ITEM, WEATHER_STATION_ITEM, SEARCHLIGHT_ITEM}) {
				tab.accept(item);
			}
		});
	}
}
