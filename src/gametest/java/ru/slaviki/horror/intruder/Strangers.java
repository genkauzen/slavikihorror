package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

/** Манекены, которых забыли другие тесты: живут на сервере до конца прогона, получают жетоны и отвлекают Intruder */
public final class Strangers {
	private Strangers() {
	}

	/** Проводить всех, кто далеко от этой площадки */
	public static void leave(GameTestHelper test) {
		leave(test, 200);
	}

	/** near - кого оставить: площадка стоит в стороне от самого теста, и соседи ей тоже чужие */
	static void leave(GameTestHelper test, int near) {
		var list = test.getLevel().getServer().getPlayerList();
		BlockPos here = test.absolutePos(BlockPos.ZERO);
		for (var player : List.copyOf(list.getPlayers())) {
			if (!player.blockPosition().closerThan(here, near)) {
				list.remove(player);
			}
		}
	}
}
