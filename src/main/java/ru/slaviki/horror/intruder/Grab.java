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
 * eats - после крика не отпустит, а съест: на тике SWALLOW от крика пасть накрывает целиком.
 */
public record Grab(int entity, int ticks, int quiet, boolean eats) implements CustomPacketPayload {
	public static final Type<Grab> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "grab"));
	public static final StreamCodec<ByteBuf, Grab> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Grab::entity, ByteBufCodecs.VAR_INT, Grab::ticks, ByteBufCodecs.VAR_INT, Grab::quiet, ByteBufCodecs.BOOL, Grab::eats, Grab::new);
	public static final int SWALLOW = 24, EATEN = 36;

	static void init() {
		PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
	}

	static void send(ServerPlayer player, Intruder by, int ticks, int quiet) {
		send(player, by, ticks, quiet, false);
	}

	static void send(ServerPlayer player, Intruder by, int ticks, int quiet, boolean eats) {
		if (ServerPlayNetworking.canSend(player, TYPE)) {
			ServerPlayNetworking.send(player, new Grab(by.getId(), ticks, quiet, eats));
		}
	}

	@Override
	public Type<Grab> type() {
		return TYPE;
	}
}
