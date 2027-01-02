package ru.slaviki.horror.night;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import ru.slaviki.horror.SlavikiHorror;

/**
 * Холод без шкалы и без забот: в метель и в воде на краях экрана растёт иней. Совсем замёрз - дрожишь, и Intruder слышит тебя дальше.
 * Не ранит, не тормозит, кормить нечем: у любого огня проходит за секунды, под крышей за полминуты.
 */
public final class Cold {
	/** С этого места дрожит */
	public static final float SHIVER = .7f;
	/** Во сколько раз дальше слышно дрожащего */
	private static final double LOUD = 1.3;
	/** Тихим морозом до дрожи не доводит: только иней по углам */
	private static final float MILD = .45f;
	/** Свет блока, у которого греются: факел через три блока, костёр через четыре */
	private static final int FIRE = 11;

	private static final Map<UUID, Float> ALL = new HashMap<>();
	private static final Map<UUID, Long> TOLD = new HashMap<>();
	/** До какого тика греет чай */
	private static final Map<UUID, Long> TEA = new HashMap<>();
	private static final int WARMS = 20 * 60 * 3;

	/** Иней на экране, 0..1. Приходит только своему игроку и только когда изменился. */
	public record Rime(float cold) implements CustomPacketPayload {
		public static final Type<Rime> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "rime"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Rime> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Rime::cold, Rime::new);

		@Override
		public Type<Rime> type() {
			return TYPE;
		}
	}

	private Cold() {
	}

	public static void init() {
		PayloadTypeRegistry.playS2C().register(Rime.TYPE, Rime.CODEC);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ALL.clear();
			TOLD.clear();
			TEA.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ALL.remove(handler.player.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 7) {
				tick(server);
			}
		});
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ru.slaviki.horror.park.Atlas.on() && player.level().dimension() == Level.OVERWORLD) {
				if (ALL.remove(player.getUUID()) != null) set(player, 0);
				continue;
			}
			float was = of(player);
			boolean feels = player.isAlive() && !player.isCreative() && !player.isSpectator();
			float now = feels ? step(was, player.level(), BlockPos.containing(player.getEyePosition()), player.isInWater()) : 0;
			if (now > was && player.level().getGameTime() < TEA.getOrDefault(player.getUUID(), Long.MIN_VALUE)) {
				now = Math.max(0, was - 1 / 20f);      // чай внутри: мороз не берёт
			}
			if (now == was) {
				continue;
			}
			set(player, now);
			long day = Night.day(player.serverLevel().getDayTime());
			// одна строка за вечер: дальше человек узнаёт дрожь по инею
			if (was < SHIVER && now >= SHIVER && !Long.valueOf(day).equals(TOLD.put(player.getUUID(), day))) {
				player.displayClientMessage(Component.translatable("hud.slavikihorror.cold").withStyle(ChatFormatting.GRAY), true);
			}
		}
	}

	/** Выпил горячего: иней сходит сразу, и три минуты не мёрзнет */
	public static void warm(ServerPlayer player) {
		TEA.put(player.getUUID(), player.level().getGameTime() + WARMS);
		set(player, 0);
		if (ru.slaviki.horror.park.Atlas.on() && player.level().dimension() == Level.OVERWORLD) ru.slaviki.horror.frost.Frosts.warm(player);
	}

	/** Для тика, тестов и съёмки */
	public static void set(ServerPlayer player, float cold) {
		if (cold <= 0) {
			ALL.remove(player.getUUID());
		} else {
			ALL.put(player.getUUID(), cold);
		}
		if (ServerPlayNetworking.canSend(player, Rime.TYPE)) {
			ServerPlayNetworking.send(player, new Rime(cold));
		}
	}

	public static float of(Player player) {
		if (player instanceof ServerPlayer server && ru.slaviki.horror.park.Atlas.on() && player.level().dimension() == Level.OVERWORLD) {
			return Math.min(1f, ru.slaviki.horror.frost.Frosts.cold(server) / 120f);
		}
		return ALL.getOrDefault(player.getUUID(), 0f);
	}

	public static double loud(Player player) {
		return of(player) >= SHIVER ? LOUD : 1;
	}

	/** Холод через секунду. head - где голова: по ней видно небо, свет и погоду. */
	public static float step(float cold, Level level, BlockPos head, boolean wet) {
		if (level.getBrightness(LightLayer.BLOCK, head) >= FIRE || ru.slaviki.horror.gear.HeaterBlock.warms(level, head)) {
			return Math.max(0, cold - 1 / 8f);
		}
		if (!bitter(level, head)) {
			return Math.max(0, cold - 1 / 15f);
		}
		if (wet) {
			return Math.min(1, cold + 1 / 20f);
		}
		if (!level.canSeeSky(head)) {
			return Math.max(0, cold - 1 / 30f);
		}
		if (Storm.force(level, 1) > .5f) {
			return Math.min(1, cold + 1 / 110f);
		}
		// снег или ясная ночь: иней доползает до углов и встаёт, лишнее медленно отпускает
		if (level.isRaining() || Night.daylight(level.getDayTime()) < .5f) {
			return cold > MILD ? Math.max(MILD, cold - 1 / 60f) : Math.min(MILD, cold + 1 / 300f);
		}
		return Math.max(0, cold - 1 / 60f);
	}

	/** Мороз ли здесь: холодный биом или зима */
	public static boolean bitter(Level level, BlockPos at) {
		return level.dimensionType().natural() && (Winter.now() >= .5f || level.getBiome(at).value().coldEnoughToSnow(at));
	}

	/** Сколько инея на краях при таком холоде: первые минуты не видно ничего */
	public static float rime(float cold) {
		return Mth.clamp((cold - .15f) / .85f, 0, 1);
	}
}
