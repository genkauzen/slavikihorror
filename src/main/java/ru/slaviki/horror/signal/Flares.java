package ru.slaviki.horror.signal;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.intruder.Director;

/** Сигнальная ракета: двадцать секунд красного света над лесом. Рисует и светит клиент, сервер знает только пуск и что на него ответит Intruder. */
public final class Flares {
	/** Взлёт и горение, тики */
	public static final int RISE = 26, BURNS = 20 * 20, LIFE = RISE + BURNS;
	/** До этого расстояния светло как днём в грозу, дальше гаснет к EDGE */
	public static final float BRIGHT = 45, EDGE = 110;
	private static final double HEIGHT = 30, SEEN = 220;

	/** Откуда взлетела */
	public record Lit(Vec3 from) implements CustomPacketPayload {
		public static final Type<Lit> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "flare"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Lit> CODEC = StreamCodec.composite(
				ByteBufCodecs.DOUBLE, l -> l.from.x, ByteBufCodecs.DOUBLE, l -> l.from.y, ByteBufCodecs.DOUBLE, l -> l.from.z, (x, y, z) -> new Lit(new Vec3(x, y, z)));

		@Override
		public Type<Lit> type() {
			return TYPE;
		}
	}

	private Flares() {
	}

	static void init() {
		PayloadTypeRegistry.playS2C().register(Lit.TYPE, Lit.CODEC);
	}

	public static void launch(ServerLevel level, Vec3 from, ServerPlayer by) {
		level.playSound(null, from.x, from.y, from.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 4, .7f);
		for (ServerPlayer player : level.players()) {
			if (player.position().closerThan(from, SEEN) && ServerPlayNetworking.canSend(player, Lit.TYPE)) {
				ServerPlayNetworking.send(player, new Lit(from));
			}
		}
		Director director = Director.of(level.getServer());
		if (director != null && level == level.getServer().overworld()) {
			director.flare(from, by);
		}
	}

	/** Где огонь через age тиков после пуска: быстро вверх, потом медленно оседает под куполом, и его сносит */
	public static Vec3 at(Vec3 from, float age) {
		float up = Mth.clamp(age / RISE, 0, 1), hang = Math.max(0, age - RISE);
		return from.add(Mth.sin(hang * .021f) * 1.6 + hang * .012, HEIGHT * (1 - (1 - up) * (1 - up)) - hang * .035, Mth.cos(hang * .017f) * 1.6 - 1.6);
	}

	/** Сила огня 0..1 */
	public static float glow(float age) {
		float on = Mth.clamp((age - RISE * .6f) / 14, 0, 1), off = Mth.clamp((LIFE - age) / 50, 0, 1);
		return on * off * (.90f + .10f * Mth.sin(age * 1.7f) * Mth.sin(age * .53f));
	}

	/** Сколько от неё света на таком расстоянии */
	public static float reach(double distance) {
		float x = Mth.clamp((float) ((EDGE - distance) / (EDGE - BRIGHT)), 0, 1);
		return x * x * (3 - 2 * x);
	}
}
