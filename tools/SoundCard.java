import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/**
 * Карточки для видео с выбором звуков: форма волны, начало, конец, паузы внутри.
 * java tools/SoundCard.java список.tsv папка   ; строка списка: номер, название, когда звучит, из чего, файл
 * На каждый звук: номер.png и строка в cards.tsv (номер, файл, длина, x начала волны, пикселей в секунде).
 */
public class SoundCard {
	static final int W = 1920, H = 1080, L = 120, R = 1800, TOP = 400, BOT = 800, SR = 44100;
	static final double LEAD = 1, TAIL = 1;   // тишина до и после, она тоже видна на шкале
	static final Color BG = new Color(0x0E0F11), PANEL = new Color(0x16181B), TEXT = new Color(0xECEAE4), DIM = new Color(0x8D8F92);
	static final Color WAVE = new Color(0xE0A83A), START = new Color(0x5FD08A), END = new Color(0xF0605A);

	public static void main(String[] a) throws Exception {
		List<String[]> rows = new ArrayList<>();
		for (String s : Files.readAllLines(Path.of(a[0]))) if (!s.isBlank()) rows.add(s.split("\t"));
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < rows.size(); i++) out.append(card(rows, i, a[1]));
		Files.writeString(Path.of(a[1], "cards.tsv"), out);
	}

	static float[] load(String file) throws Exception {
		Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-v", "error", "-i", file, "-ac", "1", "-ar", "" + SR, "-f", "f32le", "-")
				.redirectError(ProcessBuilder.Redirect.INHERIT).start();
		FloatBuffer b = ByteBuffer.wrap(p.getInputStream().readAllBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
		float[] x = new float[b.remaining()];
		b.get(x);
		return x;
	}

	/** Куски, где звук слышен: тише -38 дБ от пика дольше 0,25 с считается паузой. */
	static List<double[]> heard(float[] x) {
		int n = SR / 100;
		float top = 0;
		for (float v : x) top = Math.max(top, Math.abs(v));
		List<double[]> r = new ArrayList<>();
		for (int i = 0; i < x.length; i += n) {
			float m = 0;
			for (int k = i; k < Math.min(x.length, i + n); k++) m = Math.max(m, Math.abs(x[k]));
			if (m < top * .0126) continue;
			double from = i / (double) SR, to = Math.min(x.length, i + n) / (double) SR;
			if (!r.isEmpty() && from - r.getLast()[1] < .25) r.getLast()[1] = to;
			else r.add(new double[]{from, to});
		}
		return r;
	}

	static String sec(double t) { return String.format(Locale.ROOT, "%.2f с", t).replace('.', ','); }

	static String card(List<String[]> rows, int at, String dir) throws Exception {
		String[] r = rows.get(at);
		float[] x = load(r[4]);
		double len = x.length / (double) SR, px = (R - L) / (LEAD + len + TAIL), zero = L + LEAD * px;
		List<double[]> parts = heard(x);
		double first = parts.getFirst()[0], last = parts.getLast()[1];
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setColor(BG);
		g.fillRect(0, 0, W, H);

		font(g, Font.BOLD, 130);
		g.setColor(WAVE);
		g.drawString(r[0], L, 190);
		int tx = L + g.getFontMetrics().stringWidth(r[0]) + 50;
		font(g, Font.BOLD, 62);
		g.setColor(TEXT);
		g.drawString(r[1], tx, 140);
		font(g, Font.PLAIN, 34);
		g.setColor(DIM);
		g.drawString(r[2], tx, 192);
		g.drawString("Из чего: " + r[3], L, 268);

		g.setColor(PANEL);
		g.fillRect(L, TOP, R - L, BOT - TOP);
		for (double[] p : parts) {
			g.setColor(new Color(0xE0A83A & 0xFFFFFF | 0x1C000000, true));
			g.fill(new Rectangle2D.Double(zero + p[0] * px, TOP, (p[1] - p[0]) * px, BOT - TOP));
		}
		float top = 0;
		for (float v : x) top = Math.max(top, Math.abs(v));
		int mid = (TOP + BOT) / 2;
		g.setColor(new Color(0x3A3D41));
		g.drawLine(L, mid, R, mid);
		g.setColor(WAVE);
		for (int c = (int) zero; c < zero + len * px; c++) {
			int from = (int) Math.max(0, (c - zero) / px * SR), to = (int) Math.min(x.length, (c + 1 - zero) / px * SR + 1);
			float m = 0;
			for (int k = from; k < to; k++) m = Math.max(m, Math.abs(x[k]));
			int h = (int) (Math.pow(m / top, .7) * (BOT - TOP) * .46);   // тихие места приподняты, чтобы их было видно
			g.drawLine(c, mid - h, c, mid + h);
		}
		font(g, Font.PLAIN, 26);
		for (int i = 1; i < parts.size(); i++) {
			double from = parts.get(i - 1)[1], to = parts.get(i)[0];
			g.setColor(DIM);
			String s = (to - from) * px > 190 ? "пауза " + sec(to - from) : "пауза";
			if ((to - from) * px > 80) center(g, s, zero + (from + to) / 2 * px, mid - 16);
		}
		mark(g, START, zero + first * px, "НАЧАЛО", true);
		mark(g, END, zero + last * px, "КОНЕЦ " + sec(last - first), false);

		font(g, Font.PLAIN, 24);
		g.setColor(DIM);
		double step = len > 5 ? 1 : .5;
		for (double t = 0; t <= len + .01; t += step) {
			g.fill(new Rectangle2D.Double(zero + t * px - 1, BOT, 2, 12));
			center(g, String.format(Locale.ROOT, step < 1 ? "%.1f" : "%.0f", t).replace('.', ','), zero + t * px, BOT + 42);
		}

		int cell = (R - L) / rows.size();
		for (int i = 0; i < rows.size(); i++) {
			g.setColor(i == at ? WAVE : PANEL);
			g.fillRect(L + i * cell, 950, cell - 10, 70);
			font(g, Font.BOLD, 34);
			g.setColor(i == at ? BG : DIM);
			center(g, rows.get(i)[0], L + i * cell + (cell - 10) / 2.0, 997);
		}
		g.dispose();
		javax.imageio.ImageIO.write(img, "png", new File(dir, r[0] + ".png"));
		return String.format(Locale.ROOT, "%s\t%s\t%.4f\t%d\t%.3f%n", r[0], r[4], len, L, px);
	}

	static void mark(Graphics2D g, Color c, double x, String s, boolean left) {
		g.setColor(c);
		g.fill(new Rectangle2D.Double(x - 2, TOP - 20, 4, BOT - TOP + 20));
		font(g, Font.BOLD, 30);
		int w = g.getFontMetrics().stringWidth(s);
		g.drawString(s, (float) (left ? x - w - 14 : x + 14), TOP - 14);
	}

	static void font(Graphics2D g, int style, int size) { g.setFont(new Font("PT Sans", style, size)); }

	static void center(Graphics2D g, String s, double x, double y) {
		g.drawString(s, (float) (x - g.getFontMetrics().stringWidth(s) / 2.0), (float) y);
	}
}
