package ru.slaviki.horror.two;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** «Держать ПКМ»: игра присылает нажатие каждые 4 тика, пока кнопка зажата. Отпустил - сначала. */
final class Holds {
	private static final int GAP = 8, BARS = 14;

	private record Hold(String key, long last, int ticks) {
	}

	private static final Map<UUID, Hold> ALL = new HashMap<>();

	private Holds() {
	}

	static void clear() {
		ALL.clear();
	}

	/** Сколько тиков подряд держит это место */
	static int press(ServerPlayer player, String key) {
		long now = player.serverLevel().getGameTime();
		Hold old = ALL.get(player.getUUID());
		int ticks = old != null && old.key.equals(key) && now >= old.last && now - old.last <= GAP ? old.ticks + (int) (now - old.last) : 0;
		ALL.put(player.getUUID(), new Hold(key, now, ticks));
		return ticks;
	}

	/** Держит ли прямо сейчас */
	static boolean on(ServerPlayer player, String key) {
		Hold hold = ALL.get(player.getUUID());
		return hold != null && hold.key.equals(key) && player.serverLevel().getGameTime() - hold.last <= GAP;
	}

	static void drop(ServerPlayer player) {
		ALL.remove(player.getUUID());
	}

	static Component bar(double part) {
		int full = (int) Math.round(Math.clamp(part, 0, 1) * BARS);
		return Component.literal("|".repeat(full)).withStyle(ChatFormatting.WHITE).append(Component.literal("|".repeat(BARS - full)).withStyle(ChatFormatting.DARK_GRAY));
	}
}
