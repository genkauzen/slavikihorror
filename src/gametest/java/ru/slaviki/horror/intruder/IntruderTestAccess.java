package ru.slaviki.horror.intruder;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/** Дверь для тестов из другого пакета */
public final class IntruderTestAccess {
	private IntruderTestAccess() {
	}

	public static void struck(ServerLevel level, ServerPlayer player) {
		Memory.of(level).struck(level, player, false);
	}

	public static House look(ServerLevel level, ServerPlayer player) {
		return Director.of(level.getServer()).look(player);
	}

	/** 0 - напугать, 1 - сбить, 2 - убить */
	public static int fate(int strikes, float health, int phase, RandomSource random) {
		return Fate.pick(strikes, health, phase, random).ordinal();
	}

	/** Нападает ли в тихую ночь и в ночь, когда только смотрит */
	public static boolean spares() {
		return Evening.QUIET.taste(HuntAct.ID) == 0 && Evening.WATCH.taste(DropAct.ID) == 0 && Evening.HUNT.taste(HuntAct.ID) > 1;
	}

	/** Сколько ночей из n выпало охоте при этой фазе; -1, если были две тихие подряд */
	public static int hunts(int phase, int n) {
		var random = net.minecraft.util.RandomSource.create(7);
		Evening last = Evening.WATCH;
		int hunts = 0;
		for (int i = 0; i < n; i++) {
			Evening next = Evening.pick(phase, last, random);
			if (next == Evening.QUIET && last == Evening.QUIET) {
				return -1;
			}
			hunts += next == Evening.HUNT ? 1 : 0;
			last = next;
		}
		return hunts;
	}

	public static java.util.List<ru.slaviki.horror.story.trail.TrapBlock.Frame> photos(ru.slaviki.horror.story.trail.TrapBlock.Card card, ServerLevel level) {
		return card.look(level);
	}

	public static void watch(ru.slaviki.horror.story.trail.TrapBlock.Card card, ServerLevel level) {
		card.watch(level);
	}
}
