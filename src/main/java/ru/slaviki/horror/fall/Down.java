package ru.slaviki.horror.fall;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.crawl.Crawl;

/**
 * Человек сбит с ног: лежит, управление не слушается, потом сам встаёт. Лежит на сервере, поэтому друзья видят его на земле.
 * Причины две: удар Intruder и падение с большой высоты.
 */
public final class Down {
	/** Сколько тиков из общего времени уходит на то, чтобы подняться */
	public static final int RISE = 26;
	/** Падение отсюда и выше сбивает с ног: лишние блоки сверх безопасных трёх */
	private static final float HARD = 5;

	private Down() {
	}

	/** by - кто сбил, -1 - упал сам. Тело by притягивает взгляд. */
	public record Payload(int by, int ticks) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "down"));
		public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Payload::by, ByteBufCodecs.VAR_INT, Payload::ticks, Payload::new);

		@Override
		public Type<Payload> type() {
			return TYPE;
		}
	}

	public static void init() {
		PayloadTypeRegistry.playS2C().register(Payload.TYPE, Payload.CODEC);
	}

	/** ticks - всё время вместе с подъёмом */
	public static void knock(ServerPlayer player, int by, int ticks) {
		player.stopRiding();
		Crawl.set(player, false);
		lie(player, ticks);
		if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
			ServerPlayNetworking.send(player, new Payload(by, ticks));
		}
	}

	public static void lie(Player player, int ticks) {
		((Downed) player).slaviki$setDown(ticks);
	}

	public static boolean lies(Player player) {
		return ((Downed) player).slaviki$down() > RISE;
	}

	/** Приземлился: distance - сколько летел, soft - доля урона, которую оставил блок (сено 0.2, слизь 0) */
	public static void landed(ServerPlayer player, float distance, float soft) {
		if (ru.slaviki.horror.story.zip.Zip.soft(player)) {
			return;     // сошёл с канатного спуска
		}
		float hard = (distance - 3) * soft;
		if (hard >= HARD && player.isAlive() && !player.isInWater()) {
			knock(player, -1, ticks(hard));
		}
	}

	static int ticks(float hard) {
		return RISE + 14 + Math.round(Math.min(hard, 16) * 1.6f);
	}
}
