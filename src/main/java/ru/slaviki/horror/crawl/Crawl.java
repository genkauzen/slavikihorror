package ru.slaviki.horror.crawl;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import ru.slaviki.horror.SlavikiHorror;

/** Ползание лёжа, пока держишь C: высота 0.6 блока, скорость приседа, без шума шагов */
public final class Crawl {
	private Crawl() {
	}

	public record Payload(boolean crawl) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "crawl"));
		public static final StreamCodec<ByteBuf, Payload> CODEC = ByteBufCodecs.BOOL.map(Payload::new, Payload::crawl);

		@Override
		public Type<Payload> type() {
			return TYPE;
		}
	}

	public static void init() {
		PayloadTypeRegistry.playC2S().register(Payload.TYPE, Payload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Payload.TYPE, (payload, context) -> set(context.player(), payload.crawl()));
	}

	public static void set(Player player, boolean crawl) {
		((Crawler) player).slaviki$setWantsCrawl(crawl);
		if (crawl) {
			player.setSprinting(false);
		}
	}

	public static boolean wants(Player player) {
		return ((Crawler) player).slaviki$wantsCrawl();
	}

	public static boolean allowed(Player player) {
		return player.isAlive() && !player.isSpectator() && !player.getAbilities().flying && !player.isPassenger()
				&& !player.isSleeping() && !player.isFallFlying() && !player.isAutoSpinAttack()
				&& !player.isInWater() && !player.isInLava() && !player.onClimbable();
	}
}
