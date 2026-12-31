package ru.slaviki.horror.badge;

import java.util.random.RandomGenerator;

import net.minecraft.network.chat.Component;

/** Знак на жетоне: рисунок и зарубки. В пакетах и в мире лежит одним числом. */
public record Sign(int picture, int notches) {
	/** рыба, волк, ель, ключ, рука, птица, месяц, колокол */
	public static final int PICTURES = 8;
	public static final int NOTCHES = 5;

	public static Sign of(int code) {
		int safe = Math.floorMod(code, PICTURES * NOTCHES);
		return new Sign(safe / NOTCHES, safe % NOTCHES + 1);
	}

	public int code() {
		return picture * NOTCHES + notches - 1;
	}

	/** Похожий, но не тот: иногда сбился только в зарубках, поэтому запомнить надо весь знак */
	Sign wrong(RandomGenerator random) {
		boolean near = random.nextInt(100) < 45;
		int other = near ? picture : (picture + 1 + random.nextInt(PICTURES - 1)) % PICTURES;
		int cuts = near ? (notches + random.nextInt(NOTCHES - 1)) % NOTCHES + 1 : random.nextInt(NOTCHES) + 1;
		return new Sign(other, cuts);
	}

	/** «рыба, две зарубки» */
	public Component text() {
		return Component.translatable("badge.slavikihorror.sign", Component.translatable("badge.slavikihorror.picture." + picture), Component.translatable("badge.slavikihorror.notches." + notches));
	}
}
