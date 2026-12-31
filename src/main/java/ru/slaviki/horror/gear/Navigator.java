package ru.slaviki.horror.gear;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/** Где друзья, но только примерно. Точное место с сервера не уходит, поэтому подсмотреть его нельзя. */
public final class Navigator {
	/** Друг где-то внутри этого круга */
	public static final int RADIUS = 32;
	public static final int PERIOD = 400;

	/** x, z - центр круга, не сам друг */
	public record Friend(UUID id, String name, ResourceKey<Level> dimension, int x, int z) {
	}

	private static List<Friend> friends = List.of();

	private Navigator() {
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % PERIOD == 0) {
			update(server);
		}
	}

	/** Общий снимок для всех раз в 20 секунд: открыть планшет ещё раз не значит узнать свежее место */
	public static void update(MinecraftServer server) {
		List<Friend> seen = new ArrayList<>();
		RandomSource random = server.overworld().getRandom();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator() || !tracked(player)) {
				continue;
			}
			double angle = random.nextDouble() * Math.PI * 2;
			double away = Math.sqrt(random.nextDouble()) * RADIUS * .8;
			seen.add(new Friend(player.getUUID(), player.getGameProfile().getName(), player.level().dimension(),
					(int) (player.getX() + Math.cos(angle) * away), (int) (player.getZ() + Math.sin(angle) * away)));
		}
		friends = List.copyOf(seen);
	}

	/** При себе есть живой планшет или рация */
	public static boolean tracked(ServerPlayer player) {
		boolean[] found = {false};
		Battery.each(player, stack -> found[0] |= stack.is(Things.TRACKABLE) && Battery.looksAlive(stack));
		return found[0];
	}

	public static List<Friend> around(ServerPlayer viewer) {
		return friends.stream().filter(f -> !f.id.equals(viewer.getUUID()) && f.dimension == viewer.level().dimension()).toList();
	}

	static void clear() {
		friends = List.of();
	}
}
