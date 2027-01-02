package ru.slaviki.horror.frost;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.frost.Exposure.Phase;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.story.StoryInit;

public final class Frosts extends SavedData {
	private static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, FrostInit.id("frost"));
	private static final AttributeModifier SLOW = new AttributeModifier(FrostInit.id("shiver"), -.2, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private final Map<UUID, Exposure> cold = new HashMap<>();
	private final Map<UUID, Pulse> sent = new HashMap<>();
	private long first = Long.MIN_VALUE, order = Long.MIN_VALUE, day = Long.MIN_VALUE;
	final CompoundTag readers = new CompoundTag();
	String topic = "";
	private static volatile boolean clientPeak;

	public record Pulse(int phase, float seconds, boolean unread, boolean warning) implements CustomPacketPayload {
		public static final Type<Pulse> TYPE = new Type<>(FrostInit.id("pulse"));
		static final StreamCodec<ByteBuf, Pulse> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pulse::phase,
				ByteBufCodecs.FLOAT, Pulse::seconds, ByteBufCodecs.BOOL, Pulse::unread, ByteBufCodecs.BOOL, Pulse::warning, Pulse::new);
		public Type<Pulse> type() { return TYPE; }
		public boolean peak() { return phase == Phase.PEAK.ordinal(); }
		public boolean dusk() { return phase == Phase.DUSK.ordinal(); }
		public boolean dawn() { return phase == Phase.DAWN.ordinal(); }
	}

	static Frosts of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Frosts::new, Frosts::load, null), FrostInit.ID);
	}

	static void init() {
		PayloadTypeRegistry.playS2C().register(Pulse.TYPE, Pulse.CODEC);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				Frosts data = of(player.serverLevel().getServer());
				if (data.cold.remove(player.getUUID()) != null) data.setDirty();
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> of(server).sent.remove(handler.player.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 9) of(server).tick(server);
		});
	}

	public static void order(MinecraftServer server, long day) {
		Frosts data = of(server);
		data.order = day;
		data.setDirty();
	}

	public static void cancel(MinecraftServer server) {
		order(server, Long.MIN_VALUE);
	}

	public static void clientPeak(boolean value) {
		clientPeak = value;
	}

	public static boolean frozen(net.minecraft.world.level.BlockAndTintGetter view) {
		return view instanceof Level world ? deadly(world) : clientPeak;
	}

	public static boolean deadly(Level level) {
		if (level.dimension() != Level.OVERWORLD) return false;
		if (level instanceof ServerLevel world) return Atlas.on() && of(world.getServer()).phase(world) == Phase.PEAK;
		return clientPeak;
	}

	boolean scheduled(ServerLevel level, long target) {
		return first != Long.MIN_VALUE && Exposure.scheduled(level.getSeed(), first, target, order);
	}

	private Phase phase(ServerLevel level) {
		long time = level.getDayTime();
		return Exposure.phase(scheduled(level, Night.day(time)), Math.floorMod(time, 24000));
	}

	static boolean warning(ServerLevel level) {
		if (!Atlas.on() || level.dimension() != Level.OVERWORLD) return false;
		Phase now = of(level.getServer()).phase(level);
		return now != Phase.CLEAR && now != Phase.DAWN;
	}

	private void tick(MinecraftServer server) {
		boolean active = Atlas.on();
		if (!active && sent.isEmpty() && cold.isEmpty()) return;
		ServerLevel world = server.overworld();
		if (active) begin(world);
		else if (!cold.isEmpty()) {
			cold.clear();
			setDirty();
		}
		Phase phase = active ? phase(world) : Phase.CLEAR;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			update(player, active, phase);
		}
	}

	void begin(ServerLevel world) {
		long today = Night.day(world.getDayTime());
		if (first == Long.MIN_VALUE) {
			first = today;
			setDirty();
		}
		if (today != day) {
			day = today;
			cold.clear();
			readers.getAllKeys().clear();
			topic = "";
			setDirty();
		}
	}

	boolean advance(UUID id, Phase phase, float heat, float factor) {
		if (heat > 0 && !cold.containsKey(id)) return false;
		Exposure body = cold.computeIfAbsent(id, key -> new Exposure());
		boolean hurt = body.step(phase, heat, factor);
		if (body.seconds == 0) cold.remove(id);
		setDirty();
		return hurt;
	}

	float seconds(UUID id) {
		Exposure body = cold.get(id);
		return body == null ? 0 : (float) body.seconds;
	}

	private void update(ServerPlayer player, boolean active, Phase phase) {
		UUID id = player.getUUID();
		boolean here = player.level().dimension() == Level.OVERWORLD;
		Phase local = here ? phase : Phase.CLEAR;
		boolean feels = active && player.isAlive() && !player.isCreative() && !player.isSpectator();
		boolean hurt = false;
		if (!feels) {
			if (cold.remove(id) != null) setDirty();
		} else if (local == Phase.PEAK) {
			hurt = advance(id, local, HeatSources.of(player), Insulation.of(player));
		} else if (cold.containsKey(id)) {
			advance(id, local, 0, 1);
		}
		float seconds = seconds(id);
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (seconds >= 60 && !speed.hasModifier(SLOW.id())) speed.addTransientModifier(SLOW);
		if (seconds < 60 && speed.hasModifier(SLOW.id())) speed.removeModifier(SLOW.id());
		boolean alert = phase == Phase.WARNING || phase == Phase.DUSK || phase == Phase.PEAK;
		Pulse pulse = new Pulse(active ? local.ordinal() : -1, seconds, active && !readers.contains(id.toString()), alert);
		Pulse old = active ? sent.put(id, pulse) : sent.remove(id);
		if (!pulse.equals(old) && ServerPlayNetworking.canSend(player, Pulse.TYPE)) ServerPlayNetworking.send(player, pulse);
		if (alert && (old == null || !old.warning())) {
			player.sendSystemMessage(Component.translatable("frost.radio"));
			player.playNotifySound(StoryInit.RADIO_KEY, SoundSource.PLAYERS, .7f, 1);
			player.playNotifySound(FrostInit.SIREN, SoundSource.WEATHER, .55f, 1.35f);
		}
		if (hurt) player.hurt(player.damageSources().source(DAMAGE), 4);
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putLong("First", first);
		tag.putLong("Order", order);
		tag.putLong("Day", day);
		tag.put("Read", readers.copy());
		tag.putString("Topic", topic);
		CompoundTag bodies = new CompoundTag();
		cold.forEach((id, body) -> {
			CompoundTag entry = new CompoundTag();
			entry.putDouble("Seconds", body.seconds);
			entry.putInt("Critical", body.critical);
			bodies.put(id.toString(), entry);
		});
		tag.put("Cold", bodies);
		return tag;
	}

	static Frosts load(CompoundTag tag, HolderLookup.Provider registries) {
		Frosts data = new Frosts();
		data.first = tag.getLong("First");
		data.order = tag.getLong("Order");
		data.day = tag.getLong("Day");
		data.readers.merge(tag.getCompound("Read"));
		data.topic = tag.getString("Topic");
		CompoundTag bodies = tag.getCompound("Cold");
		for (String id : bodies.getAllKeys()) {
			Exposure body = new Exposure();
			body.seconds = bodies.getCompound(id).getDouble("Seconds");
			body.critical = bodies.getCompound(id).getInt("Critical");
			data.cold.put(UUID.fromString(id), body);
		}
		return data;
	}
}
