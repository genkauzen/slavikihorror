package ru.slaviki.horror.voice;

/** Звук эфира, одинаковый для голоса и для звуков вокруг: полоса, ровная громкость, шипение, треск, щелчок в начале и конце. Он рядом - см. Haunt. */
public final class RadioFilter {
	/** Ниже - гул комнаты, выше - песок. Согласные живут до 5 кГц, поэтому режем не по телефонным 3 */
	private static final double LOW = 250, HIGH = 4600;
	private static final double KNEE = .6;

	private final double rate;
	private final Haunt.Dust dust;
	private final Haunt haunt;
	private final Dsp.Biquad[] in, out;
	private final Dsp.Biquad consonants;
	private double follow, floor = .001, open = 1;
	private double hiss, crackle, gate = 1, gateTo = 1, noise = -1;
	private int gateLeft, click;
	private double clickPower;

	public RadioFilter(double rate, long seed) {
		this.rate = rate;
		this.dust = new Haunt.Dust(seed);
		this.haunt = new Haunt(rate, dust);
		this.in = new Dsp.Biquad[]{Dsp.Biquad.high(rate, LOW, Dsp.Biquad.Q1), Dsp.Biquad.high(rate, LOW, Dsp.Biquad.Q2),
				Dsp.Biquad.low(rate, HIGH, Dsp.Biquad.Q1), Dsp.Biquad.low(rate, HIGH, Dsp.Biquad.Q2)};
		this.out = new Dsp.Biquad[]{Dsp.Biquad.high(rate, 200, .7), Dsp.Biquad.low(rate, HIGH * 1.1, .7)};
		this.consonants = Dsp.Biquad.high(rate, 1500, .7);
	}

	/** Нажали или отпустили кнопку */
	public void click(boolean open) {
		click = (int) (rate * (open ? .02 : .09));
		clickPower = open ? .3 : .2;
	}

	public short[] run(short[] pcm, Jam jam) {
		return run(pcm, jam.haze(), jam.him());
	}

	/** haze: 0 - чистый эфир, 1 - сплошные помехи; him: 0 - его нет, 1 - он вплотную к одной из раций */
	public short[] run(short[] pcm, float haze, float him) {
		short[] result = new short[pcm.length];
		for (int i = 0; i < pcm.length; i++) {
			result[i] = Dsp.clip(sample(pcm[i] / 32768.0, haze, him) * 32768);
		}
		return result;
	}

	private double sample(double x, double haze, double him) {
		noise = noise < 0 ? haze : noise + (haze - noise) / (rate * .08);
		double y = haunt.run(level(x), him);
		y = soft((y + .5 * consonants.run(y)) * 1.1) * gate() * voice(noise);
		if (dust.chance() < (.2 + 14 * noise * noise) / rate) {
			crackle = (dust.chance() < .5 ? 1 : -1) * (.15 + dust.chance()) * (.03 + .24 * noise);
		}
		crackle *= 1 - 1 / (rate * 9e-4);
		hiss += (dust.gauss() - hiss) * .7;
		// под словами шипение отступает: слышна речь, а в паузах - эфир
		y += hiss * ((.0055 + .078 * noise * Math.sqrt(noise) + .006 * haunt.near()) * (1 - .3 * open) + .055 * haunt.torn()) + crackle;
		if (click > 0) {
			click--;
			y += dust.gauss() * clickPower * Math.min(1, click / (rate * .02));
		}
		return soft(pass(out, y));
	}

	/** Полоса и ровная громкость: тихого поднимает, а шум комнаты в паузах - нет */
	private double level(double x) {
		double power = x * x;
		follow += (power - follow) / (rate * (power > follow ? .01 : .18));
		double level = Math.sqrt(follow);
		floor = level < floor ? Math.max(1e-4, floor + (level - floor) / (rate * .05)) : floor * (1 + .35 / rate);
		double talks = Math.min(.012, Math.max(.0025, floor * 2.2)), want = level > talks ? 1 : level < talks * .6 ? .2 : open;
		open += (want - open) / (rate * (want > open ? .004 : .12));
		return pass(in, x * Math.min(5, .2 / (level + .02)) * open);
	}

	/** Провалы самого эфира */
	private double gate() {
		if (gateLeft-- <= 0) {
			boolean drop = gateTo > .9 && dust.chance() < noise * noise * .3;
			gateTo = drop ? .4 : 1;
			gateLeft = (int) (rate * (drop ? .02 + dust.chance() * .035 : .05 + dust.chance() * .15));
		}
		gate += (gateTo - gate) / (rate * .004);
		return gate;
	}

	private static double soft(double x) {
		double over = Math.abs(x) - KNEE;
		return over <= 0 ? x : Math.signum(x) * (KNEE + .4 * Math.tanh(over / .4));
	}

	/** Сколько голоса остаётся при таких помехах */
	static double voice(double jam) {
		return 1 - .45 * Haunt.ramp(jam, .4, 1);
	}

	private static double pass(Dsp.Biquad[] filters, double x) {
		for (Dsp.Biquad f : filters) {
			x = f.run(x);
		}
		return x;
	}

	/** Помехи складываются: каждая портит то, что осталось */
	public static float mix(float... parts) {
		float clean = 1;
		for (float part : parts) {
			clean *= 1 - Math.max(0, Math.min(1, part));
		}
		return 1 - clean;
	}
}
