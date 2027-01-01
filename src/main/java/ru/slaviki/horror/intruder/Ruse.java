package ru.slaviki.horror.intruder;

/**
 * Зачем он надел чужое лицо и насколько ему верят. Лицо для него не шутка, а способ подойти к тому, к кому иначе не подойти:
 * к смелому со светом, к двоим сразу, к запертому. Ждёт, пока поверят, и бьёт в спину. Не поверили - становится осторожным или уходит.
 * Только числа, без мира: проверяется без игры (tools/mind.sh).
 */
public final class Ruse {
	/** Чего добивается этим вечером */
	public enum Aim {
		/** Рано или тихий вечер: только смотрит, как человек живёт, и проверяет, верят ли лицу */
		STUDY,
		/** Человек один, но настороже или при свете: усыпить и напасть со спины */
		STRIKE,
		/** Рядом огни или дом: сначала увести туда, где темно, там и напасть */
		LURE,
		/** Рядом ещё люди: увести одного от остальных */
		SPLIT
	}

	/** Что происходит между ними прямо сейчас. gap - блоков между ними */
	public record View(double gap, boolean seen, boolean stares, boolean backTurned, boolean follows, boolean armed) {
	}

	/** С этого места он уже сомневается, что ему верят, и ведёт себя тише; с этого - уходит */
	private static final float WARY = .4f, LOOKED = .55f, BLOWN = .95f;
	/** Настолько должны верить, чтобы ударить в спину. За каждый раз, когда этот человек его раскусил, ждёт дольше */
	private static final float SURE = .55f, LEARNS = .08f;

	private final Aim aim;
	/** Сколько раз этот человек уже раскрывал его: 0..4 */
	private final int sharp;
	private float trust = .15f, doubt;
	private int stared;

	public Ruse(Aim aim, int sharp) {
		this.aim = aim;
		this.sharp = Math.clamp(sharp, 0, 4);
		doubt = .04f * this.sharp;
	}

	/** Выбор цели по обстановке, а не по кубику. attacks - фаза и настроение вечера позволяют нападать */
	public static Aim choose(boolean attacks, int company, int light, boolean home) {
		return !attacks ? Aim.STUDY : company > 0 ? Aim.SPLIT : light > 7 || home ? Aim.LURE : Aim.STRIKE;
	}

	/** Увёл или отвёл: дальше остаётся одно */
	public boolean strikes(boolean alone, int light) {
		return switch (aim) {
			case STUDY -> false;
			case STRIKE, SPLIT -> alone;
			case LURE -> alone && light <= 9;
		};
	}

	/** Раз в пять тиков */
	public void see(View v) {
		if (v.gap > 16) {
			return;
		}
		if (v.backTurned && v.gap < 7) {
			trust += .012f;       // повернуться спиной к тому, кому не веришь, нельзя
			doubt -= .004f;
		} else if (v.follows) {
			trust += .008f;
		} else if (v.gap < 5 && v.seen) {
			trust += .003f;
		}
		stared = v.stares && v.gap < 10 ? stared + 1 : 0;
		if (stared > 14) {
			// разглядывает уже три секунды. Одного взгляда мало, чтобы он сдался: друзья тоже смотрят друг на друга
			doubt = Math.max(doubt, Math.min(LOOKED, doubt + (v.armed ? .008f : .004f)));
		} else {
			doubt -= .002f;
		}
		settle();
	}

	/** Ему что-то сказали или сделали: by > 0 - поверили сильнее, by < 0 - засомневались */
	public void word(float by) {
		if (by > 0) {
			trust += by;
			doubt -= by * .5f;
		} else {
			doubt -= by;
			trust += by * .5f;
		}
		settle();
	}

	private void settle() {
		trust = Math.clamp(trust, 0, 1);
		doubt = Math.clamp(doubt, 0, 1);
	}

	public Aim aim() {
		return aim;
	}

	public float trust() {
		return trust;
	}

	public float doubt() {
		return doubt;
	}

	/** Осторожничает: дальше держится, чаще отводит глаза, не зовёт */
	public boolean wary() {
		return doubt > WARY;
	}

	/** Не просто смотрят, а сказали вслух: звать за собой сейчас глупо */
	public boolean waits() {
		return doubt > LOOKED;
	}

	/** Тянуть дальше незачем */
	public boolean blown() {
		return doubt >= BLOWN;
	}

	/** Поверили настолько, что можно подходить со спины */
	public boolean sure() {
		return !wary() && trust >= SURE + LEARNS * sharp;
	}

	/** Насколько позже позовёт и насколько дальше держится с тем, кто его уже ловил */
	public int patience() {
		return sharp * 20 * 7;
	}

	public double shy() {
		return sharp * .25 + (wary() ? 1.4 : 0);
	}

	public String toString() {
		return aim + String.format(java.util.Locale.ROOT, " верят %.2f, сомневаются %.2f", trust, doubt);
	}
}
