package ru.slaviki.horror.voice;

/** Кирпичики обработки звука. Без классов игры, проверяется отдельно. */
public final class Dsp {
	public static final int RATE = 48000;
	/** Один пакет голосового чата, 20 мс */
	public static final int FRAME = 960;

	private Dsp() {
	}

	/** Среднеквадратичная громкость в дБ от полной шкалы */
	public static double db(short[] pcm, int from, int to) {
		double sum = 0;
		for (int i = from; i < to; i++) {
			double x = pcm[i] / 32768.0;
			sum += x * x;
		}
		return db(sum / Math.max(1, to - from));
	}

	/** Мощность в дБ */
	public static double db(double power) {
		return 10 * Math.log10(power + 1e-12);
	}

	public static double gain(double db) {
		return Math.pow(10, db / 20);
	}

	public static short clip(double x) {
		return (short) Math.max(-32767, Math.min(32767, Math.round(x)));
	}

	/** Фильтр второго порядка. Два подряд с добротностями Q1 и Q2 дают крутой срез 24 дБ на октаву. */
	public static final class Biquad {
		public static final double Q1 = .5412, Q2 = 1.3066;
		private double b0, b1, b2, a1, a2, z1, z2;

		public static Biquad low(double rate, double hz, double q) {
			Biquad f = new Biquad();
			f.setLow(rate, hz, q);
			return f;
		}

		public static Biquad high(double rate, double hz, double q) {
			Biquad f = new Biquad();
			double w = angle(rate, hz), cos = Math.cos(w), alpha = Math.sin(w) / (2 * q);
			f.set((1 + cos) / 2, -(1 + cos), (1 + cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
			return f;
		}

		/** Одна полоса вокруг частоты, в середине громкость прежняя */
		public static Biquad band(double rate, double hz, double q) {
			Biquad f = new Biquad();
			double w = angle(rate, hz), alpha = Math.sin(w) / (2 * q);
			f.set(alpha, 0, -alpha, 1 + alpha, -2 * Math.cos(w), 1 - alpha);
			return f;
		}

		/** Частоту можно менять на ходу, без щелчка */
		public void setLow(double rate, double hz, double q) {
			double w = angle(rate, hz), cos = Math.cos(w), alpha = Math.sin(w) / (2 * q);
			set((1 - cos) / 2, 1 - cos, (1 - cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
		}

		private static double angle(double rate, double hz) {
			return 2 * Math.PI * Math.min(hz, rate * .45) / rate;
		}

		private void set(double b0, double b1, double b2, double a0, double a1, double a2) {
			this.b0 = b0 / a0;
			this.b1 = b1 / a0;
			this.b2 = b2 / a0;
			this.a1 = a1 / a0;
			this.a2 = a2 / a0;
		}

		public double run(double x) {
			double y = b0 * x + z1;
			z1 = b1 * x - a1 * y + z2;
			z2 = b2 * x - a2 * y;
			return y;
		}
	}

	/** Высота тона: звук прорежен до 8 кГц, дальше автокорреляция */
	public static final class Pitch {
		private static final int STEP = 6, RATE8 = RATE / STEP;
		private static final int WINDOW = 256, MIN = RATE8 / 600, MAX = RATE8 / 70;
		/** Окно и самый длинный сдвиг, в исходных отсчётах */
		public static final int SPAN = (WINDOW + MAX + 1) * STEP;

		private Pitch() {
		}

		public static float[] decimate(short[] pcm) {
			Biquad a = Biquad.low(RATE, 1100, Biquad.Q1), b = Biquad.low(RATE, 1100, Biquad.Q2), h = Biquad.high(RATE, 65, .7);
			float[] out = new float[pcm.length / STEP];
			for (int i = 0; i < out.length * STEP; i++) {
				double y = h.run(b.run(a.run(pcm[i])));
				if (i % STEP == STEP - 1) {
					out[i / STEP] = (float) y;
				}
			}
			return out;
		}

		/** Насколько звук периодический, 0..1, и частота: {сила, герцы} */
		public static double[] at(float[] x, int start) {
			double[] r = new double[MAX + 2];
			double e0 = 1e-3, best = 0;
			if (start < 0 || start + WINDOW + MAX + 1 >= x.length) {
				return new double[]{0, 0};
			}
			for (int i = 0; i < WINDOW; i++) {
				e0 += x[start + i] * x[start + i];
			}
			for (int lag = MIN - 1; lag <= MAX + 1; lag++) {
				double sum = 0, e = 1e-3;
				for (int i = 0; i < WINDOW; i++) {
					float y = x[start + i + lag];
					sum += x[start + i] * y;
					e += y * y;
				}
				r[lag] = sum / Math.sqrt(e0 * e);
			}
			for (int lag = MIN; lag <= MAX; lag++) {
				if (r[lag] >= r[lag - 1] && r[lag] >= r[lag + 1]) {
					best = Math.max(best, r[lag]);
				}
			}
			// самый короткий период из почти одинаковых, иначе ошибёмся на октаву вниз
			for (int lag = MIN; lag <= MAX; lag++) {
				if (best > 0 && r[lag] >= best * .88 && r[lag] >= r[lag - 1] && r[lag] >= r[lag + 1]) {
					double bend = r[lag - 1] - 2 * r[lag] + r[lag + 1];
					double shift = bend == 0 ? 0 : .5 * (r[lag - 1] - r[lag + 1]) / bend;
					return new double[]{Math.min(1, r[lag]), RATE8 / (lag + shift)};
				}
			}
			return new double[]{0, 0};
		}

		static int index(int sample) {
			return sample / STEP;
		}
	}
}
