package ru.slaviki.horror.rail;

import java.util.EnumMap;
import java.util.Map;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.netty.buffer.ByteBuf;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Модуль железной дороги (slaviki_rail): вагоны, двери, кабина, физика рессор и поезд-призрак. */
public final class RailInit implements ModInitializer {
	public static final String ID = "slaviki_rail";

	private static BlockBehaviour.Properties hullProps() {
		return BlockBehaviour.Properties.of().forceSolidOn()      // иначе снег идёт сквозь крышу вагона
				.strength(-1.0f, 3600000.0f)
				.noLootTable()
				.noOcclusion()
				.dynamicShape()
				.sound(SoundType.METAL)
				.isSuffocating((s, l, p) -> false)
				.isViewBlocking((s, l, p) -> false)
				.pushReaction(PushReaction.BLOCK);
	}

	public static final Block CAR_ANCHOR = Registry.register(BuiltInRegistries.BLOCK, id("car_anchor"), new CarAnchorBlock(hullProps()));
	public static final Block HULL = Registry.register(BuiltInRegistries.BLOCK, id("hull"), new HullBlock(hullProps()));

	public static final BlockEntityType<CarAnchorEntity> CAR_ANCHOR_ENTITY = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE, id("car_anchor"),
			BlockEntityType.Builder.of(CarAnchorEntity::new, CAR_ANCHOR).build(null));

	public static final EntityType<RailSeat> SEAT = Registry.register(
			BuiltInRegistries.ENTITY_TYPE, id("seat"),
			EntityType.Builder.<RailSeat>of(RailSeat::new, MobCategory.MISC)
					.sized(0.01f, 0.01f).clientTrackingRange(8).updateInterval(10).noSummon().fireImmune().build("seat"));

	public static final EntityType<GhostTrainEntity> GHOST_TRAIN = Registry.register(
			BuiltInRegistries.ENTITY_TYPE, id("ghost_train"),
			EntityType.Builder.<GhostTrainEntity>of(GhostTrainEntity::new, MobCategory.MISC)
					.sized(1.0f, 1.0f).clientTrackingRange(16).updateInterval(2).noSummon().fireImmune().build("ghost_train"));

	public static final SoundEvent HORN = sound("horn");
	public static final SoundEvent DOOR_SWING = sound("door_swing");
	public static final SoundEvent DOOR_SLIDE = sound("door_slide");
	public static final SoundEvent CREAK = sound("creak");
	public static final SoundEvent CLANK = sound("clank");
	public static final SoundEvent LEVER = sound("lever");
	public static final SoundEvent SWITCH = sound("switch");

	public static final Map<CarKind, Item> ITEMS = new EnumMap<>(CarKind.class);

	/** Импульс качки вагона с сервера на клиент (только визуально). */
	public record Sway(BlockPos anchor, float roll, float pitch) implements CustomPacketPayload {
		public static final Type<Sway> TYPE = new Type<>(id("sway"));
		public static final StreamCodec<ByteBuf, Sway> CODEC = StreamCodec.composite(
				BlockPos.STREAM_CODEC, Sway::anchor,
				ByteBufCodecs.FLOAT, Sway::roll,
				ByteBufCodecs.FLOAT, Sway::pitch,
				Sway::new);

		@Override
		public Type<Sway> type() {
			return TYPE;
		}
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	private static SoundEvent sound(String path) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id(path), SoundEvent.createVariableRangeEvent(id(path)));
	}

	private static Item carItem(CarKind kind) {
		return new Item(new Item.Properties().stacksTo(1)) {
			@Override
			public InteractionResult useOn(UseOnContext ctx) {
				if (ctx.getLevel() instanceof ServerLevel server) {
					BlockPos pos = ctx.getClickedPos();
					if (!server.getBlockState(pos).isAir() && !server.getBlockState(pos).getCollisionShape(server, pos).isEmpty()) {
						pos = pos.relative(ctx.getClickedFace());
					}
					Direction facing = ctx.getHorizontalDirection();
					Rail.place(server, pos, kind, facing);
					if (ctx.getPlayer() != null && !ctx.getPlayer().isCreative()) {
						ctx.getItemInHand().shrink(1);
					}
				}
				return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
			}
		};
	}

	@Override
	public void onInitialize() {
		for (CarKind kind : CarKind.values()) {
			Item item = Registry.register(BuiltInRegistries.ITEM, id(kind.id), carItem(kind));
			ITEMS.put(kind, item);
		}
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> ITEMS.values().forEach(tab::accept));
		PayloadTypeRegistry.playS2C().register(Sway.TYPE, Sway.CODEC);

		ServerTickEvents.END_SERVER_TICK.register(RailPhysics::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RailPhysics.clear();
			CarAnchorEntity.clearAll();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (handler.player.getVehicle() instanceof RailSeat) {
				handler.player.stopRiding();
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) ->
				dispatcher.register(literal("rail").requires(s -> s.hasPermission(2))
						.then(literal("place").then(argument("kind", StringArgumentType.word())
								.suggests((ctx, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(CarKind.values()).map(k -> k.id), b))
								.executes(ctx -> {
									CarKind kind = CarKind.find(StringArgumentType.getString(ctx, "kind"));
									if (kind == null) return 0;
									var src = ctx.getSource();
									Direction dir = Direction.fromYRot(src.getRotation().y);
									BlockPos at = BlockPos.containing(src.getPosition()).relative(dir, kind.half + 2);
									return Rail.place(src.getLevel(), at, kind, dir) ? 1 : 0;
								})))
						.then(literal("remove").executes(ctx -> {
							var src = ctx.getSource();
							BlockPos at = BlockPos.containing(src.getPosition());
							return Rail.remove(src.getLevel(), at) ? 1 : 0;
						}))));
	}
}
