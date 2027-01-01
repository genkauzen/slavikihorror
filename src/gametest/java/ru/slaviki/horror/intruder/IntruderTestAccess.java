package ru.slaviki.horror.intruder;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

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

	/** Убьёт ли при следующей поимке */
	public static boolean kills(ServerLevel level, ServerPlayer player) {
		return Fate.pick(Memory.of(level).person(player).pardoned) == Fate.KILL;
	}

	/** Шум доходит до этого тела, даже если на сцене у режиссёра не оно */
	public static void hears(Intruder body, ServerPlayer player, double loudness) {
		body.senses().heard(player.position(), player, loudness);
	}

	public static void back(ServerLevel level) {
		Memory.of(level).back();
	}

	public static boolean gone(ServerLevel level) {
		return Memory.of(level).gone(level);
	}

	/** Поселить человека там, где он стоит */
	public static void settle(ServerLevel level, ServerPlayer player) {
		Memory.of(level).person(player).den = player.blockPosition();
	}

	/** Заговорил вслух: слышат все тела рядом, даже не стоящие на сцене у режиссёра */
	public static void speaks(ServerPlayer player, double loudness) {
		player.serverLevel().getEntitiesOfClass(Intruder.class, player.getBoundingBox().inflate(16))
				.forEach(body -> body.senses().heard(player.position(), player, loudness, ru.slaviki.horror.api.Noise.Kind.VOICE));
	}

	public static boolean holds(Act act) {
		return act.holding();
	}

	public static String ending(Act act) {
		return act.ending();
	}

	public static boolean bleeds(ServerLevel level, ServerPlayer player) {
		return Memory.of(level).bleeds(player);
	}

	/** Память, прошедшая через файл мира */
	public static boolean killsAfterReload(ServerLevel level, ServerPlayer player) {
		var saved = Memory.of(level).save(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
		return Memory.load(saved, level.registryAccess()).person(player).pardoned;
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
