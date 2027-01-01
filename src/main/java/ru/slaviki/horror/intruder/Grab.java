package ru.slaviki.horror.intruder;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.SlavikiHorror;

/**
 * Сервер говорит клиенту: тебя схватили, взгляд прикован к нему. Минус quiet - через сколько тиков ударит криком.
 * end - как он убьёт, NONE - отпустит: тогда это только лицо и крик.
 */
public record Grab(int entity, int ticks, int quiet, byte end) implements CustomPacketPayload {
	public static final Type<Grab> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "grab"));
	public static final StreamCodec<ByteBuf, Grab> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Grab::entity, ByteBufCodecs.VAR_INT, Grab::ticks, ByteBufCodecs.VAR_INT, Grab::quiet, ByteBufCodecs.BYTE, Grab::end, Grab::new);
	public static final byte NONE = -1;

	/** null - отпустит */
	public End how() {
		return end < 0 || end >= End.values().length ? null : End.values()[end];
	}

	static void init() {
		PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
	}

	static void send(ServerPlayer player, Intruder by, int ticks, int quiet) {
		send(player, by, ticks, quiet, null);
	}

	static void send(ServerPlayer player, Intruder by, int ticks, int quiet, End end) {
		if (ServerPlayNetworking.canSend(player, TYPE)) {
			ServerPlayNetworking.send(player, new Grab(by.getId(), ticks, quiet, end == null ? NONE : (byte) end.ordinal()));
		}
	}

	@Override
	public Type<Grab> type() {
		return TYPE;
	}
}
