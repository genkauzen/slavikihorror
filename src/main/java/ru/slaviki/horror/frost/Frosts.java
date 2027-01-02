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
import net.minecraft.resources.ResourceLocation;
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
	private static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(FrostInit.ID, "frost"));
	private static final AttributeModifier SLOW = new AttributeModifier(ResourceLocation.fromNamespaceAndPath(FrostInit.ID, "shiver"), -.1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	private final Map<UUID, Exposure> cold = new HashMap<>();
	private final Map<UUID, Pulse> sent = new HashMap<>();
	private final Map<UUID, Climate.Snapshot> climates = new HashMap<>();
	private long first = Long.MIN_VALUE, order = Long.MIN_VALUE, day = Long.MIN_VALUE;
	private long forcedDay = Long.MIN_VALUE, blizzardNext = Long.MIN_VALUE, blizzardUntil = Long.MIN_VALUE;
	private int forcedKind = -1;
	final CompoundTag readers = new CompoundTag();
	String topic = "";
	private static volatile boolean clientPeak;

	public record Pulse(int phase, float seconds, boolean unread, boolean warning, boolean underdressed, boolean slow) implements CustomPacketPayload {
		public static final Type<Pulse> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(FrostInit.ID, "pulse"));
		static final StreamCodec<ByteBuf, Pulse> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pulse::phase,
				ByteBufCodecs.FLOAT, Pulse::seconds, ByteBufCodecs.BOOL, Pulse::unread, ByteBufCodecs.BOOL, Pulse::warning,
				ByteBufCodecs.BOOL, Pulse::underdressed, ByteBufCodecs.BOOL, Pulse::slow, Pulse::new);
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
		PayloadTypeRegistry.playS2C().register(Climate.Snapshot.TYPE, Climate.Snapshot.CODEC);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				Frosts data = of(player.serverLevel().getServer());
				if (data.cold.remove(player.getUUID()) != null) data.setDirty();
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Frosts data = of(server);
			data.sent.remove(handler.player.getUUID());
			data.climates.remove(handler.player.getUUID());
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			Frosts data = of(server);
			if (Atlas.on() && handler.player.level().dimension() == Level.OVERWORLD) data.sendClimate(server.overworld(), handler.player);
		});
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
		Frosts data = of(server);
		data.order = Long.MIN_VALUE;
		data.forcedKind = -1;
		data.forcedDay = Long.MIN_VALUE;
		data.blizzardUntil = Long.MIN_VALUE;
		data.setDirty();
		ServerLevel overworld = server.overworld();
		ru.slaviki.horror.night.Storm.sync(overworld);
		if (Atlas.on()) {
			for (ServerPlayer player : overworld.players()) data.sendClimate(overworld, player);
		}
	}

	public static void force(ServerLevel level, Climate.Kind kind) {
		Frosts data = of(level.getServer());
		long time = level.getDayTime();
		data.forcedDay = Night.day(time);
		data.forcedKind = kind.ordinal();
		data.order = kind == Climate.Kind.DEADLY ? data.forcedDay : Long.MIN_VALUE;
		if (kind == Climate.Kind.STORM) {
			data.blizzardUntil = time + 20L * 60 * 5;
			data.blizzardNext = Long.MIN_VALUE;
		} else {
			data.blizzardUntil = Long.MIN_VALUE;
			data.blizzardNext = time + blizzardInterval(level.getSeed() ^ 0x4f1bbcdcL, time);
		}
		data.setDirty();
		ru.slaviki.horror.night.Storm.sync(level);
		if (Atlas.on()) {
			for (ServerPlayer player : level.players()) data.sendClimate(level, player);
		}
	}

	static Climate.Kind forced(ServerLevel level, long onDay) {
		Frosts data = of(level.getServer());
		return data.forcedDay == onDay && data.forcedKind >= 0 && data.forcedKind < Climate.Kind.values().length
				? Climate.Kind.values()[data.forcedKind] : null;
	}

	public static long first(ServerLevel level) {
		Frosts data = of(level.getServer());
		return data.first == Long.MIN_VALUE ? Night.day(level.getDayTime()) : data.first;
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

	static boolean scheduled(ServerLevel level, long target) {
		Climate.Kind forced = forced(level, target);
		if (forced != null) return forced == Climate.Kind.DEADLY;
		Frosts data = of(level.getServer());
		return Exposure.scheduled(level.getSeed(), data.first == Long.MIN_VALUE ? Night.day(level.getDayTime()) : data.first, target, data.order);
	}

	public static boolean blizzard(ServerLevel level) {
		if (!Atlas.on()) return false;
		Frosts data = of(level.getServer());
		long time = level.getDayTime();
		// защита от отката /time set назад
		if (data.blizzardUntil != Long.MIN_VALUE && data.blizzardUntil - time > 20L * 60 * 7) {
			data.blizzardUntil = Long.MIN_VALUE;
			data.setDirty();
		}
		if (data.blizzardNext != Long.MIN_VALUE && data.blizzardNext - time > 24000L * 6) {
			data.blizzardNext = time + blizzardInterval(level.getSeed(), time);
			data.setDirty();
		}
		if (data.blizzardNext == Long.MIN_VALUE && data.blizzardUntil == Long.MIN_VALUE) {
			data.blizzardNext = time + blizzardInterval(level.getSeed(), time);
			data.setDirty();
		}
		if (data.blizzardUntil != Long.MIN_VALUE && time >= data.blizzardUntil) {
			data.blizzardUntil = Long.MIN_VALUE;
			data.blizzardNext = time + blizzardInterval(level.getSeed() ^ 0x4f1bbcdcL, time);
			if (data.forcedKind == Climate.Kind.STORM.ordinal()) {
				data.forcedKind = -1;
				data.forcedDay = Long.MIN_VALUE;
			}
			data.setDirty();
		}
		if (data.blizzardUntil == Long.MIN_VALUE && time >= data.blizzardNext) {
			data.blizzardUntil = time + blizzardDuration(level.getSeed() ^ 0x91e10da5L, time);
			data.blizzardNext = Long.MIN_VALUE;
			data.setDirty();
		}
		return data.blizzardUntil > time;
	}

	static long blizzardInterval(long seed, long time) {
		return 24000L * 3 + new java.util.SplittableRandom(seed ^ time).nextLong(24000L * 2 + 1);
	}

	static long blizzardDuration(long seed, long time) {
		return 20L * 60 * 4 + new java.util.SplittableRandom(seed ^ time).nextLong(20L * 60 * 2 + 1);
	}

	static boolean warning(ServerLevel level) {
		if (!Atlas.on() || level.dimension() != Level.OVERWORLD) return false;
		Phase now = of(level.getServer()).phase(level);
		return now != Phase.CLEAR && now != Phase.DAWN;
	}

	private Phase phase(ServerLevel level) {
		long time = level.getDayTime();
		long today = Night.day(time);
		if (forced(level, today) == Climate.Kind.DEADLY) return Phase.PEAK;
		return Exposure.phase(scheduled(level, today), Math.floorMod(time, 24000));
	}

	private void tick(MinecraftServer server) {
		boolean active = Atlas.on();
		if (!active && sent.isEmpty() && cold.isEmpty() && climates.isEmpty()) return;
		ServerLevel world = server.overworld();
		if (active) begin(world);
		else if (!cold.isEmpty()) {
			cold.clear();
			setDirty();
		}
		Phase phase = active ? phase(world) : Phase.CLEAR;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (active && player.level().dimension() == Level.OVERWORLD) sendClimate(world, player);
			else climates.remove(player.getUUID());
			update(player, active, phase);
		}
	}

	private void sendClimate(ServerLevel level, ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Climate.Snapshot.TYPE)) return;
		Climate.Snapshot snapshot = Climate.snapshot(level);
		Climate.Snapshot old = climates.put(player.getUUID(), snapshot);
		if (!snapshot.equals(old)) ServerPlayNetworking.send(player, snapshot);
	}

	void begin(ServerLevel world) {
		long today = Night.day(world.getDayTime());
		if (first == Long.MIN_VALUE) {
			first = today;
			setDirty();
		}
		if (today != day) {
			day = today;
			readers.getAllKeys().clear();
			topic = "";
			setDirty();
		}
	}

	boolean advance(UUID id, boolean deadly, float warmth, float needed, boolean sheltered, boolean slowDay) {
		return advance(id, deadly, warmth, needed, sheltered, slowDay ? .5f : 1f);
	}

	boolean advance(UUID id, boolean deadly, float warmth, float needed, boolean sheltered, float rate) {
		if ((sheltered || warmth >= needed) && !cold.containsKey(id)) return false;
		Exposure body = cold.computeIfAbsent(id, key -> new Exposure());
		double wasSeconds = body.seconds;
		int wasExposed = body.exposed, wasCritical = body.critical;
		boolean hurt = body.step(deadly, warmth, needed, sheltered, rate);
		if (body.seconds == 0 && body.exposed == 0) cold.remove(id);
		if (wasSeconds != body.seconds || wasExposed != body.exposed || wasCritical != body.critical) setDirty();
		return hurt;
	}

	public static void relieve(ServerPlayer player, float fraction) {
		Frosts data = of(player.serverLevel().getServer());
		data.relieve(player.getUUID(), fraction);
	}

	void relieve(UUID id, float fraction) {
		Exposure body = cold.get(id);
		if (body == null) return;
		body.seconds *= 1 - fraction;
		body.exposed = (int) (body.exposed * (1 - fraction));
		if (body.seconds < .01) body.seconds = 0;
		if (body.seconds == 0 && body.exposed == 0) cold.remove(id);
		setDirty();
	}

	public static void warm(ServerPlayer player) {
		Frosts data = of(player.serverLevel().getServer());
		if (data.cold.remove(player.getUUID()) != null) data.setDirty();
	}

	float seconds(UUID id) {
		Exposure body = cold.get(id);
		return body == null ? 0 : (float) body.seconds;
	}

	static float seconds(UUID id, MinecraftServer server) {
		return of(server).seconds(id);
	}

	public static float cold(ServerPlayer player) {
		return seconds(player.getUUID(), player.serverLevel().getServer());
	}

	static int exposed(UUID id, MinecraftServer server) {
		Exposure body = of(server).cold.get(id);
		return body == null ? 0 : body.exposed;
	}

	private void update(ServerPlayer player, boolean active, Phase phase) {
		UUID id = player.getUUID();
		boolean here = player.level().dimension() == Level.OVERWORLD;
		Phase local = here ? phase : Phase.CLEAR;
		boolean feels = active && here && player.isAlive() && !player.isCreative() && !player.isSpectator();
		boolean hurt = false, underdressed = false;
		if (!feels) {
			if (cold.remove(id) != null) setDirty();
		} else {
			float temperature = Climate.now(player.serverLevel());
			float needed = Climate.need(temperature);
			int warmth = Warmth.of(player);
			boolean sheltered = HeatSources.of(player) > 0;
			underdressed = warmth < needed;
			boolean slowDay = Climate.kind(player.serverLevel()) == Climate.Kind.COLD && Night.daylight(player.serverLevel().getDayTime()) > .5f;
			boolean bitter = Climate.storm(player.level()) || Climate.kind(player.level()).ordinal() >= Climate.Kind.COLD.ordinal();
			float wind = bitter ? HeatSources.wind(player) : 1;
			float hidingCold = ru.slaviki.horror.api.Hiding.cold(player);      // в сугробе втрое холоднее
			hurt = advance(id, local == Phase.PEAK, warmth, needed, sheltered, (slowDay ? .5f : 1f) * hidingCold * wind);
		}
		Exposure body = cold.get(id);
		float seconds = body == null ? 0 : (float) body.seconds;
		boolean slow = body != null && body.exposed >= 180;
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null && slow && !speed.hasModifier(SLOW.id())) speed.addTransientModifier(SLOW);
		if (speed != null && !slow && speed.hasModifier(SLOW.id())) speed.removeModifier(SLOW.id());
		boolean alert = local == Phase.WARNING || local == Phase.DUSK || local == Phase.PEAK;
		Pulse pulse = new Pulse(active && here ? local.ordinal() : -1, seconds, active && !readers.contains(id.toString()), alert, underdressed, slow);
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
		tag.putLong("ForcedDay", forcedDay);
		tag.putInt("ForcedKind", forcedKind);
		tag.putLong("BlizzardNext", blizzardNext);
		tag.putLong("BlizzardUntil", blizzardUntil);
		tag.put("Read", readers.copy());
		tag.putString("Topic", topic);
		CompoundTag bodies = new CompoundTag();
		cold.forEach((id, body) -> {
			CompoundTag entry = new CompoundTag();
			entry.putDouble("Seconds", body.seconds);
			entry.putInt("Exposed", body.exposed);
			entry.putInt("Critical", body.critical);
			bodies.put(id.toString(), entry);
		});
		tag.put("Cold", bodies);
		return tag;
	}

	static Frosts load(CompoundTag tag, HolderLookup.Provider registries) {
		Frosts data = new Frosts();
		data.first = tag.contains("First") ? tag.getLong("First") : Long.MIN_VALUE;
		data.order = tag.contains("Order") ? tag.getLong("Order") : Long.MIN_VALUE;
		data.day = tag.contains("Day") ? tag.getLong("Day") : Long.MIN_VALUE;
		data.forcedDay = tag.contains("ForcedDay") ? tag.getLong("ForcedDay") : Long.MIN_VALUE;
		data.forcedKind = tag.contains("ForcedKind") ? tag.getInt("ForcedKind") : -1;
		data.blizzardNext = tag.contains("BlizzardNext") ? tag.getLong("BlizzardNext") : Long.MIN_VALUE;
		data.blizzardUntil = tag.contains("BlizzardUntil") ? tag.getLong("BlizzardUntil") : Long.MIN_VALUE;
		data.readers.merge(tag.getCompound("Read"));
		data.topic = tag.getString("Topic");
		CompoundTag bodies = tag.getCompound("Cold");
		for (String id : bodies.getAllKeys()) {
			Exposure body = new Exposure();
			body.seconds = bodies.getCompound(id).getDouble("Seconds");
			body.exposed = bodies.getCompound(id).getInt("Exposed");
			body.critical = bodies.getCompound(id).getInt("Critical");
			data.cold.put(UUID.fromString(id), body);
		}
		return data;
	}
}
