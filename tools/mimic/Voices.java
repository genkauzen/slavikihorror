import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

import ru.slaviki.horror.voice.Dsp;
import ru.slaviki.horror.voice.RadioFilter;

/**
 * Дорожка голосов ролика, фильтрами самого мода. Строки: когда|файл|с|по|вид|блоков|сторона -1..1|дБ
 * вид: ya - свой микрофон, near - друг рядом, fake - мимик из темноты, far - настоящий друг издалека, radio - рация.
 */
public class Voices {
	static final int R = Dsp.RATE;

	public static void main(String[] a) throws Exception {
		double length = Double.parseDouble(a[2]);
		double[][] out = new double[2][(int) (length * R) + R];
		for (String line : Files.readAllLines(Path.of(a[0]))) {
			if (line.isBlank() || line.startsWith("#")) {
				continue;
			}
			String[] p = line.split("\\|");
			String kind = p[4];
			double blocks = Double.parseDouble(p[5]), pan = Double.parseDouble(p[6]), db = Double.parseDouble(p[7]);
			short[] x = read(p[1], Double.parseDouble(p[2]), Double.parseDouble(p[3]));
			level(x, kind.equals("fake") || kind.equals("radio") ? -20 : -21);
			int at = (int) (Double.parseDouble(p[0]) * R);
			double[] y = new double[x.length + R];
			if (kind.equals("radio")) {
				RadioFilter radio = new RadioFilter(R, line.hashCode());
				int lead = R * 12 / 100, tail = R / 4;
				short[] air = new short[lead + x.length + tail];
				System.arraycopy(x, 0, air, lead, x.length);
				radio.click(true);
				short[] body = radio.run(Arrays.copyOf(air, lead + x.length + R / 10), .22f);
				radio.click(false);
				short[] end = radio.run(new short[tail], .22f);
				y = new double[body.length + tail];
				for (int i = 0; i < body.length; i++) y[i] = body[i] / 32768.0;
				for (int i = 0; i < tail; i++) y[body.length + i] = end[i] / 32768.0;
				at -= lead;
			} else {
				boolean away = kind.equals("fake") || kind.equals("far");
				Dsp.Biquad l1 = new Dsp.Biquad(), l2 = new Dsp.Biquad();
				double cut = Math.max(900, 14000 * Math.exp(-blocks / 30));      // как в VoiceBank
				l1.setLow(R, cut, Dsp.Biquad.Q1);
				l2.setLow(R, cut, Dsp.Biquad.Q2);
				for (int i = 0; i < x.length; i++) {
					double v = x[i] / 32768.0;
					y[i] = away ? l2.run(l1.run(v)) : v;
				}
				// голосовой чат: до половины дальности громкость полная, дальше ровно падает до нуля
				double range = 48, gain = blocks < range / 2 ? 1 : Math.max(0, 1 - (blocks - range / 2) / (range / 2));
				double wet = kind.equals("ya") ? 0 : away ? .5 : .1;
				y = room(y, wet, gain, line.hashCode());
			}
			double g = Dsp.gain(db), left = g * Math.cos((pan * .8 + 1) * Math.PI / 4) * 1.414, right = g * Math.sin((pan * .8 + 1) * Math.PI / 4) * 1.414;
			for (int i = 0; i < y.length && at + i < out[0].length; i++) {
				if (at + i >= 0) {
					out[0][at + i] += y[i] * left;
					out[1][at + i] += y[i] * right;
				}
			}
		}
		write(a[1], out, (int) (length * R));
	}

	/** Отзвук леса: редкие тихие отражения, гаснут за полсекунды */
	static double[] room(double[] x, double wet, double gain, long seed) {
		Random random = new Random(seed);
		double[] y = new double[x.length];
		for (int i = 0; i < y.length; i++) y[i] = x[i] * gain;
		for (int k = 0; k < 70 && wet > 0; k++) {
			double t = .018 + .5 * random.nextDouble();
			int d = (int) (t * R);
			double g = gain * wet * .3 * Math.exp(-t * 8) * (random.nextBoolean() ? 1 : -1);
			for (int i = d; i < y.length; i++) y[i] += x[i - d] * g;
		}
		return y;
	}

	static void level(short[] x, double want) {
		int hop = R / 100, n = 0;
		double top = 1, sum = 0;
		for (short v : x) top = Math.max(top, Math.abs(v));
		for (int i = 0; i + hop <= x.length; i += hop) {
			double e = 0;
			for (int k = i; k < i + hop; k++) e += (double) x[k] * x[k] / hop;
			if (e > top * top * .001) { sum += e; n++; }
		}
		double gain = Math.min(Dsp.gain(want - Dsp.db(sum / Math.max(1, n) / (32768.0 * 32768))), 26000 / top);
		int in = R * 16 / 1000, end = R * 20 / 1000;
		for (int i = 0; i < x.length; i++) x[i] = Dsp.clip(x[i] * gain * Math.min(1, i / (double) in) * Math.min(1, (x.length - 1 - i) / (double) end));
	}

	/** Через opus, как в голосовом чате */
	static short[] read(String file, double from, double to) throws Exception {
		String cmd = "ffmpeg -nostdin -v error -ss " + from + " -to " + to + " -i '" + file + "' -af highpass=f=75 -ac 1 -ar 48000 -c:a libopus -application voip -b:a 40k -f ogg - | ffmpeg -v error -i - -f s16le -ac 1 -ar 48000 -";
		Process run = new ProcessBuilder("sh", "-c", cmd).redirectError(ProcessBuilder.Redirect.INHERIT).start();
		ByteBuffer b = ByteBuffer.wrap(run.getInputStream().readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
		short[] x = new short[b.remaining() / 2];
		b.asShortBuffer().get(x);
		return x;
	}

	static void write(String file, double[][] y, int n) throws Exception {
		ByteBuffer b = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN);
		for (int i = 0; i < n; i++) for (int c = 0; c < 2; c++) b.putShort(Dsp.clip(Math.tanh(y[c][i]) * 32768));
		var format = new javax.sound.sampled.AudioFormat(R, 16, 2, true, false);
		javax.sound.sampled.AudioSystem.write(new javax.sound.sampled.AudioInputStream(new ByteArrayInputStream(b.array()), format, n), javax.sound.sampled.AudioFileFormat.Type.WAVE, new File(file));
	}
}
