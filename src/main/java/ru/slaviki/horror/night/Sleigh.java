package ru.slaviki.horror.night;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.intruder.Director;

/**
 * Упряжка на фоне луны. Редкой ясной ночью её тень и бубенцы видят и слышат все сразу. Прозвенела до конца - ночь будет тихой.
 * Звон поплыл и оборвался - этой ночью он придёт. Ночь и исход считаются из зерна мира, хранить нечего.
 */
public final class Sleigh {
	/** Весь пролёт и миг, когда упряжка на луне, тики */
	public static final int LASTS = 480, MOON = LASTS / 2;
	private static final float CHANCE = 1 / 6f, BROKEN = .4f;
	/** Раньше этого дня не прилетает: сначала люди должны привыкнуть к обычному небу */
	private static final int FIRST = 3;
	public static final SoundEvent BELLS = Registry.register(BuiltInRegistries.SOUND_EVENT, id(), SoundEvent.createVariableRangeEvent(id()));

	/** at - тик от начала дня */
	public record Flight(int at, boolean broken, boolean back) {
	}

	public record Payload(boolean broken, boolean back) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(id());
		public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Payload::broken, ByteBufCodecs.BOOL, Payload::back, Payload::new);

		@Override
		public Type<Payload> type() {
			return TYPE;
		}
	}

	private static long flown = -1;
	private static int left;
	private static boolean broken;

	private Sleigh() {
	}

	private static ResourceLocation id() {
		return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "sleigh");
	}

	public static void init() {
		PayloadTypeRegistry.playS2C().register(Payload.TYPE, Payload.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			flown = -1;
			left = 0;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> tick(server.overworld()));
	}

	/** null - этой ночью неба никто не пересекает. day считается с нуля, как в Storm. */
	public static Flight flight(long seed, long day) {
		RandomSource random = RandomSource.create(seed * 17 + day * 0x632BE59BD9B4E019L);
		random.nextInt();
		// вечером луна ещё над лесом, а не в зените: её видно, не задирая головы
		Flight flight = new Flight(14000 + random.nextInt(1300), random.nextFloat() < BROKEN, random.nextBoolean());
		boolean feast = day == 23 || day == 30;      // 24 и 31 декабря
		if (day < FIRST - 1 || !feast && random.nextFloat() >= CHANCE) {
			return null;
		}
		// новолуние: не на чем показать тень. Непогода: не видно неба
		boolean moonless = Math.floorMod(day, 8L) == 4;
		return moonless || Storm.at(seed, day * 24000 + flight.at) != Storm.Sky.CLEAR || Storm.at(seed, day * 24000 + flight.at + LASTS) != Storm.Sky.CLEAR ? null : flight;
	}

	private static void tick(ServerLevel level) {
		if (left > 0) {
			if (--left == 0) {
				settle(level);
			}
			return;
		}
		if (level.getGameTime() % 20 != 7) {
			return;
		}
		long day = Math.floorDiv(level.getDayTime(), 24000L);
		Flight flight = day == flown ? null : flight(level.getSeed(), day);
		long t = level.getDayTime() - day * 24000;
		if (flight != null && t >= flight.at && t < flight.at + 600 && !level.isRaining() && !level.players().isEmpty()) {
			flown = day;
			launch(level, flight.broken, flight.back);
		}
	}

	public static void launch(ServerLevel level, boolean bad, boolean back) {
		broken = bad;
		left = LASTS;
		for (ServerPlayer player : level.players()) {
			if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
				ServerPlayNetworking.send(player, new Payload(bad, back));
			}
		}
	}

	private static void settle(ServerLevel level) {
		Director director = Director.of(level.getServer());
		if (director != null) {
			director.sleigh(broken);
		}
	}
}
