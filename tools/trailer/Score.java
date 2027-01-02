import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Музыка трейлера: всё синтезировано здесь, чужих записей нет. java Score.java events.txt out.wav секунд
 * note t нота громкость [сбой в центах] | hit t громкость [высота] | drone t0 t1 громкость | bow t0 t1 нота громкость | rise t0 t1 громкость | click t громкость | static t0 t1 громкость | wind t0 t1 громкость
 * play t имя громкость [с какой секунды] [сколько] [скорость] [вход] [выход] - живая запись из lib.tsv | jingle t0 t1 доля громкость (живые бубенцы на каждую долю)
 * bells t0 t1 доля громкость (бубенцы) | ost t0 t1 доля нота громкость (низкие струнные восьмыми, разгоняются) | drum t громкость (большой барабан с комнатой)
 * braam t громкость нота (на 3 октавы ниже) | suck t длина громкость (кончается в t) | pulse t0 t1 доля громкость | shrill t0 t1 нота громкость */
public class Score {
	static final int R = 48000;
	static float[] l, r, wetL, wetR;
	static final Random RND = new Random(24);

	static double freq(String name) {
		int n = "C D EF G A B".indexOf(name.charAt(0)), i = 1;
		if (name.charAt(i) == '#') { n++; i++; } else if (name.charAt(i) == 'b') { n--; i++; }
		return 440 * Math.pow(2, (n - 9 + 12 * (name.charAt(i) - '4')) / 12.0);
	}

	static void put(int i, double a, double pan, double wet) {
		if (i < 0 || i >= l.length) return;
		double gl = Math.cos((pan + 1) * Math.PI / 4), gr = Math.sin((pan + 1) * Math.PI / 4);
		l[i] += a * gl; r[i] += a * gr; wetL[i] += a * wet * gl; wetR[i] += a * wet * gr;
	}

	/** Язычок шкатулки: щипок, стеклянные призвуки, чуть плывёт */
	static void note(double t, double f, double g, double pan) {
		// живая рука: чуть другая сила и строй у каждой ноты, язычок дребезжит
		f *= Math.pow(2, (RND.nextDouble() - .5) * 14 / 1200); g *= .84 + RND.nextDouble() * .32;
		double[] part = {1, 1.004, 2.76, 3.01, 5.43, 8.9}, amp = {.8, .3, .17, .1, .17, .07}, fall = {1.3, 1.9, .5, .55, .2, .07};
		double buzz = .10 + RND.nextDouble() * .08;
		int from = (int) (t * R);
		for (int i = 0; i < R * 4; i++) {
			double s = i / (double) R, a = 0;
			for (int k = 0; k < part.length; k++) a += amp[k] * Math.exp(-s / fall[k]) * Math.sin(2 * Math.PI * f * part[k] * s * (1 + .0006 * Math.sin(s * 9)));
			a += Math.exp(-s / .004) * (RND.nextDouble() - .5) * .7 + buzz * Math.exp(-s / .12) * Math.signum(Math.sin(2 * Math.PI * f * s)) * Math.abs(Math.sin(2 * Math.PI * f * 3 * s));
			put(from + i, a * g * Math.min(1, i / 60.0) * .3, pan, .9);
		}
	}

	static void hit(double t, double g, double h) {
		double phase = 0, low = 0;
		for (int i = 0; i < R * 3; i++) {
			double s = i / (double) R;
			phase += 2 * Math.PI * h * (34 + 62 * Math.exp(-s / .06)) / R;
			low += .045 * ((RND.nextDouble() * 2 - 1) - low);
			double a = Math.tanh(1.7 * Math.sin(phase) * Math.exp(-s * h / .7)) * .8 + low * 2.6 * h * Math.exp(-s / .13);
			put((int) (t * R) + i, a * g * .75, 0, .35);
		}
	}

	static double env(double t, double a, double b, double in, double out) { return Math.min(1, Math.max(0, Math.min((t - a) / in, (b - t) / out))); }

	static void drone(double a, double b, double g) {
		double[] f = {36.71, 36.95, 55.06, 73.2, 73.9};
		double[] ph = new double[f.length]; double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
		for (int i = (int) (a * R); i < b * R; i++) {
			double t = i / (double) R, s1 = 0, s2 = 0;
			for (int k = 0; k < f.length; k++) {
				ph[k] = (ph[k] + f[k] / R) % 1;
				double saw = ph[k] * 2 - 1;
				if (k % 2 == 0) s1 += saw; else s2 += saw;
			}
			double c = .018 + .009 * Math.sin(t * .37) + .005 * Math.sin(t * 1.13);   // не ниже нуля: иначе фильтр идёт вразнос
			x1 += c * (s1 - x1); y1 += c * (x1 - y1); x2 += c * (s2 - x2); y2 += c * (x2 - y2);
			double e = env(t, a, b, 3, .05) * g;
			put(i, y1 * e * .11, -.5, .3); put(i, y2 * e * .11, .5, .3);
		}
	}

	/** Смычок по железу: высокий тон, который не стоит на месте */
	static void bow(double a, double b, double f, double g) {
		double p1 = 0, p2 = 0, n = 0;
		for (int i = (int) (a * R); i < b * R; i++) {
			double t = i / (double) R, k = (t - a) / (b - a);
			n += .002 * ((RND.nextDouble() * 2 - 1) - n);
			double w = f * (1 + .03 * k + n * .5);
			p1 += 2 * Math.PI * w / R; p2 += 2 * Math.PI * w * 1.0595 / R;
			double v = (Math.sin(p1) + .5 * Math.sin(2 * p1 + 1) + .8 * k * Math.sin(p2)) * (.7 + .3 * Math.sin(t * 27 + n * 90));
			put(i, v * g * k * k * env(t, a, b, .5, .02) * .16, Math.sin(t * .8) * .5, .8);
		}
	}

	static void rise(double a, double b, double g) {
		double lo = 0, band = 0;
		for (int i = (int) (a * R); i < b * R; i++) {
			double t = i / (double) R, k = (t - a) / (b - a), f = 2 * Math.sin(Math.PI * (120 + 2600 * k * k) / R);
			lo += f * band; double high = (RND.nextDouble() * 2 - 1) - lo - .35 * band; band += f * high;
			put(i, band * g * k * k * .3, (RND.nextDouble() - .5) * .2, .4);
		}
	}

	/** Медный рёв: стая расстроенных пил, фильтр распахивается и закрывается */
	static void braam(double t, double g, double f) {
		double[] mul = {1, 1.006, .994, 1.5, 2.003, .5}; double[] ph = new double[6], lp = new double[4];
		for (int i = 0; i < R * 4; i++) {
			double s = i / (double) R, a = 0, b = 0, e = Math.min(1, s / .03) * Math.exp(-s / 1.15), c = .02 + .16 * Math.min(1, s / .12) * Math.exp(-s / .7);
			for (int k = 0; k < 6; k++) { ph[k] = (ph[k] + f * mul[k] * (1 - .012 * s) / R) % 1; double v = ph[k] * 2 - 1; if (k % 2 == 0) a += v; else b += v; }
			a = Math.tanh(a * 1.1); b = Math.tanh(b * 1.1);
			lp[0] += c * (a - lp[0]); lp[1] += c * (lp[0] - lp[1]); lp[2] += c * (b - lp[2]); lp[3] += c * (lp[2] - lp[3]);
			put((int) (t * R) + i, lp[1] * e * g * .42, -.45, .5); put((int) (t * R) + i, lp[3] * e * g * .42, .45, .5);
		}
	}

	/** Удар задом наперёд: воздух всасывает к моменту t */
	static void suck(double t, double len, double g) {
		double x = 0, y = 0; int n = (int) (len * R);
		for (int i = 0; i < n; i++) {
			double k = i / (double) n; x += (.02 + .3 * k * k) * ((RND.nextDouble() * 2 - 1) - x); y += .012 * (x - y);
			put((int) ((t - len) * R) + i, (x - y) * Math.pow(k, 4) * Math.min(1, (n - i) / 300.0) * g * .55, Math.sin(k * 9) * .4, .3);
		}
	}

	/** Сердце: два глухих толчка на долю */
	static void pulse(double a, double b, double beat, double g) {
		for (double t = a; t < b - .05; t += beat) for (int k = 0; k < 2; k++) {
			double ph = 0;
			for (int i = 0; i < R * .35; i++) { double s = i / (double) R; ph += 2 * Math.PI * (44 + 50 * Math.exp(-s / .025)) / R; put((int) ((t + k * beat * .28) * R) + i, Math.tanh(2 * Math.sin(ph) * Math.exp(-s / .085)) * g * (k == 0 ? .6 : .36), 0, .06); }
		}
	}

	/** Стая смычков: полутоновый кластер дрожит всё чаще и лезет вверх */
	static void shrill(double a, double b, double f, double g) {
		double[] ph = new double[7]; double lo = 0, lo2 = 0;
		for (int i = (int) (a * R); i < b * R; i++) {
			double t = i / (double) R, k = (t - a) / (b - a), s1 = 0, s2 = 0;
			for (int j = 0; j < 7; j++) {
				ph[j] = (ph[j] + f * Math.pow(2, (j * 1.02 + k * 5 + .12 * Math.sin(t * (4 + j) + j)) / 12) / R) % 1;
				double v = (ph[j] * 2 - 1) * (.6 + .4 * Math.sin(t * 2 * Math.PI * (7 + 7 * k + j * .3) + j)); if (j % 2 == 0) s1 += v; else s2 += v;
			}
			lo += .22 * (s1 - lo); lo2 += .22 * (s2 - lo2); double e = env(t, a, b, .3, .015) * g * (.15 + .85 * k * k) * .24;
			put(i, lo * e, -.6, .7); put(i, lo2 * e, .6, .7);
		}
	}

	/** Бубенцы упряжки: горсть мелких колокольчиков на каждую долю, на слабую тише */
	static void bells(double a, double b, double beat, double g) {
		int k = 0;
		for (double t = a; t < b - .05; t += beat / 2, k++) {
			double loud = g * (k % 2 == 0 ? 1 : .45) * (.85 + RND.nextDouble() * .3) * Math.min(1, (t - a) / .6 + .25);
			for (int j = 0; j < 9; j++) {
				double f = 4200 + RND.nextDouble() * 5200, at = t + RND.nextDouble() * .028, fall = .05 + RND.nextDouble() * .09, ph = RND.nextDouble() * 6, pan = (RND.nextDouble() - .5) * 1.2;
				for (int i = 0; i < R * .35; i++) { double s = i / (double) R; put((int) (at * R) + i, Math.sin(ph + 2 * Math.PI * f * s) * Math.exp(-s / fall) * Math.min(1, i / 30.0) * loud * .028, pan, .25); }
			}
		}
	}

	/** Низкие струнные восьмыми: корень, корень, терция, корень, квинта... Фильтр раскрывается к концу */
	static void ost(double a, double b, double beat, double f, double g) {
		int[] step = {0, 0, 3, 0, 7, 0, 3, 2}; int k = 0;
		for (double t = a; t < b - .03; t += beat / 2, k++) {
			double w = f * Math.pow(2, step[k % 8] / 12.0), open = (t - a) / (b - a), x = 0, y = 0, u = 0, v = 0; double[] ph = {RND.nextDouble(), RND.nextDouble(), RND.nextDouble()};
			double c = .05 + .13 * open, loud = g * (k % 4 == 0 ? 1 : .72) * (.55 + .45 * open);
			for (int i = 0; i < R * beat * .62; i++) {
				double s = i / (double) R; for (int j = 0; j < 3; j++) ph[j] = (ph[j] + w * (1 + (j - 1) * .004) / R) % 1;
				double l1 = ph[0] + ph[1] - 1, r1 = ph[1] + ph[2] - 1, cut = c * (.35 + .65 * Math.exp(-s / .09));
				x += cut * (l1 - x); y += cut * (x - y); u += cut * (r1 - u); v += cut * (u - v);
				double e = Math.min(1, s / .006) * Math.exp(-s / (beat * .3)) * loud * .34;
				put((int) (t * R) + i, y * e, -.45, .3); put((int) (t * R) + i, v * e, .45, .3);
			}
		}
	}

	static final Map<String, float[]> LIB = new HashMap<>();

	/** Живая запись, стерео 48 кГц. Пути лежат в lib.tsv рядом со скриптом */
	static float[] lib(String name) {
		return LIB.computeIfAbsent(name, key -> {
			try {
				String path = Files.readAllLines(Path.of("tools/trailer/lib.tsv")).stream().filter(x -> x.startsWith(key + "\t")).findFirst().orElseThrow(() -> new IllegalArgumentException("нет записи " + key)).split("\t")[1];
				byte[] raw = new ProcessBuilder("ffmpeg", "-nostdin", "-v", "error", "-i", path, "-ac", "2", "-ar", "" + R, "-f", "f32le", "-").redirectError(ProcessBuilder.Redirect.INHERIT).start().getInputStream().readAllBytes();
				if (raw.length < 400) throw new IllegalArgumentException("не читается запись " + key + ": " + path);
				float[] x = new float[raw.length / 4]; java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(x);
				float top = 1e-6f; for (float v : x) top = Math.max(top, Math.abs(v));
				for (int i = 0; i < x.length; i++) x[i] /= top;      // у записей разная громкость: ноль дБ у всех
				return x;
			} catch (IOException e) { throw new UncheckedIOException(e); }
		});
	}

	static void play(double t, String name, double g, double from, double len, double rate, double in, double out) {
		float[] x = lib(name); int n = x.length / 2;
		double all = Math.min(len <= 0 ? 1e9 : len, (n / (double) R - from) / rate - .01);
		for (int i = 0; i < all * R; i++) {
			int at = (int) (t * R) + i; if (at < 0) continue; if (at >= l.length) break;
			double s = i / (double) R, pos = (from + s * rate) * R, e = g * Math.min(1, s / Math.max(.002, in)) * Math.min(1, (all - s) / Math.max(.002, out)); int k = (int) pos; double f = pos - k;
			if (k * 2 + 3 >= x.length) break;
			l[at] += (x[k * 2] * (1 - f) + x[k * 2 + 2] * f) * e; r[at] += (x[k * 2 + 1] * (1 - f) + x[k * 2 + 3] * f) * e;
		}
	}

	static void jingle(double a, double b, double beat, double g) {
		int k = 0;
		for (double t = a; t < b - .05; t += beat, k++) play(t + (RND.nextDouble() - .5) * .012, "jin3", g * (k % 2 == 0 ? 1 : .6) * (.85 + RND.nextDouble() * .3), 0, 0, .94 + RND.nextDouble() * .12, .002, .1);
	}

	static double arg(String[] p, int i, double or) { return p.length > i ? Double.parseDouble(p[i]) : or; }

	static void drum(double t, double g) {
		double ph = 0, n = 0;
		for (int i = 0; i < R * 1.2; i++) {
			double s = i / (double) R; ph += 2 * Math.PI * (52 + 75 * Math.exp(-s / .03)) / R; n += .12 * ((RND.nextDouble() * 2 - 1) - n);
			put((int) (t * R) + i, (Math.tanh(2.2 * Math.sin(ph) * Math.exp(-s / .2)) * .75 + n * 1.6 * Math.exp(-s / .045)) * g * .62, 0, .45);
		}
	}

	static void click(double t, double g) {
		double v = .7 + RND.nextDouble() * .5, low = 0;
		for (int i = 0; i < R / 40; i++) {
			double s = i / (double) R;
			low += .5 * ((RND.nextDouble() * 2 - 1) - low);
			put((int) (t * R) + i, (low * Math.exp(-s / .0022) + .35 * Math.sin(2 * Math.PI * 1900 * v * s) * Math.exp(-s / .003)) * g * .35, -.25, .08);
		}
	}

	static void hiss(double a, double b, double g) {
		double x = 0, y = 0, gate = 1;
		for (int i = (int) (a * R); i < b * R; i++) {
			double t = i / (double) R, n = RND.nextDouble() * 2 - 1;
			x += .35 * (n - x); y += .05 * (x - y);
			if (i % 1600 == 0) gate = .55 + .45 * RND.nextDouble();
			put(i, (x - y) * gate * env(t, a, b, .02, .03) * g * .22, 0, .05);
		}
	}

	/** Ветер: шум через гуляющую полосу, порывами */
	static void wind(double a, double b, double g) {
		double[] lo = new double[2], band = new double[2];
		for (int i = (int) (a * R); i < b * R; i++) {
			double t = i / (double) R, gust = .55 + .28 * Math.sin(t * .83 + 1) + .17 * Math.sin(t * 2.1);
			double f = 2 * Math.sin(Math.PI * (230 + 330 * gust) / R), e = env(t, a, b, .8, .8) * g * gust * .09;
			for (int k = 0; k < 2; k++) {
				lo[k] += f * band[k]; double high = (RND.nextDouble() * 2 - 1) - lo[k] - .3 * band[k]; band[k] += f * high;
				put(i, band[k] * e, k * 1.4 - .7, .1);
			}
		}
	}

	/** Маленький сарай: четыре гребёнки и два фазовых */
	static void room(float[] in, float[] out, int shift) {
		int[] comb = {1687, 1931, 2239, 2473}; double[] sum = new double[in.length];
		for (int c : comb) {
			double[] buf = new double[c + shift]; double low = 0; int p = 0;
			for (int i = 0; i < in.length; i++) { double y = buf[p]; low += .35 * (y - low); buf[p] = in[i] + low * .86; p = (p + 1) % buf.length; sum[i] += y; }
		}
		for (int c : new int[]{347, 113}) {
			double[] buf = new double[c + shift]; int p = 0;
			for (int i = 0; i < sum.length; i++) { double y = buf[p], x = sum[i]; buf[p] = x + y * .6; sum[i] = y - .6 * buf[p]; p = (p + 1) % buf.length; }
		}
		for (int i = 0; i < in.length; i++) out[i] += sum[i] * .16;
	}

	public static void main(String[] a) throws Exception {
		int n = (int) (Double.parseDouble(a[2]) * R);
		l = new float[n]; r = new float[n]; wetL = new float[n]; wetR = new float[n];
		int k = 0;
		for (String line : Files.readAllLines(Path.of(a[0]))) {
			String[] p = line.replaceAll("#(?![0-9]).*", "").trim().split("\\s+");
			if (p[0].isEmpty()) continue;
			double t = Double.parseDouble(p[1]);
			switch (p[0]) {
				case "note" -> note(t, freq(p[2]) * Math.pow(2, (p.length > 4 ? Double.parseDouble(p[4]) : 0) / 1200), Double.parseDouble(p[3]), (k++ % 5 - 2) * .18);
				case "hit" -> hit(t, Double.parseDouble(p[2]), p.length > 3 ? Double.parseDouble(p[3]) : 1);
				case "drone" -> drone(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]));
				case "braam" -> braam(t, Double.parseDouble(p[2]), freq(p[3]) / 8);
				case "suck" -> suck(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]));
				case "pulse" -> pulse(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]));
				case "shrill" -> shrill(t, Double.parseDouble(p[2]), freq(p[3]), Double.parseDouble(p[4]));
				case "bow" -> bow(t, Double.parseDouble(p[2]), freq(p[3]), Double.parseDouble(p[4]));
				case "rise" -> rise(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]));
				case "play" -> play(t, p[2], Double.parseDouble(p[3]), arg(p, 4, 0), arg(p, 5, 0), arg(p, 6, 1), arg(p, 7, .005), arg(p, 8, .05));
				case "jingle" -> jingle(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]));
				case "bells" -> bells(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]));
				case "ost" -> ost(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]), freq(p[4]), Double.parseDouble(p[5]));
				case "drum" -> drum(t, Double.parseDouble(p[2]));
				case "click" -> click(t, Double.parseDouble(p[2]));
				case "static" -> hiss(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]));
				case "wind" -> wind(t, Double.parseDouble(p[2]), Double.parseDouble(p[3]));
				default -> throw new IllegalArgumentException(line);
			}
		}
		room(wetL, l, 0); room(wetR, r, 37);
		byte[] out = new byte[n * 4];
		for (int i = 0; i < n; i++) {
			int x = (int) (Math.tanh(l[i]) * 32000), y = (int) (Math.tanh(r[i]) * 32000);
			out[i * 4] = (byte) x; out[i * 4 + 1] = (byte) (x >> 8); out[i * 4 + 2] = (byte) y; out[i * 4 + 3] = (byte) (y >> 8);
		}
		var format = new javax.sound.sampled.AudioFormat(R, 16, 2, true, false);
		javax.sound.sampled.AudioSystem.write(new javax.sound.sampled.AudioInputStream(new ByteArrayInputStream(out), format, n), javax.sound.sampled.AudioFileFormat.Type.WAVE, new File(a[1]));
	}
}
