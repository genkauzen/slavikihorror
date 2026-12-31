package ru.slaviki.horror.voice;

import ru.slaviki.horror.api.Voices.Mood;

/** Отбор и отделка фразы: брак выбросить, громкость выровнять, края сгладить */
public final class Phrases {
	private static final int FADE_IN = Dsp.RATE * 16 / 1000, FADE_OUT = Dsp.RATE * 20 / 1000;

	/** reject - почему не взяли, null - фраза хорошая. score - чем больше, тем охотнее её храним. */
	public record Result(short[] pcm, Tone tone, Mood mood, String text, float score, String reject) {
	}

	private Phrases() {
	}

	public static Result make(Slicer.Cut cut, Tone.Base base, SpeechToText words) {
		short[] pcm = cut.pcm();
		if (clipped(pcm)) {
			return reject("перегруз", null);
		}
		Tone tone = Tone.of(pcm, cut.floor());
		if (tone.above() < 12) {
			return reject("тонет в шуме", tone);
		}
		if (tone.pitch() == 0 || tone.voiced() < .25) {
			return reject("шум или дыхание", tone);
		}
		if (tone.range() > 30) {
			return reject("не голос", tone);
		}
		String text = words.recognize(normalizeForAsr(pcm));
		Mood mood = Keywords.mood(text);
		if (mood == null) {
			mood = tone.mood(base);
		}
		double seconds = pcm.length / (double) Dsp.RATE;
		double score = Math.min(30, tone.above()) / 30 + tone.voiced() * .4 + (seconds > .8 && seconds < 3.5 ? .5 : 0) + (text == null ? 0 : .3);
		return new Result(polish(pcm, mood), tone, mood, text, (float) score, null);
	}

	private static Result reject(String why, Tone tone) {
		return new Result(null, tone, null, null, 0, why);
	}

	/** Много отсчётов у самого потолка. После opus срез не ровный, поэтому порог ниже предела. */
	private static boolean clipped(short[] pcm) {
		int hot = 0;
		for (short x : pcm) {
			if (Math.abs((int) x) > 31800) {
				hot++;
			}
		}
		return hot > pcm.length * .002;
	}

	/** Мягкий подъём тихих микрофонов для Silero VAD / tinyASR без изменения исходной записи */
	private static short[] normalizeForAsr(short[] pcm) {
		int peak = 1;
		for (short s : pcm) {
			peak = Math.max(peak, Math.abs((int) s));
		}
		if (peak >= 14000) {
			return pcm;
		}
		double gain = Math.min(8.0, 20000.0 / peak);
		short[] out = new short[pcm.length];
		for (int i = 0; i < pcm.length; i++) {
			out[i] = Dsp.clip(pcm[i] * gain);
		}
		return out;
	}

	private static short[] polish(short[] pcm, Mood mood) {
		Dsp.Biquad rumble = Dsp.Biquad.high(Dsp.RATE, 75, .7);
		double[] x = new double[pcm.length];
		double top = 1, sum = 0;
		for (int i = 0; i < x.length; i++) {
			x[i] = rumble.run(pcm[i]);
			top = Math.max(top, Math.abs(x[i]));
		}
		int n = 0;
		int hop = Dsp.RATE / 100;
		for (int i = 0; i + hop <= x.length; i += hop) {
			double e = 0;
			for (int k = i; k < i + hop; k++) {
				e += x[k] * x[k] / hop;
			}
			if (e > top * top * .001) {
				sum += e;
				n++;
			}
		}
		// крик и после выравнивания чуть громче спокойной речи
		double want = mood == Mood.SCARED || mood == Mood.HELP ? -17 : mood == Mood.CALM ? -21 : -19;
		double gain = Dsp.gain(Math.min(18, want - Dsp.db(sum / Math.max(1, n) / (32768.0 * 32768))));
		gain = Math.min(gain, 26000 / top);
		short[] out = new short[x.length];
		for (int i = 0; i < x.length; i++) {
			out[i] = Dsp.clip(x[i] * gain * edge(i, FADE_IN) * edge(x.length - 1 - i, FADE_OUT));
		}
		return out;
	}

	/** Плавный край: 0 на самом конце, 1 через size отсчётов */
	private static double edge(int i, int size) {
		return i >= size ? 1 : .5 - .5 * Math.cos(Math.PI * i / size);
	}
}
