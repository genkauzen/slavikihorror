package ru.slaviki.horror.night;

import net.minecraft.util.Mth;

/**
 * Как глаз видит свет: пятно под лампой и привыкание к темноте. Только числа, без классов клиента, чтобы проверялось автотестом.
 */
public final class Eyes {
	/** Темнее этого глаза не слепнут: под ногами всегда должно быть видно */
	private static final float BLIND = .62f;
	private static final float DAZZLE = 1.45f;
	/** Доля пути за тик: к темноте привыкаем около трёх секунд, к свету меньше чем за секунду */
	private static final float TO_DARK = .045f, TO_LIGHT = .16f;

	private Eyes() {
	}

	/**
	 * Сколько света глаз находит вплотную к себе там, где его нет совсем. Ноль нельзя: любой свет и любая картинка поверх нуля остаются чёрными.
	 * Дальше двух-трёх шагов это снимает fog.fsh, и темнота там прежняя.
	 */
	public static final float NEAR = .17f;

	/** Сила света лампы по уровню 0-15: у лампы ярко, через шесть блоков полумрак, дальше почти темно */
	public static float lamp(float block) {
		float x = Mth.clamp(block / 15, 0, 1), dark = Mth.clamp(block / 8, 0, 1);
		return Math.min((float) Math.pow(x, 1.15), dark * dark * (3 - 2 * dark));
	}

	/** К какому свету глаза привыкли через тик */
	public static float adapt(float used, float light) {
		return Mth.lerp(light < used ? TO_DARK : TO_LIGHT, used, light);
	}

	/** Во сколько раз темнее или ярче кажется картинка. Привык - ровно 1. */
	public static float gain(float used, float light) {
		return Mth.clamp((float) Math.sqrt((light + .08f) / (used + .08f)), BLIND, DAZZLE);
	}
}
