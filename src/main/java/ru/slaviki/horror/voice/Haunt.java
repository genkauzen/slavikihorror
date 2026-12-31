package ru.slaviki.horror.voice;

/**
 * Он рядом с микрофоном. Портит не громкость, а сам голос, и слои приходят по одному: сперва плывёт высота, потом под словами идёт второй голос ниже,
 * у самого лица - шёпот вслед и провалы короче слога. Всё сделано из того же голоса, поэтому слова остаются, а в тишине тихо.
 */
final class Haunt {
	/** Сколько голоса помним, степень двойки: 170 мс при 48 кГц */
	private static final int PAST = 8192;
	/** Второй голос: ниже на пять полутонов, окно и отставание в секундах */
	private static final double LOWER = .75, GRAIN = .05, BEHIND = .025;
	/** Шёпот повторяет слова чуть позже */
	private static final double WHISPER = .11;
	private static final int SLOW = 32;
	private static final double[] MOUTH = {800, 1800, 3400};

	private final double rate;
	private final Dust dust;
	private final Dsp.Biquad[] mouth = new Dsp.Biquad[3], breath = new Dsp.Biquad[3];
	private final double[] shape = new double[3];
	private final float[] past = new float[PAST];
	private int now, dipLeft, left;
	private double near = -1, wow, sway, rough, grain, dip = 1, dipTo = 1, late, lateStep, loud = 1, loudStep;

	Haunt(double rate, Dust dust) {
		this.rate = rate;
		this.dust = dust;
		for (int i = 0; i < MOUTH.length; i++) {
			mouth[i] = Dsp.Biquad.band(rate, MOUTH[i], 1.4);
			breath[i] = Dsp.Biquad.band(rate, MOUTH[i], 1.4);
		}
	}

	/** him: 0 - его нет, 1 - вплотную */
	double run(double x, double him) {
		near = near < 0 ? him : near + (him - near) / (rate * .25);
		past[now] = (float) x;
		double y = near > .01 ? spoil(x) : x;
		now = now + 1 & PAST - 1;
		return y;
	}

	/** Насколько он близко сейчас, без рывков */
	double near() {
		return near;
	}

	/** Голос сейчас провалился, 0..1: в эту дырку эфир подставляет треск, поэтому рацию рядом с ним слышно, даже когда все молчат */
	double torn() {
		return near > .01 ? (1 - dip) * near : 0;
	}

	private double spoil(double x) {
		double first = Math.min(1, near * 1.25), second = ramp(near, .25, .85), third = ramp(near, .45, .95);
		if (left-- <= 0) {      // медленные волны считаем раз в SLOW отсчётов, между ними - по прямой: синус на каждый отсчёт удваивал цену канала
			left = SLOW - 1;
			wow = turn(wow, 1.7);
			sway = turn(sway, .61);
			rough = turn(rough, 29);
			double want = 1 + rate * .0042 * first * first * (1.6 + Math.sin(wow) + .6 * Math.sin(sway)), loud = 1 - .3 * second * (.5 + .5 * Math.sin(rough));
			late = late == 0 ? want : late;
			lateStep = (want - late) / SLOW;
			loudStep = (loud - this.loud) / SLOW;
		}
		double y = back(late += lateStep);
		loud += loudStep;
		if (second > 0) {
			double window = rate * GRAIN, behind = rate * BEHIND, other = grain < .5 ? grain + .5 : grain - .5, part = ramp(1 - Math.abs(2 * grain - 1), 0, 1);
			y = y * (1 - .22 * second) + .5 * second * (part * back(behind + grain * window) + (1 - part) * back(behind + other * window));
			grain += (1 - LOWER) / window;
			grain -= grain >= 1 ? 1 : 0;
		}
		if (third > 0) {
			double said = back(rate * WHISPER), air = dust.gauss(), whisper = 0;
			for (int i = 0; i < MOUTH.length; i++) {
				double part = Math.abs(mouth[i].run(said));
				shape[i] += (part - shape[i]) / (rate * (part > shape[i] ? .004 : .03));
				whisper += breath[i].run(air) * shape[i];
			}
			y += 1.1 * third * whisper;
		}
		return y * loud * dip(third);
	}

	/** Провалы короче слога: слово цело, а слух спотыкается */
	private double dip(double often) {
		if (dipLeft-- <= 0) {
			boolean drop = dipTo > .9 && dust.chance() < .3 * often;
			dipTo = drop ? .3 : 1;
			dipLeft = (int) (rate * (drop ? .02 + dust.chance() * .035 : .08 + dust.chance() * .14));
		}
		dip += (dipTo - dip) / (rate * .004);
		return dip;
	}

	/** Голос столько отсчётов назад, между отсчётами - по прямой */
	private double back(double samples) {
		int whole = (int) samples;
		double part = samples - whole;
		return past[now - whole & PAST - 1] * (1 - part) + past[now - whole - 1 & PAST - 1] * part;
	}

	private double turn(double angle, double hz) {
		angle += 2 * Math.PI * hz * SLOW / rate;
		return angle > 2 * Math.PI ? angle - 2 * Math.PI : angle;
	}

	static double ramp(double x, double from, double to) {
		x = Math.max(0, Math.min(1, (x - from) / (to - from)));
		return x * x * (3 - 2 * x);
	}

	/** Случай для шума. java.util.Random на каждый отсчёт стоил дороже всего остального фильтра */
	static final class Dust {
		private long state;

		Dust(long seed) {
			state = seed * 0x9E3779B97F4A7C15L | 1;
		}

		/** 0..1 */
		double chance() {
			state ^= state << 13;
			state ^= state >>> 7;
			state ^= state << 17;
			return (state >>> 11) * 0x1p-53;
		}

		/** Почти нормальный шум с размахом 1 */
		double gauss() {
			return (chance() + chance() + chance() - 1.5) * 2;
		}
	}
}
