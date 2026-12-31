package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Сколько людей играет прямо сейчас и что от этого меняется. Все числа масштаба от одного до пяти живут здесь. */
public final class Party {
	private static final float[] PAUSE = { 1.15f, 1, .85f, .72f, .62f };
	private static final int[] COMPANY = { 0, 1, 1, 2, 2 }, BOLD_COMPANY = { 0, 1, 2, 3, 3 };
	private static final float[] LIMIT = { .5f, .55f, .6f, .65f, .65f }, BOLD_LIMIT = { .7f, .75f, .8f, .8f, .8f };
	private static final int[] SIGNS = { 0, 2, 4, 6, 8 }, AUKAS = { 1, 2, 3, 4, 4 }, FIRES = { 2, 3, 3, 4, 4 }, BATTERIES = { 2, 3, 4, 5, 6 }, WAVES = { 4, 5, 6, 7, 8 };
	private static final float[] STOCK = { 1, 1.5f, 2, 2.4f, 2.8f };

	private Party() {
	}

	/** Живой человек в этом мире, который правда играет: не наблюдатель, не творческий, не только что вошёл и не ушёл пить чай */
	public static List<ServerPlayer> active(ServerLevel level) {
		return level.players().stream().filter(p -> plays(p) && Habits.awake(p)).toList();
	}

	static boolean plays(ServerPlayer player) {
		return player.isAlive() && !player.isRemoved() && !player.isSpectator() && !player.gameMode.isCreative();
	}

	public static int size(ServerLevel level) {
		return active(level).size();
	}

	private static int slot(int size) {
		return Math.clamp(size, 1, 5) - 1;
	}

	/** Множитель паузы между сценами на всю группу */
	public static float pause(int size) {
		return PAUSE[slot(size)];
	}

	/** Сколько друзей может быть рядом с жертвой, чтобы он всё ещё охотился */
	public static int company(int size, int phase) {
		return (phase > 3 ? BOLD_COMPANY : COMPANY)[slot(size)];
	}

	/** Напряжение, выше которого человека не трогают */
	public static float limit(int size, int phase) {
		return (phase > 3 ? BOLD_LIMIT : LIMIT)[slot(size)];
	}

	/** Посторонних знаков в час для тех, кого сейчас не пугают */
	public static int signs(int size) {
		return SIGNS[slot(size)];
	}

	public static int aukas(int size) {
		return AUKAS[slot(size)];
	}

	/** Сколько голосов нужно, чтобы обвинить: witnesses - людей рядом, кроме обвиняемого */
	public static int votes(int witnesses) {
		return witnesses >= 3 ? 2 : 1;
	}

	public static int fires(int size) {
		return FIRES[slot(size)];
	}

	public static float stock(int size) {
		return STOCK[slot(size)];
	}

	public static int batteries(int size) {
		return BATTERIES[slot(size)];
	}

	public static int waves(int size) {
		return WAVES[slot(size)];
	}
}
