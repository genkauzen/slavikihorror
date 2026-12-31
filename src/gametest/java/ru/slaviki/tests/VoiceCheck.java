package ru.slaviki.tests;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.DoubleUnaryOperator;

import ru.slaviki.horror.api.Voices.Mood;
import ru.slaviki.horror.voice.Dsp;
import ru.slaviki.horror.voice.Jam;
import ru.slaviki.horror.voice.Keywords;
import ru.slaviki.horror.voice.Phrases;
import ru.slaviki.horror.voice.RadioFilter;
import ru.slaviki.horror.voice.Slicer;
import ru.slaviki.horror.voice.SpeechToText;
import ru.slaviki.horror.voice.Tone;

/** Проверка звука на искусственных сигналах, без игры и микрофона. С числами: tools/voice.sh */
public final class VoiceCheck {
	private static final int RATE = Dsp.RATE;
	private static final StringBuilder LOG = new StringBuilder();

	private VoiceCheck() {
	}

	public static void main(String[] args) throws Exception {
		if (args.length == 0) {
			System.out.println(run());
			return;
		}
		if (args[0].equals("samples")) {
			samples(new java.io.File(args[1]), () -> new RadioFilter(RATE, 1)::run);
			System.out.println(speed(() -> new RadioFilter(RATE, 1)::run, 0) + "\n" + speed(() -> new RadioFilter(RATE, 1)::run, .9f));
			return;
		}
		// разбор своих записей: wav 48 кГц, 16 бит, моно
		Tone.Base base = new Tone.Base();
		for (String file : args) {
			byte[] raw;
			try (var in = javax.sound.sampled.AudioSystem.getAudioInputStream(new java.io.File(file))) {
				raw = in.readAllBytes();
			}
			short[] x = new short[raw.length / 2];
			java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(x);
			for (Slicer.Cut cut : slice(x)) {
				Phrases.Result r = Phrases.make(cut, base, SpeechToText.NONE);
				Tone t = r.tone();
				System.out.printf("%-14s %.2f с  %s%s%n", new java.io.File(file).getName(), cut.pcm().length / (double) RATE, r.reject() == null ? r.mood() : "брак: " + r.reject(),
						t == null ? "" : String.format("  тон %.0f  конец %+.1f пт  громкость %.1f  верха %.1f  темп %.1f  звонко %.2f", t.pitch(), t.rise(), t.level(), t.effort(), t.tempo(), t.voiced()));
				if (r.reject() == null) {
					base.learn(t, r.mood());
				}
			}
		}
	}

	/** Бросает AssertionError с первой неудачей */
	public static synchronized String run() {
		LOG.setLength(0);
		cuts();
		tornAndLong();
		rejects();
		moods();
		words();
		radio();
		return LOG.toString();
	}

	// ---------- сигналы ----------

	/** Похоже на речь: голосовые связки с формантами, слоги 4,5 в секунду, края 8 мс */
	public static short[] speech(double seconds, double db, DoubleUnaryOperator pitch, double bright) {
		int n = (int) (seconds * RATE);
		double[] x = new double[n];
		double phase = 0, sum = 0;
		for (int i = 0; i < n; i++) {
			double t = i / (double) RATE, f0 = pitch.applyAsDouble(t / seconds);
			phase += f0 / RATE;
			double y = 0;
			for (int k = 1; k * f0 < 4500; k++) {
				double f = k * f0;
				y += Math.sin(2 * Math.PI * k * phase) * (peak(f, 600, 200) + .5 * peak(f, 1300, 250) + bright * peak(f, 2600, 500)) / Math.sqrt(k);
			}
			double syllable = .55 + .45 * Math.sin(2 * Math.PI * 4.5 * t + 1);
			x[i] = y * syllable * Math.min(1, Math.min(i, n - 1 - i) / (.008 * RATE));
			sum += x[i] * x[i];
		}
		double gain = Dsp.gain(db) / Math.sqrt(sum / n);
		short[] out = new short[n];
		for (int i = 0; i < n; i++) {
			out[i] = Dsp.clip(x[i] * gain * 32768);
		}
		return out;
	}

	private static double peak(double f, double at, double width) {
		double d = (f - at) / width;
		return 1 / (1 + d * d);
	}

	/** Гласные а о у э и ы: три форманты */
	private static final double[][] VOWELS = {{730, 1150, 2500}, {520, 900, 2450}, {340, 720, 2350}, {500, 1750, 2500}, {300, 2200, 2900}, {330, 1500, 2350}};

	/**
	 * Искусственная фраза, похожая на речь больше, чем speech: слоги с разными гласными и согласными, слова, паузы, шум комнаты.
	 * По ней меряется разборчивость, потому что у ровного тона портить нечего.
	 */
	public static short[] phrase(double seconds, double db, double pitch, long seed) {
		Random random = new Random(seed);
		int n = (int) (seconds * RATE), at = RATE / 5, syllable = 0;
		double[] x = new double[n];
		double phase = 0;
		double[] was = VOWELS[0];
		while (at < n - RATE / 2) {
			int kind = random.nextInt(4), first = RATE * (kind == 3 ? 55 : 80 + random.nextInt(30)) / 1000, sound = RATE * (120 + random.nextInt(80)) / 1000;
			Dsp.Biquad high = Dsp.Biquad.high(RATE, kind == 0 ? 3800 : 2200, .7), low = Dsp.Biquad.low(RATE, kind == 0 ? 8000 : 4500, .7);
			double[] vowel = VOWELS[random.nextInt(VOWELS.length)];
			for (int i = 0; i < first; i++) {      // с, ш, взрыв после паузы или носовой
				double hiss = low.run(high.run(random.nextGaussian())), edge = Math.min(1, Math.min(i, first - 1 - i) / (.006 * RATE));
				phase += pitch / RATE;
				x[at + i] += kind < 2 ? hiss * .55 * edge : kind == 2 ? i < first * 3 / 4 ? 0 : hiss * 1.1 * Math.exp(-(i - first * .75) / (.006 * RATE))
						: .5 * edge * Math.sin(2 * Math.PI * 2 * phase);
			}
			at += first;
			double stress = .6 + .4 * random.nextDouble();
			for (int i = 0; i < sound; i++) {
				double t = at / (double) n, glide = Math.min(1, i / (.045 * RATE)), f0 = pitch * (1.12 - .2 * t + .05 * Math.sin(at * 9. / RATE)), y = 0;
				phase += f0 / RATE;
				for (int k = 1; k * f0 < 4600; k++) {
					double f = k * f0;
					y += Math.sin(2 * Math.PI * k * phase) / Math.sqrt(k) * (peak(f, was[0] + (vowel[0] - was[0]) * glide, 90)
							+ .6 * peak(f, was[1] + (vowel[1] - was[1]) * glide, 120) + .3 * peak(f, was[2] + (vowel[2] - was[2]) * glide, 180));
				}
				x[at++] += y * stress * Math.min(1, Math.min(i, sound - 1 - i) / (.012 * RATE));
			}
			was = vowel;
			at += ++syllable % 3 == 0 ? RATE * (90 + random.nextInt(160)) / 1000 : 0;
		}
		double sum = 0;
		for (double v : x) {
			sum += v * v;
		}
		double gain = Dsp.gain(db) / Math.sqrt(sum / n), room = Dsp.gain(-62);
		short[] out = new short[n];
		for (int i = 0; i < n; i++) {
			out[i] = Dsp.clip((x[i] * gain + random.nextGaussian() * room) * 32768);
		}
		return out;
	}

	/** Середины полос речи, по пол-октавы */
	private static final double[] BANDS = {300, 425, 600, 850, 1200, 1700, 2400, 3400};
	private static final int STEP = RATE / 100, SPAN = 38;

	/** Огибающие по полосам, шаг 10 мс */
	private static double[][] envelopes(short[] x) {
		double[][] out = new double[BANDS.length][x.length / STEP];
		for (int b = 0; b < BANDS.length; b++) {
			Dsp.Biquad one = Dsp.Biquad.band(RATE, BANDS[b], 2.9), two = Dsp.Biquad.band(RATE, BANDS[b], 2.9);
			for (int i = 0; i < out[b].length * STEP; i++) {
				double y = two.run(one.run(x[i] / 32768.0));
				out[b][i / STEP] += y * y / STEP;
			}
			for (int i = 0; i < out[b].length; i++) {
				out[b][i] = Math.sqrt(out[b][i]);
			}
		}
		return out;
	}

	/**
	 * Разборчивость 0..1 по образцу STOI: насколько громкость каждой полосы речи движется так же, как в чистом голосе, кусками по 380 мс.
	 * Выше .75 слова понятны почти все, около .6 - фразы с потерями, ниже .45 - каша. Это оценка, а не человек.
	 */
	public static double clarity(short[] clean, short[] heard) {
		double[][] a = envelopes(clean), b = envelopes(heard);
		double best = 0;
		for (int late = 0; late <= 4; late++) {
			double sum = 0;
			int count = 0;
			for (int from = 0; from + SPAN + late < a[0].length; from += SPAN / 4) {
				double loud = 0;
				for (double[] band : a) {
					for (int i = from; i < from + SPAN; i++) {
						loud += band[i] * band[i] / SPAN;
					}
				}
				if (Dsp.db(loud) < -40) {
					continue;      // тишина ничего не говорит о словах
				}
				for (int k = 0; k < BANDS.length; k++) {
					sum += alike(a[k], b[k], from, late);
					count++;
				}
			}
			best = Math.max(best, sum / Math.max(1, count));
		}
		return best;
	}

	private static double alike(double[] a, double[] b, int from, int late) {
		double power = 1e-20, other = 1e-20, ma = 0, mb = 0;
		for (int i = from; i < from + SPAN; i++) {
			power += a[i] * a[i];
			other += b[i + late] * b[i + late];
		}
		double[] y = new double[SPAN];
		double gain = Math.sqrt(power / other);
		for (int i = 0; i < SPAN; i++) {      // как в STOI: выброс помехи считается не больше чем +15 дБ к самому голосу
			y[i] = Math.min(b[from + i + late] * gain, a[from + i] * 6.6);
			ma += a[from + i] / SPAN;
			mb += y[i] / SPAN;
		}
		double ab = 0, aa = 1e-20, bb = 1e-20;
		for (int i = 0; i < SPAN; i++) {
			double p = a[from + i] - ma, q = y[i] - mb;
			ab += p * q;
			aa += p * p;
			bb += q * q;
		}
		return ab / Math.sqrt(aa * bb);
	}

	/** Фильтр, как его видит проверка: можно подставить прежний */
	public interface Radio {
		short[] run(short[] pcm, float jam, float him);
	}

	/** Образцы на слух и числа рядом */
	public static void samples(java.io.File folder, java.util.function.Supplier<Radio> radio) throws java.io.IOException {
		folder.mkdirs();
		short[] said = phrase(9, -24, 128, 7);
		wav(new java.io.File(folder, "0-микрофон.wav"), said);
		Object[][] cases = {{"1-чисто", 0f, 0f}, {"2-граница-связи", Jam.haze(true, true, 100, true), 0f}, {"3-он-в-12-блоках", 0f, .6f}, {"4-он-вплотную", 0f, .92f}};
		for (Object[] c : cases) {
			short[] y = radio.get().run(said, (float) c[1], (float) c[2]);
			wav(new java.io.File(folder, c[0] + ".wav"), y);
			short[] empty = radio.get().run(new short[RATE * 4], (float) c[1], (float) c[2]);
			System.out.printf("%-18s погода %.2f, он %.2f: разборчивость %.3f, речь %.1f дБ, шум в тишине %.1f дБ%n", c[0], c[1], c[2], clarity(said, y),
					Dsp.db(y, 0, y.length), Dsp.db(empty, RATE, empty.length));
		}
	}

	/** Сколько стоит кадр 20 мс: пятеро говорят, каждого слышат четверо, он рядом */
	public static String speed(java.util.function.Supplier<Radio> radio, float him) {
		short[] said = phrase(4, -24, 128, 3);
		List<Radio> links = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			links.add(radio.get());
		}
		List<Double> times = new ArrayList<>();
		for (int round = 0; round < 4; round++) {
			times.clear();
			for (int at = 0; at + Dsp.FRAME <= said.length; at += Dsp.FRAME) {
				short[] frame = java.util.Arrays.copyOfRange(said, at, at + Dsp.FRAME);
				long from = System.nanoTime();
				for (Radio link : links) {
					link.run(frame, .3f, him);
				}
				times.add((System.nanoTime() - from) / 1e6);
			}
		}
		times.sort(null);
		return String.format(java.util.Locale.ROOT, "20 каналов, он %.1f, на кадр 20 мс: обычно %.2f мс, худший из ста %.2f мс", him, times.get(times.size() / 2), times.get(times.size() * 99 / 100));
	}

	private static void wav(java.io.File file, short[] x) throws java.io.IOException {
		byte[] raw = new byte[x.length * 2];
		java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(x);
		var format = new javax.sound.sampled.AudioFormat(RATE, 16, 1, true, false);
		javax.sound.sampled.AudioSystem.write(new javax.sound.sampled.AudioInputStream(new java.io.ByteArrayInputStream(raw), format, x.length),
				javax.sound.sampled.AudioFileFormat.Type.WAVE, file);
	}

	private static short[] quiet(double seconds) {
		return new short[(int) (seconds * RATE)];
	}

	private static short[] join(short[]... parts) {
		int n = 0;
		for (short[] p : parts) {
			n += p.length;
		}
		short[] out = new short[n];
		n = 0;
		for (short[] p : parts) {
			System.arraycopy(p, 0, out, n, p.length);
			n += p.length;
		}
		return out;
	}

	private static short[] noisy(short[] x, double db) {
		Random random = new Random(5);
		short[] out = new short[x.length];
		for (int i = 0; i < x.length; i++) {
			out[i] = Dsp.clip(x[i] + random.nextGaussian() * Dsp.gain(db) * 32768);
		}
		return out;
	}

	private static List<Slicer.Cut> slice(short[] x) {
		List<Slicer.Cut> out = new ArrayList<>();
		Slicer slicer = new Slicer(out::add);
		for (int i = 0; i + Dsp.FRAME <= x.length; i += Dsp.FRAME) {
			slicer.push(java.util.Arrays.copyOfRange(x, i, i + Dsp.FRAME));
		}
		slicer.flush();
		return out;
	}

	private static double find(short[] where, short[] what) {
		outer:
		for (int i = 0; i + what.length <= where.length; i++) {
			for (int k = 0; k < what.length; k += 7) {
				if (where[i + k] != what[k]) {
					continue outer;
				}
			}
			return i / (double) RATE;
		}
		throw new AssertionError("кусок не найден в исходном звуке");
	}

	private static void check(boolean ok, String what) {
		if (!ok) {
			throw new AssertionError(what + "\n" + LOG);
		}
	}

	private static void say(String format, Object... args) {
		LOG.append(String.format(java.util.Locale.ROOT, format, args)).append('\n');
	}

	// ---------- проверки ----------

	private static void cuts() {
		// три фразы: внутри второй пауза 250 мс (не рвать), между фразами 800 мс и 1 с (рвать)
		short[] x = noisy(join(quiet(1.0037), speech(1.2, -24, t -> 130, .2), quiet(.8042), speech(.7, -24, t -> 135, .2), quiet(.25), speech(.8, -24, t -> 128, .2),
				quiet(1), speech(1.5, -30, t -> 210, .2), quiet(1)), -62);
		double[][] want = {{1.0037 - .15, 2.2037 + .3}, {3.0079 - .15, 4.7579 + .3}, {5.7579 - .15, 7.2579 + .3}};
		List<Slicer.Cut> cuts = slice(x);
		check(cuts.size() == want.length, "фраз " + cuts.size() + " вместо " + want.length);
		double worst = 0;
		for (int i = 0; i < want.length; i++) {
			short[] pcm = cuts.get(i).pcm();
			double from = find(x, pcm), to = from + pcm.length / (double) RATE;
			say("нарезка %d: %.3f-%.3f с, надо %.3f-%.3f, ошибка %+.0f и %+.0f мс", i + 1, from, to, want[i][0], want[i][1],
					(from - want[i][0]) * 1000, (to - want[i][1]) * 1000);
			worst = Math.max(worst, Math.max(Math.abs(from - want[i][0]), Math.abs(to - want[i][1])));
			Phrases.Result result = Phrases.make(cuts.get(i), new Tone.Base(), SpeechToText.NONE);
			check(result.reject() == null, "хорошую фразу выбросили: " + result.reject());
			edges(result.pcm(), i + 1);
		}
		check(worst <= .030, "границы неточные");
	}

	private static void edges(short[] pcm, int number) {
		int jump = 0, inside = 0, edge = RATE * 15 / 1000;
		for (int i = 1; i < pcm.length; i++) {
			int d = Math.abs(pcm[i] - pcm[i - 1]);
			if (i < edge || i > pcm.length - edge) {
				jump = Math.max(jump, d);
			} else {
				inside = Math.max(inside, d);
			}
		}
		int first = Math.abs(pcm[0]), last = Math.abs(pcm[pcm.length - 1]);
		say("  края %d: первый отсчёт %d, последний %d, скачок у краёв %d, внутри %d; громкость %.1f дБ", number, first, last, jump, inside,
				Dsp.db(pcm, RATE * 15 / 100, pcm.length - RATE * 3 / 10));
		check(first <= 2 && last <= 2 && jump <= inside / 4, "щелчок на краю");
	}

	private static void tornAndLong() {
		// кнопку отпустили посреди слова: последнее слово выбросить, целое оставить
		short[] torn = noisy(join(quiet(.5), speech(1, -24, t -> 130, .2), quiet(.2), speech(.5, -24, t -> 130, .2)), -62);
		List<Slicer.Cut> cuts = slice(torn);
		check(cuts.size() == 1, "оборванная фраза: кусков " + cuts.size());
		double end = find(torn, cuts.getFirst().pcm()) + cuts.getFirst().pcm().length / (double) RATE;
		say("оборвано на 2.20 с (слово с 1.70): фраза кончается на %.2f, целое слово кончилось на 1.50", end);
		check(end >= 1.5 && end <= 1.7, "осталось оборванное слово");
		check(slice(noisy(join(quiet(.5), speech(1, -24, t -> 130, .2)), -62)).isEmpty(), "взял фразу без конца");

		// 11 секунд подряд, паузы по 200 мс: делим по паузам
		short[] w = speech(2, -24, t -> 130, .2), p = quiet(.2);
		cuts = slice(noisy(join(quiet(.5), w, p, w, p, w, p, w, p, w, quiet(1)), -62));
		StringBuilder sizes = new StringBuilder();
		for (Slicer.Cut cut : cuts) {
			double s = cut.pcm().length / (double) RATE;
			sizes.append(String.format(java.util.Locale.ROOT, " %.2f", s));
			check(s >= .5 && s <= 6, "длина " + s);
		}
		say("речь 10.8 с без длинных пауз: куски%s с", sizes);
		check(cuts.size() >= 2, "длинную речь потерял");
		check(slice(noisy(join(quiet(.5), speech(9, -24, t -> 130, .2), quiet(1)), -62)).isEmpty(), "9 секунд без пауз не режутся");

		// пакетов не было 200 мс: пауза внутри фразы, 500 мс: новая фраза
		short[] word = noisy(speech(.8, -24, t -> 130, .2), -62), before = noisy(join(quiet(.3), speech(.8, -24, t -> 130, .2)), -62);
		for (int ms : new int[]{200, 500}) {
			List<Slicer.Cut> out = new ArrayList<>();
			Slicer slicer = new Slicer(out::add);
			slicer.push(before);
			slicer.silence(ms);
			slicer.push(word);
			slicer.silence(400);
			say("чат молчал %d мс: фраз %d", ms, out.size());
			check(out.size() == (ms < 350 ? 1 : 2), "разрыв потока");
		}
	}

	private static void rejects() {
		Random random = new Random(3);
		short[] breath = quiet(1);
		for (int i = 0; i < breath.length; i++) {
			breath[i] = Dsp.clip(random.nextGaussian() * 900 * Math.sin(Math.PI * i / breath.length));
		}
		short[] loud = speech(1, -8, t -> 200, .4);
		for (int i = 0; i < loud.length; i++) {
			loud[i] = Dsp.clip(loud[i] * 4.0);
		}
		short[] click = quiet(1);
		for (int i = 0; i < 1500; i++) {
			click[20000 + i] = Dsp.clip(random.nextGaussian() * 9000 * Math.exp(-i / 300.0));
		}
		for (Object[] c : new Object[][]{{"дыхание", breath}, {"перегруз", loud}, {"щелчок мыши", click}, {"слово 0.1 с", speech(.1, -24, t -> 130, .2)}}) {
			List<Slicer.Cut> cuts = slice(noisy(join(quiet(1), (short[]) c[1], quiet(1)), -62));
			String why = "не дошло до фразы";
			for (Slicer.Cut cut : cuts) {
				why = Phrases.make(cut, new Tone.Base(), SpeechToText.NONE).reject();
			}
			say("брак, %s: %s", c[0], why);
			check(why != null, "взял брак: " + c[0]);
		}
	}

	private static Tone tone(short[] x) {
		List<Slicer.Cut> cuts = slice(noisy(join(quiet(1), x, quiet(1)), -62));
		check(cuts.size() == 1, "фраза распалась на " + cuts.size());
		return Tone.of(cuts.getFirst().pcm(), cuts.getFirst().floor());
	}

	private static void moods() {
		short[] laugh = quiet(0);
		for (int i = 0; i < 6; i++) {
			laugh = join(laugh, speech(.09, -20, t -> 220 - 40 * t, .3), quiet(.1));
		}
		for (double voice : new double[]{120, 215}) {       // мужской и женский
			Tone.Base base = new Tone.Base();
			for (int i = 0; i < 6; i++) {
				base.learn(tone(speech(1.5, -27, t -> voice * (1.08 - .16 * t), .15)), Mood.CALM);
			}
			Object[][] cases = {
					{"ровная фраза", speech(1.5, -27, t -> voice * (1.08 - .16 * t), .15), Mood.CALM},
					{"вопрос", speech(1.2, -26, t -> voice * (t < .7 ? 1 : 1 + 1.5 * (t - .7)), .15), Mood.CALL},
					{"приказ «сюда!»", speech(.9, -17, t -> voice * (1.15 - .2 * t), .3), Mood.COME},
					{"вскрик", speech(.4, -12, t -> voice * 1.75, .5), Mood.SCARED},
					{"долгий крик", speech(1.8, -12, t -> voice * (1.7 - .1 * t), .5), Mood.HELP},
			};
			for (Object[] c : cases) {
				Tone tone = tone((short[]) c[1]);
				Mood mood = tone.mood(base);
				say("%.0f Гц, %-15s -> %-6s тон %.0f Гц (%+.1f пт), конец %+.1f пт, громкость %.1f дБ, размах %.1f, темп %.1f", voice, c[0], mood, tone.pitch(),
						12 * Math.log(tone.pitch() / base.pitch) / Math.log(2), tone.rise(), tone.level(), tone.range(), tone.tempo());
				check(mood == c[2], c[0] + ": " + mood + " вместо " + c[2]);
			}
			Tone tone = tone(laugh);
			say("%.0f Гц, смех            -> %s", voice, tone.mood(base));
			check(tone.mood(base) == Mood.LAUGH, "смех не узнан: " + tone);
		}
	}

	private static void words() {
		check(Keywords.mood("Эй, кто здесь?!") == Mood.CALL && Keywords.mood("идите сюда") == Mood.COME && Keywords.mood("ПОМОГИТЕ, иди сюда") == Mood.HELP
				&& Keywords.mood("эйфория") == null && Keywords.mood(null) == null, "словарь");
		// слова важнее интонации
		Slicer.Cut cut = slice(noisy(join(quiet(1), speech(1.2, -27, t -> 130, .15), quiet(1)), -62)).getFirst();
		check(Phrases.make(cut, new Tone.Base(), pcm -> "Помоги мне").mood() == Mood.HELP, "распознавание не подключилось");
	}

	/** Во сколько дБ фильтр ослабил тон */
	private static double through(double hz, double rate) {
		RadioFilter filter = new RadioFilter(rate, 1);
		short[] x = new short[(int) rate * 2];
		for (int i = 0; i < x.length; i++) {
			x[i] = (short) (3276 * Math.sin(2 * Math.PI * hz * i / rate));
		}
		short[] y = filter.run(x, 0, 0);
		double re = 0, im = 0;
		int from = (int) rate, n = y.length - from;
		for (int i = from; i < y.length; i++) {
			re += y[i] * Math.cos(2 * Math.PI * hz * i / rate);
			im += y[i] * Math.sin(2 * Math.PI * hz * i / rate);
		}
		return 20 * Math.log10(2 * Math.hypot(re, im) / n / 3276);
	}

	private static short[] radio(short[] x, float haze, float him) {
		return new RadioFilter(RATE, 1).run(x, haze, him);
	}

	/** Шипение эфира, пока все молчат, дБ */
	private static double hiss(float haze, float him) {
		return Dsp.db(radio(quiet(4), haze, him), RATE, RATE * 4);
	}

	private static void radio() {
		for (double rate : new double[]{48000, 44100}) {
			double middle = through(1000, rate);
			StringBuilder line = new StringBuilder();
			for (double hz : new double[]{60, 100, 200, 300, 500, 1000, 2000, 3000, 4000, 5000, 8000, 12000}) {
				double db = through(hz, rate) - middle;
				line.append(String.format(java.util.Locale.ROOT, " %.0f:%.1f", hz, db));
				check(hz > 100 && hz < 8000 || db < -20, "полоса: " + hz + " Гц ослаблен только на " + db);
				// с 1.0 рация нарочно поднимает согласные (RadioFilter.consonants): по ним и различают слова. Завалом это не считается, горбом выше 5 дБ - да
				check(hz < 500 || hz > 3000 || db > -2 && db < 5, "середина неровная на " + hz + " Гц: " + db);
			}
			say("рация %.0f Гц, дБ относительно 1 кГц:%s", rate, line);
		}

		// погода и камень: шипит сильнее, слова на месте
		short[] said = phrase(8, -24, 128, 7), high = phrase(8, -30, 215, 11);
		double before = -100;
		for (float haze : new float[]{0, .1f, .225f, .4f, .55f}) {
			double noise = hiss(haze, 0), clear = Math.min(clarity(said, radio(said, haze, 0)), clarity(high, radio(high, haze, 0)));
			say("помехи %.2f: шум %.1f дБ, разборчивость %.2f", haze, noise, clear);
			check(noise > before + 1, "по шуму не понять, где хуже");
			check(clear > (haze == 0 ? .88 : .75), "погода съела слова: " + clear);
			before = noise;
		}

		// он рядом: с каждым шагом голос страннее, шума почти не прибавляется, слова разобрать можно
		double last = 1, calm = hiss(0, 0);
		for (float him : new float[]{0, .3f, .55f, .75f, .95f}) {
			double clear = Math.min(clarity(said, radio(said, 0, him)), clarity(high, radio(high, 0, him))), noise = hiss(0, him);
			say("он рядом %.2f (%.0f блоков): разборчивость %.2f, шум в тишине %+.1f дБ", him, 30 * (1 - him), clear, noise - calm);
			check(clear < last + .005, "ближе, а слышно чище");
			check(clear > .62, "рядом с ним слов не разобрать: " + clear);
			check(noise - calm < 12, "вместо страха белый шум");      // в 1.0 было +16
			last = clear;
		}
		check(last < .85, "рядом с ним рация звучит как обычно: " + last);

		// шум комнаты: в паузах рация его глушит, а не вытягивает
		short[] room = noisy(quiet(6), -52);
		double pumped = Dsp.db(radio(room, 0, 0), RATE * 3, RATE * 6);
		say("комната -52 дБ в паузе: из рации %.1f дБ", pumped);
		check(pumped < -46, "паузы шумят: " + pumped);
		say("%s", speed(() -> new RadioFilter(RATE, 1)::run, .9f));
	}
}
