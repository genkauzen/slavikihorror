package ru.slaviki.horror.home;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.hide.HideInit;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.voice.Radios;

/**
 * Шкала шума любого укрытия. Показывает не человека, а место: свой шум сквозь стенки укрытия и шум друга, если он в том же
 * укрытии, машине или комнате. Тусклая часть - чем это место может выдать прямо сейчас.
 */
public final class Din {
	/** Чем может зашуметь; порядок знает Overlays */
	public enum Risk { NONE, RADIO, FRIEND_RADIO, LOCKER, STEPS, ENGINE }

	/** Дальше друг уже не в вашем пространстве */
	private static final double NEAR = 8;
	private static final double STEP = 13, RATTLE = 22, TALK = 24;
	private static final Map<UUID, Double> RAW = new HashMap<>();
	private static final Set<UUID> SHOWN = new HashSet<>();

	private record Source(double loud, String friend) {
	}

	private Din() {
	}

	static void init() {
		Noise.listen((level, at, source, loudness) -> add(source, loudness));
		ServerTickEvents.END_SERVER_TICK.register(Din::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RAW.clear();
			SHOWN.clear();
		});
	}

	/** Человек зашумел: на сколько блоков слышно без стенок */
	public static void add(net.minecraft.world.entity.player.Player source, double loudness) {
		if (source instanceof ServerPlayer && loudness > 0) {
			RAW.merge(source.getUUID(), loudness, Math::max);
		}
	}

	public static double raw(net.minecraft.world.entity.player.Player player) {
		return RAW.getOrDefault(player.getUUID(), 0.0);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 2 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Hiding.Spot spot = player.isAlive() && !player.isSpectator() ? Hiding.of(player) : null;
			if (spot != null && !player.isPassenger() && !player.isShiftKeyDown() && player.getKnownMovement().horizontalDistanceSqr() > .001) {
				add(player, STEP);
			}
			if (spot != null && Wardrobes.metered(player)) {
				HomeNet.send(player, measure(player, spot));
				SHOWN.add(player.getUUID());
			} else if (SHOWN.remove(player.getUUID())) {
				HomeNet.send(player, new HomeNet.Meter(-1, 0, 0, 0, ""));
			}
		}
		RAW.replaceAll((id, loud) -> loud * .85);
		RAW.values().removeIf(loud -> loud < .5);
	}

	static HomeNet.Meter measure(ServerPlayer player, Hiding.Spot spot) {
		// ветер глушит, в мороз слышно дальше: ровно как для него самого
		double air = Storm.air(player.level(), player.blockPosition().above()).hearing();
		Source now = new Source(raw(player) * spot.muffle(), "");
		double most = 0;
		Risk risk = Risk.NONE;
		for (ServerPlayer friend : player.serverLevel().players()) {
			double share = friend == player ? spot.muffle() : share(player, spot, friend);
			if (share <= 0) {
				continue;
			}
			if (friend != player && raw(friend) * share > now.loud) {
				now = new Source(raw(friend) * share, friend.getGameProfile().getName());
			}
			if (Radios.belt(friend).stream().anyMatch(Radios::works) && TALK * share > most) {
				most = TALK * share;
				risk = friend == player ? Risk.RADIO : Risk.FRIEND_RADIO;
			}
		}
		if (player.getVehicle() instanceof ru.slaviki.horror.ride.Vehicle car && car.engine()) {
			// мотор слышно снаружи целиком, стенки кабины его не глушат
			if (car.noise() > now.loud) now = new Source(car.noise(), "");
			most = Math.max(most, car.noise());
			risk = Risk.ENGINE;
		} else if (HideInit.pose(player) == HideInit.LOCKER && RATTLE * spot.muffle() > most) {
			most = RATTLE * spot.muffle();
			risk = Risk.LOCKER;
		} else if (HideInit.pose(player) == 0 && !player.isShiftKeyDown() && STEP * spot.muffle() > most) {
			most = STEP * spot.muffle();
			risk = Risk.STEPS;
		}
		// близость Intruder никогда не отправляется в обычной игре (анти-чит)
		float near = FabricLoader.getInstance().isDevelopmentEnvironment() ? (float) danger(player) : 0;
		return new HomeNet.Meter((float) (now.loud * air), (float) (most * air), near, risk.ordinal(), now.friend);
	}

	/** Какая доля шума друга выдаёт ваше место: 0 - он не с вами */
	static double share(ServerPlayer player, Hiding.Spot spot, ServerPlayer friend) {
		if (!friend.isAlive() || friend.isSpectator() || friend.level() != player.level()) {
			return 0;
		}
		Hiding.Spot his = Hiding.of(friend);
		if (his != null && his.block().equals(spot.block()) || player.getVehicle() != null && player.getVehicle() == friend.getVehicle()) {
			return spot.muffle();
		}
		double distance = friend.position().distanceTo(player.position());
		if (distance > NEAR || Math.abs(friend.getY() - player.getY()) > 2.5) {
			return 0;
		}
		// одна комната: между местами перед укрытиями нет стены
		Vec3 mine = spot.front().add(0, 1.5, 0), other = his == null ? friend.getEyePosition() : his.front().add(0, 1.5, 0);
		if (!Sight.clear(player.level(), mine, other)) {
			return 0;
		}
		return (1 - .5 * distance / NEAR) * (his == null ? 1 : his.muffle());
	}

	private static double danger(ServerPlayer player) {
		return player.serverLevel().getEntitiesOfClass(Intruder.class, new AABB(player.blockPosition()).inflate(48)).stream()
				.mapToDouble(him -> him.distanceTo(player)).min().orElse(0);
	}
}
