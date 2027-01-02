package ru.slaviki.horror.two.client;

import net.minecraft.util.Mth;

/** Мгла: сервер раз в секунду говорит, насколько видно, здесь она только плавно густеет и редеет */
public final class Mist {
	private static final float CLEAR = 220;
	private static float now = CLEAR, was = CLEAR, want = CLEAR;
	private static int left;

	private Mist() {
	}

	static void set(float far, int ticks) {
		// порыв короткий и плотный: обычная мгла его не перебивает
		if (left > 0 && want < 6 && far > want) {
			return;
		}
		want = far;
		left = ticks;
	}

	static void clear() {
		now = was = want = CLEAR;
		left = 0;
	}

	static void tick() {
		was = now;
		if (left > 0 && --left == 0) {
			want = CLEAR;
		}
		// доли, а не блоки: издалека сгущается быстро, вблизи медленно
		now = Math.abs(now - want) < .05f ? want : now + (want - now) * (want < 6 ? .3f : want < now ? .09f : .05f);
	}

	public static float far(float partial) {
		float far = Mth.lerp(partial, was, now);
		return far > CLEAR - 2 ? Float.MAX_VALUE : far;
	}
}
