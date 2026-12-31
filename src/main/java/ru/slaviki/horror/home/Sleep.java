package ru.slaviki.horror.home;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

/** Сон не проматывает ночь прыжком: пока все спят, время идёт в SPEED раз быстрее, и в любой миг можно разбудить */
public final class Sleep {
	public static final int SPEED = 25;
	private static final Set<ResourceKey<Level>> WINDING = new HashSet<>();

	private Sleep() {
	}

	/** Все спят и ночь крутится */
	public static boolean asleep(ServerLevel level) {
		return WINDING.contains(level.dimension());
	}

	/** Разбудить всех; reason покажется над хотбаром, null - молча */
	public static void wake(ServerLevel level, Component reason) {
		WINDING.remove(level.dimension());
		for (ServerPlayer player : level.players()) {
			if (player.isSleeping()) {
				player.stopSleepInBed(false, true);
				if (reason != null) {
					player.displayClientMessage(reason, true);
				}
			}
		}
	}

	/** Из тика уровня. Возвращает то, что увидит ваниль: false - ночь не пропускать. */
	public static boolean tick(ServerLevel level, boolean enough) {
		if (level.dimension() != Level.OVERWORLD || !level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)) {
			WINDING.remove(level.dimension());
			return enough;
		}
		if (!enough) {
			WINDING.remove(level.dimension());
			return false;
		}
		WINDING.add(level.dimension());
		long now = level.getDayTime();
		long morning = (now / 24000 + 1) * 24000;
		// один тик игра прибавляет сама
		if (now + SPEED < morning) {
			level.setDayTime(now + SPEED - 1);
		} else {
			level.setDayTime(morning - 1);
			if (level.isRaining()) {
				level.setWeatherParameters(0, 0, false, false);
			}
			wake(level, null);
		}
		return false;
	}
}
