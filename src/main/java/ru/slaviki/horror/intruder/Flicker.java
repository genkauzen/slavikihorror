package ru.slaviki.horror.intruder;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.night.Night;

/**
 * Фонарики рядом мерцают, пока он нападает. Узор считается из времени мира, поэтому у всех вокруг лампа гаснет в один и тот же миг.
 * Очень редко мерцают и сами: верить этому знаку до конца нельзя.
 */
public record Flicker(int ticks) implements CustomPacketPayload {
	public static final Type<Flicker> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "flicker"));
	public static final StreamCodec<ByteBuf, Flicker> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Flicker::ticks, Flicker::new);
	private static final double NEAR = 26, SHARED = 20;
	private static final int BEAT = 10;
	/** Ложное мерцание: в среднем раз в сорок минут ночи с включённым фонариком */
	private static final int RARE = 20 * 60 * 40 / BEAT;

	static void init() {
		PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
	}

	/** Раз в тик от режиссёра */
	static void tick(ServerLevel level, Intruder body, Act act) {
		if (level.getGameTime() % BEAT != 0) {
			return;
		}
		if (body != null && act != null && act.strikes()) {
			around(level, body.position(), NEAR, BEAT + 6);
		} else if (Night.daylight(level.getDayTime()) < .25f && level.random.nextInt(RARE) == 0) {
			var lit = level.players().stream().filter(Flicker::lit).toList();
			if (!lit.isEmpty()) {
				around(level, lit.get(level.random.nextInt(lit.size())).position(), SHARED, 22 + level.random.nextInt(30));
			}
		}
	}

	static boolean lit(ServerPlayer player) {
		return Flashlight.on(player.getMainHandItem()) || Flashlight.on(player.getOffhandItem());
	}

	static void around(ServerLevel level, Vec3 at, double radius, int ticks) {
		for (ServerPlayer player : level.players()) {
			// тот, кто смотрит издалека, тоже должен видеть, что лампы у них мигают
			if (player.position().distanceTo(at) < radius + 40 && ServerPlayNetworking.canSend(player, TYPE)) {
				ServerPlayNetworking.send(player, new Flicker(ticks));
			}
		}
	}

	/** Яркость лампы в этот тик, 0..1: долгие провалы и короткие вспышки, а не ровное мигание */
	public static float power(long time) {
		int slow = hash(time / 7), fast = hash(time / 2 + 9001);
		if (slow % 4 == 0) {
			return fast % 5 == 0 ? .5f : 0;
		}
		return fast % 3 == 0 ? .12f : .55f + (fast % 40) / 90f;
	}

	private static int hash(long value) {
		return (int) (Mth.murmurHash3Mixer((int) value * 31 + 7) & 0x7FFFFFFF);
	}

	@Override
	public Type<Flicker> type() {
		return TYPE;
	}
}
