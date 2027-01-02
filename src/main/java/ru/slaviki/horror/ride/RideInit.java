package ru.slaviki.horror.ride;

import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.commands.Commands.*;
import static ru.slaviki.horror.ride.Vehicles.Kind;

public final class RideInit implements ModInitializer {
	public static final String ID = "slaviki_ride";
	public static final Map<String, Item> ITEMS = new LinkedHashMap<>();
	static final Map<String, SoundEvent> SOUNDS = new LinkedHashMap<>();
	public static final String[] PARTS = {"plug", "hose", "belt", "lamp", "glass", "ski"};

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(ID, path);
	}

	public static SoundEvent sound(String name) {
		return SOUNDS.get(name);
	}

	private static final AttachmentType<CompoundTag> RETURN = AttachmentRegistry.createPersistent(id("seat"), CompoundTag.CODEC);
	public static final AttachmentType<Long> ROLL = AttachmentRegistry.create(id("roll"),
			b -> b.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	static void roll(Player p) { p.setAttached(ROLL, p.level().getGameTime() + 12); }

	static void remember(Player p, Vehicle v, int seat) {
		var tag = new CompoundTag();
		tag.putUUID("Car", v.getUUID());
		tag.putInt("Seat", seat);
		p.setAttached(RETURN, tag);
	}

	static void resume(ServerPlayer p) {
		var tag = p.getAttached(RETURN);
		if (tag == null) return;
		var entity = p.serverLevel().getEntity(tag.getUUID("Car"));
		if (entity == null && p.tickCount < 200) return;
		p.removeAttached(RETURN);
		if (entity instanceof Vehicle v && p.distanceToSqr(v) < 64 && p.isAlive() && !p.isSpectator())
			v.board(p, tag.getInt("Seat"), true);
	}

	public record Impact(int vehicle, float lost) implements CustomPacketPayload {
		public static final Type<Impact> TYPE = new Type<>(id("impact"));
		static final StreamCodec<FriendlyByteBuf, Impact> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Impact::vehicle, ByteBufCodecs.FLOAT, Impact::lost, Impact::new);
		@Override public Type<Impact> type() { return TYPE; }

		void receive(ServerPlayer p) {
			if (p.isAlive() && !p.isSpectator() && p.getVehicle() instanceof Vehicle v && v.getId() == vehicle
					&& v.getControllingPassenger() == p) v.reportedImpact(lost);
		}
	}

	public record Control(int vehicle, int action) implements CustomPacketPayload {
		public static final int PRESS = 0, RELEASE = 1, LIGHT = 2, BLADE = 3, HORN = 4, SAND = 5, POUR = 6, LOCK = 7, HOLD = 8, SEAT = 9;
		public static final Type<Control> TYPE = new Type<>(id("control"));
		static final StreamCodec<FriendlyByteBuf, Control> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Control::vehicle, ByteBufCodecs.VAR_INT, Control::action, Control::new);

		@Override
		public Type<Control> type() {
			return TYPE;
		}
	}

	/** Игрокам: найден чертёж, показать тост */
	public record Blueprint(String name) implements CustomPacketPayload {
		public static final Type<Blueprint> TYPE = new Type<>(id("blueprint"));
		static final StreamCodec<FriendlyByteBuf, Blueprint> CODEC = StreamCodec.composite(
				ByteBufCodecs.STRING_UTF8, Blueprint::name, Blueprint::new);

		@Override
		public Type<Blueprint> type() {
			return TYPE;
		}
	}

	@Override
	public void onInitialize() {
		for (String name : "key_in ignition crank catch idle drive stop horn door handle pump_take pump_flow cap plow_down plow_scrape beacon".split(" ")) {
			SOUNDS.put(name, Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name))));
		}
		Pumps.init();
		Fleet.init();
		Still.init();
		ITEMS.put("wire", new Item(new Item.Properties()));
		ITEMS.put("key", new Item(new Item.Properties().stacksTo(1)));
		ITEMS.put("canister", new Pumps.Canister());
		ITEMS.put("pump", new BlockItem(Pumps.BLOCK, new Item.Properties()));
		for (String part : PARTS) ITEMS.put(part, new Item(new Item.Properties()));
		for (Kind k : Kind.values()) ITEMS.put(k.id, Vehicles.kit(k));
		ITEMS.forEach((name, item) -> Registry.register(BuiltInRegistries.ITEM, id(name), item));
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab ->
				ITEMS.forEach((name, item) -> {
					if (!name.equals("key")) tab.accept(item);
				}));
		// иначе ваниль заберёт машину из мира вместе с вышедшим игроком
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (handler.player.getVehicle() instanceof Vehicle v) v.disconnect(handler.player);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (var p : server.getPlayerList().getPlayers()) resume(p);
		});
		PayloadTypeRegistry.playC2S().register(Impact.TYPE, Impact.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Impact.TYPE, (msg, ctx) -> msg.receive(ctx.player()));
		PayloadTypeRegistry.playS2C().register(Blueprint.TYPE, Blueprint.CODEC);
		PayloadTypeRegistry.playC2S().register(Control.TYPE, Control.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Control.TYPE, (msg, ctx) -> {
			var p = ctx.player();
			if (p.isSpectator() || !p.isAlive()) return;
			if (msg.action == Control.POUR) Pumps.pour(p, msg.vehicle);
			else if (msg.action == Control.HOLD && p.level().getEntity(msg.vehicle) instanceof Vehicle v) v.hold(p);
			else if (p.getVehicle() instanceof Vehicle v && v.getId() == msg.vehicle) {
				if (msg.action >= Control.SEAT && msg.action < Control.SEAT + 4) v.changeSeat(p, msg.action - Control.SEAT);
				else if (v.getControllingPassenger() == p || msg.action == Control.LOCK) v.control(p, msg.action);
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
			dispatcher.register(literal("ride").requires(s -> s.hasPermission(2))
				.then(literal("spawn").then(argument("kind", StringArgumentType.word())
					.suggests((ctx, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(Kind.values()).map(k -> k.id), b))
					.executes(ctx -> {
						var source = ctx.getSource();
						float yaw = source.getRotation().y;
						Vec3 pos = source.getPosition().add(Vec3.directionFromRotation(0, yaw).scale(3));
						return Vehicles.spawn(source.getLevel(), Kind.find(StringArgumentType.getString(ctx, "kind")),
								pos, yaw, false, Vehicle.TANK, true) == null ? 0 : 1;
					})))
				.then(literal("unlock").then(argument("name", StringArgumentType.word())
					.suggests((ctx, b) -> SharedSuggestionProvider.suggest(Unlocks.names(), b))
					.executes(ctx -> Unlocks.open(ctx.getSource().getServer(), StringArgumentType.getString(ctx, "name")) ? 1 : 0)))));
	}
}
