package ru.slaviki.horror.gear.client;

import java.util.Random;

import net.minecraft.util.Mth;

/**
 * Он рядом с камерой. Картинка не тонет в снегу, а сбивается короткими рывками: чем он ближе, тем они чаще и сильнее. Между рывками кадр чистый,
 * а во время рывка живой, поэтому лицо, силуэт и каждое движение видно всегда. Плохая связь (буря, севшая батарейка) рывков не даёт: у неё только снег.
 * Время в тиках. Все числа здесь, рисует slaviki_gear_night.fsh.
 */
public final class Glitch {
	/** Помехи, с которых рывки начинаются, и помехи, при которых они в полную силу. Intruder фонит с 30 блоков: 24 блока - это .2, 12 - .6, 6 - .8, 3 - .9 */
	static final float FAINT = .12f, FULL = .88f;
	/** Сколько тиков между рывками вдали и вплотную */
	static final float RARE = 80, OFTEN = 15;
	/** Чаще рывки не начинаются никогда: два в секунду. Предел для светочувствительных - три вспышки */
	public static final int GAP = 10;
	/** Рывок: полосы строк срываются вбок, цвет расползается */
	static final int TEARS = 4, TEARS_NEAR = 7;
	/** Задержавшийся кадр: тает поверх живого, его видно там, где он был только что. Ближе ~17 блоков */
	static final float GHOST_FROM = .35f, GHOST = .42f;
	static final int GHOSTS = 14, GHOST_AGE = 8;
	/** Негатив: одна полоса на два тика, не чаще раза в две секунды, и только ближе ~9 блоков */
	static final float NEGATIVE_FROM = .75f;
	static final int NEGATIVES = 2, NEGATIVE_GAP = 40;
	/** Часы в углу врут: доля рывков и сколько тиков */
	static final float LIES = .5f;
	static final int LIE = 6;

	private final Random random;
	private float force;
	private int now, next, began = -1000, length;
	private int ghostAt = -1000, negativeAt = -1000, lieAt = -1000, keptAt = -1000;
	private float at, tall, side;
	private long lie;

	public Glitch(long seed) {
		random = new Random(seed);
	}

	/** near - помехи от него у камеры, 0..1 */
	public void tick(float near) {
		now++;
		force = Mth.clamp((near - FAINT) / (FULL - FAINT), 0, 1);
		if (force == 0) {
			next = Math.max(next, now + GAP);
			return;
		}
		// подошёл ближе - ждать долгую паузу, назначенную издалека, незачем
		next = Math.min(next, Math.max(began + GAP, now + (int) (pause() * 1.25f)));
		if (now >= next) {
			began = now;
			next = now + Math.max(GAP, (int) (pause() * (.75f + random.nextFloat() * .5f)));
			length = Math.round(Mth.lerp(force, TEARS, TEARS_NEAR));
			at = .12f + random.nextFloat() * .7f;
			tall = Mth.lerp(force, .05f, .13f) * (.7f + random.nextFloat() * .6f);
			side = random.nextBoolean() ? 1 : -1;
			if (force > GHOST_FROM) {
				ghostAt = now;
			}
			if (force > NEGATIVE_FROM && now - negativeAt >= NEGATIVE_GAP) {
				negativeAt = now;
			}
			if (random.nextFloat() < LIES) {
				lieAt = now;
				lie = (1 + random.nextInt(11)) * 1000L + random.nextInt(1000);
			}
		}
	}

	private float pause() {
		return Mth.lerp(force, RARE, OFTEN);
	}

	/** Срыв строк со знаком стороны, в долях полной силы */
	public float tear() {
		int since = now - began;
		return since >= length ? 0 : side * (.35f + .65f * force) * (1 - .5f * since / length);
	}

	/** Где по высоте сорванная полоса и какой она толщины, в долях кадра */
	public float at() {
		return at;
	}

	public float tall() {
		return tall;
	}

	/** Цвет расползается: чуть-чуть всегда, пока он рядом, и сильнее в рывке */
	public float smear() {
		return force * force * .15f + Math.abs(tear()) * .4f;
	}

	/** Насколько виден задержавшийся кадр */
	public float ghost() {
		int since = now - ghostAt;
		return since >= GHOSTS ? 0 : GHOST * force * (1 - (float) since / GHOSTS);
	}

	/** Пора ли запомнить кадр для следующего призрака. Пока призрак на экране, его не трогаем */
	boolean keeps() {
		return force > GHOST_FROM * .8f && now - ghostAt >= GHOSTS && now - keptAt >= GHOST_AGE;
	}

	void kept() {
		keptAt = now;
	}

	public boolean negative() {
		return now - negativeAt < NEGATIVES;
	}

	/** На сколько тиков суток врут часы в углу кадра, 0 - не врут */
	public long lie() {
		return now - lieAt < LIE ? lie : 0;
	}

	/** Тик последнего рывка, для проверки частоты */
	public int began() {
		return began;
	}
}
