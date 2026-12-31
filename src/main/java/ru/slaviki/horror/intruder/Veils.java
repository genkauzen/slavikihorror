package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import ru.slaviki.horror.SlavikiHorror;

/** Личные видения: то, что показано одному человеку, а друзья рядом видят как есть. Хранит сервер, гаснут по сроку сами. */
public final class Veils {
	/** Дольше минуты не живёт ни одно: длинные продлевают заново */
	public static final int LONGEST = 20 * 60;

	public enum Kind {
		/** Снять всё */
		CLEAR,
		/** Человека не узнают: чуть бледен и без значка голоса. Имён над головами нет ни у кого */
		NAMELESS,
		/** Лицо бледнее, чем у живого */
		PALE,
		/** Это существо выглядит как другой игрок */
		MASK,
		/** Личина этого существа прозрачна: видно, кто под ней */
		TRUE,
		/** Порыв снега в глаза */
		SNOW,
		/** Его сейчас обвиняют: над головой красный вопрос */
		ACCUSED,
		/** Необычный зомби в объективе камеры: опущенные руки, тёплый след на ПНВ, взгляд в линзу */
		UNCANNY
	}

	/** who нужен только для MASK. ticks 0 - снять это видение. */
	public record Payload(Kind kind, int entity, int ticks, Optional<UUID> who) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "veil"));
		public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT.map(i -> Kind.values()[Math.floorMod(i, Kind.values().length)], Kind::ordinal), Payload::kind,
				ByteBufCodecs.VAR_INT, Payload::entity, ByteBufCodecs.VAR_INT, Payload::ticks, ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Payload::who, Payload::new);

		@Override
		public Type<Payload> type() {
			return TYPE;
		}
	}

	public record Veil(Kind kind, int entity, UUID who, long until) {
	}

	private static final Map<UUID, List<Veil>> ALL = new HashMap<>();

	private Veils() {
	}

	static void init() {
		PayloadTypeRegistry.playS2C().register(Payload.TYPE, Payload.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> clear(handler.player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ALL.remove(handler.player.getUUID());
			Habits.left(handler.player.getUUID());
		});
		ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> clear(player));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				clear(player);
			}
		});
	}

	public static void show(ServerPlayer to, Kind kind, Entity about, int ticks) {
		show(to, kind, about == null ? -1 : about.getId(), null, ticks);
	}

	/** Для этого человека about выглядит как who */
	public static void mask(ServerPlayer to, Entity about, UUID who, int ticks) {
		show(to, Kind.MASK, about.getId(), who, ticks);
	}

	/** Отметить существо как «не то» для всех игроков рядом или смотрящих в камеру неподалёку */
	public static void uncanny(net.minecraft.server.level.ServerLevel level, Entity entity, int ticks) {
		double rangeSqr = 64 * 64;
		for (ServerPlayer player : level.players()) {
			net.minecraft.core.BlockPos cam = ru.slaviki.horror.gear.Watch.camera(player);
			if (player.distanceToSqr(entity) <= rangeSqr || cam != null && cam.distToCenterSqr(entity.position()) <= rangeSqr) {
				show(player, Kind.UNCANNY, entity, ticks);
			}
		}
	}

	private static void show(ServerPlayer to, Kind kind, int entity, UUID who, int ticks) {
		int length = Math.clamp(ticks, 0, LONGEST);
		List<Veil> veils = ALL.computeIfAbsent(to.getUUID(), id -> new ArrayList<>());
		long now = to.serverLevel().getGameTime();
		veils.removeIf(v -> v.until <= now || v.kind == kind && v.entity == entity);
		if (length > 0) {
			veils.add(new Veil(kind, entity, who, now + length));
		}
		send(to, new Payload(kind, entity, length, Optional.ofNullable(who)));
	}

	public static void lift(ServerPlayer from, Kind kind, Entity about) {
		if (has(from, kind, about)) {
			show(from, kind, about, 0);
		}
	}

	public static boolean has(ServerPlayer player, Kind kind, Entity about) {
		long now = player.serverLevel().getGameTime();
		return ALL.getOrDefault(player.getUUID(), List.of()).stream().anyMatch(v -> v.kind == kind && v.entity == (about == null ? -1 : about.getId()) && v.until > now);
	}

	/** Сколько видений у человека прямо сейчас */
	public static int count(ServerPlayer player) {
		long now = player.serverLevel().getGameTime();
		return (int) ALL.getOrDefault(player.getUUID(), List.of()).stream().filter(v -> v.until > now).count();
	}

	public static void clear(ServerPlayer player) {
		ALL.remove(player.getUUID());
		send(player, new Payload(Kind.CLEAR, -1, 0, Optional.empty()));
	}

	/** Сцена кончилась: про это существо никому ничего больше не мерещится */
	public static void forget(net.minecraft.server.level.ServerLevel level, Entity about) {
		for (ServerPlayer player : level.players()) {
			for (Veil veil : List.copyOf(ALL.getOrDefault(player.getUUID(), List.of()))) {
				if (veil.entity == about.getId()) {
					show(player, veil.kind, veil.entity, veil.who, 0);
				}
			}
		}
	}

	static void reset() {
		ALL.clear();
	}

	private static void send(ServerPlayer player, Payload payload) {
		if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
			ServerPlayNetworking.send(player, payload);
		}
	}
}
