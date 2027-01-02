package ru.slaviki.horror.home;

import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.api.Hiding;

/** Закрытые методы шкалы шума для тестов */
public final class DinTestAccess {
	public static HomeNet.Meter measure(ServerPlayer player, Hiding.Spot spot) {
		return Din.measure(player, spot);
	}
}
