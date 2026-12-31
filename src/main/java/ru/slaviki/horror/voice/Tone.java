package ru.slaviki.horror.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import ru.slaviki.horror.api.Voices.Mood;

/**
 * Как сказано, без понимания слов. level - громкость голоса в дБ, effort - сколько верхов (крик звонче, и это видно,
 * даже если чат выровнял громкость), pitch - высота в Гц, range - её размах, rise - насколько конец выше начала (в полутонах),
 * tempo - слогов в секунду, voiced - доля звонких кусков, longest - самый долгий гласный в секундах, bursts - ритмичные всплески смеха.
 */
public record Tone(double level, double effort, double pitch, double range, double rise, double tempo, double voiced, double longest, boolean bursts,
		double above) {
	private static final int HOP = Dsp.RATE / 100;

	/** Обычный голос человека, с ним сравнивается каждая фраза */
	public static final class Base {
		public double level = -26, effort = -14, pitch = 170;
		public int count;

		/** Крик почти не сдвигает норму */
		public void learn(Tone tone, Mood mood) {
			if (tone.pitch == 0) {
				return;
			}
			double k = Math.max(.06, 1.0 / (count + 1));
			if (mood == Mood.SCARED || mood == Mood.HELP || mood == Mood.LAUGH) {
				k *= .2;
			}
			level += (tone.level - level) * k;
			effort += (tone.effort - effort) * k;
			pitch += (tone.pitch - pitch) * k;
			count++;
		}
	}

	public static Tone of(short[] pcm, double floor) {
		int hops = pcm.length / HOP;
		double[] e = new double[hops];
		Dsp.Biquad rumble = Dsp.Biquad.high(Dsp.RATE, 90, .7), chest = Dsp.Biquad.low(Dsp.RATE, 1000, .7);
		Dsp.Biquad a = Dsp.Biquad.high(Dsp.RATE, 1500, .7), b = Dsp.Biquad.low(Dsp.RATE, 4500, .7);
		double[] low = new double[hops], top = new double[hops];
		for (int i = 0; i < hops * HOP; i++) {
			double x = rumble.run(pcm[i] / 32768.0), l = chest.run(x), t = b.run(a.run(x));
			e[i / HOP] += x * x / HOP;
			low[i / HOP] += l * l;
			top[i / HOP] += t * t;
		}
		double peak = Arrays.stream(e).max().orElse(0);
		// активные куски: не тише пика на 25 дБ
		double sum = 0, sumLow = 0, sumTop = 0;
		int active = 0;
		double[] env = new double[hops];
		for (int i = 0; i < hops; i++) {
			env[i] = Dsp.db(e[i]);
			if (e[i] > peak * .00316) {
				sum += e[i];
				sumLow += low[i];
				sumTop += top[i];
				active++;
			}
		}
		double level = Dsp.db(sum / Math.max(1, active));
		double effort = Dsp.db(sumTop) - Dsp.db(sumLow);

		float[] thin = Dsp.Pitch.decimate(pcm);
		double[] f0 = new double[hops];
		int voiced = 0, streak = 0, longest = 0;
		for (int i = 0; i < hops; i++) {
			if (e[i] > peak * .00316) {
				double[] p = Dsp.Pitch.at(thin, Dsp.Pitch.index(i * HOP - Dsp.Pitch.SPAN / 2 + HOP / 2));
				f0[i] = p[0] > .55 ? p[1] : 0;
			}
			if (f0[i] > 0) {
				voiced++;
				streak++;
				longest = Math.max(longest, streak);
			} else {
				streak = 0;
			}
		}
		List<double[]> track = clean(f0);
		double pitch = 0, range = 0, rise = 0;
		if (track.size() >= 8) {
			double[] all = track.stream().mapToDouble(p -> p[1]).sorted().toArray();
			pitch = all[all.length / 2];
			range = semi(at(all, .1), at(all, .9));
			double begin = track.getFirst()[0], span = track.getLast()[0] - begin;
			double edge = begin + Math.min(span * .65, span - 15);
			double[] head = track.stream().filter(p -> p[0] < edge).mapToDouble(p -> p[1]).sorted().toArray();
			double[] tail = track.stream().filter(p -> p[0] >= edge).mapToDouble(p -> p[1]).sorted().toArray();
			if (head.length >= 5 && tail.length >= 5) {
				rise = semi(at(head, .5), at(tail, .8));
			}
		}
		double[] soft = smooth(env);
		List<Integer> syllables = peaks(soft, 3, level - 18);
		return new Tone(level, effort, pitch, range, rise, syllables.size() * 100.0 / Math.max(1, active), voiced / (double) Math.max(1, active), longest / 100.0,
				laughs(soft, level), level - floor);
	}

	public Mood mood(Base base) {
		// нормы ещё нет: любой голос выше 230 Гц считаем поднятым
		double usual = base.count >= 3 ? base.pitch : Math.max(130, Math.min(230, pitch));
		double high = pitch == 0 ? 0 : semi(usual, pitch);
		double loud = level - base.level + Math.max(0, effort - base.effort) * .5;
		if (bursts && longest < .22 && rise < 2.5) {     // смех к концу не поднимается, вопрос поднимается
			return Mood.LAUGH;
		}
		if (high >= 4 && loud >= 5 || high >= 7 && loud >= 2) {
			return longest >= .45 ? Mood.HELP : Mood.SCARED;
		}
		if (rise >= 3 && loud < 7) {
			return Mood.CALL;
		}
		if (loud >= 6) {
			return Mood.COME;
		}
		return high >= 3 && tempo >= 5.5 ? Mood.SCARED : Mood.CALM;
	}

	/** Убирает одиночные скачки на октаву: каждая точка должна дружить с соседями */
	private static List<double[]> clean(double[] f0) {
		List<double[]> out = new ArrayList<>();
		for (int i = 0; i < f0.length; i++) {
			if (f0[i] == 0) {
				continue;
			}
			double[] near = Arrays.stream(f0, Math.max(0, i - 3), Math.min(f0.length, i + 4)).filter(f -> f > 0).sorted().toArray();
			double middle = near[near.length / 2];
			if (near.length >= 3 && Math.abs(semi(middle, f0[i])) < 3) {
				out.add(new double[]{i, f0[i]});
			}
		}
		return out;
	}

	/** Смех: 5 и больше коротких всплесков через равные промежутки, между ними почти тишина. Четыре бывают и в речи: «это ты стучишь». */
	private static boolean laughs(double[] env, double level) {
		List<Integer> peaks = peaks(env, 7, level - 14);
		int best = 0;
		for (int i = 0; i + 4 < peaks.size(); i++) {
			for (int n = 5; i + n <= peaks.size(); n++) {
				double mean = (peaks.get(i + n - 1) - peaks.get(i)) / (n - 1.0), spread = 0;
				for (int k = i + 1; k < i + n; k++) {
					double d = peaks.get(k) - peaks.get(k - 1) - mean;
					spread += d * d;
				}
				if (mean >= 11 && mean <= 32 && Math.sqrt(spread / (n - 1)) / mean < .22) {
					best = Math.max(best, n);
				}
			}
		}
		return best >= 5 && best >= peaks.size() * .7;
	}

	/** Вершины огибающей, между которыми провал не меньше depth дБ */
	private static List<Integer> peaks(double[] env, double depth, double min) {
		List<Integer> out = new ArrayList<>();
		int top = -1;
		double valley = -200;
		for (int i = 0; i < env.length; i++) {
			if (top < 0) {
				valley = Math.min(valley, env[i]);
				if (env[i] > min && env[i] >= valley + depth) {
					top = i;
				}
			} else if (env[i] > env[top]) {
				top = i;
			} else if (env[i] < env[top] - depth) {
				out.add(top);
				top = -1;
				valley = env[i];
			}
		}
		if (top >= 0) {
			out.add(top);
		}
		return out;
	}

	private static double[] smooth(double[] x) {
		double[] out = new double[x.length];
		for (int i = 0; i < x.length; i++) {
			double sum = 0;
			int n = 0;
			for (int k = Math.max(0, i - 2); k <= Math.min(x.length - 1, i + 2); k++, n++) {
				sum += x[k];
			}
			out[i] = sum / n;
		}
		return out;
	}

	private static double at(double[] sorted, double part) {
		return sorted[(int) Math.min(sorted.length - 1, part * sorted.length)];
	}

	static double semi(double from, double to) {
		return 12 * Math.log(to / from) / Math.log(2);
	}
}
