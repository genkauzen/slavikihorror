import java.awt.*;
import java.awt.font.TextAttribute;
import java.awt.image.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/** Титры терминала поверх трейлера: печатаются по букве, мигает курсор. java Titles.java titles.txt секунд > rgba (1920x1080, 30 к/с)
 * строка: начало|конец|кегль|x|y|букв в секунду|текст. x = c - по центру. {41} - выделить красным. Моменты букв пишутся в clicks.txt рядом: из них щелчки в Score. */
public class Titles {
	static final int W = 1920, H = 1080, FPS = 30;

	/** Текст без скобок; red - какие буквы выделены */
	record Line(double from, double to, int size, String x, int y, double speed, String text, BitSet red) {
		static Line of(String[] p) {
			StringBuilder clean = new StringBuilder(); BitSet red = new BitSet(); boolean on = false;
			for (char c : p[6].toCharArray()) { if (c == '{') on = true; else if (c == '}') on = false; else { if (on) red.set(clean.length()); clean.append(c); } }
			return new Line(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Integer.parseInt(p[2]), p[3], Integer.parseInt(p[4]), Double.parseDouble(p[5]), clean.toString(), red);
		}

		double at(int i) { return from + i / speed; }
	}

	public static void main(String[] a) throws Exception {
		System.setProperty("java.awt.headless", "true");
		Font mono = Font.createFont(Font.TRUETYPE_FONT, new File("/System/Library/Fonts/Supplemental/PTMono.ttc"));
		List<Line> lines = new ArrayList<>();
		StringBuilder clicks = new StringBuilder();
		for (String s : Files.readAllLines(Path.of(a[0]))) {
			if (s.isBlank() || s.startsWith("#")) continue;
			String[] p = s.split("\\|", 7);
			Line line = Line.of(p);
			lines.add(line);
			for (int i = 0; i < line.text.length(); i++) if (line.text.charAt(i) != ' ') clicks.append(String.format(Locale.ROOT, "click %.3f %.2f%n", line.at(i), line.size > 80 ? .9 : .55));
		}
		Files.writeString(Path.of(a[0]).resolveSibling("clicks.txt"), clicks);
		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_4BYTE_ABGR);
		byte[] raw = ((DataBufferByte) image.getRaster().getDataBuffer()).getData(), out = new byte[raw.length];
		OutputStream to = new BufferedOutputStream(System.out, 1 << 20);
		for (int f = 0; f < Double.parseDouble(a[1]) * FPS; f++) {
			double t = f / (double) FPS;
			Graphics2D g = image.createGraphics();
			g.setComposite(AlphaComposite.Clear); g.fillRect(0, 0, W, H); g.setComposite(AlphaComposite.SrcOver);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			for (Line line : lines) {
				if (t < line.from - .35 || t >= line.to) continue;
				g.setFont(mono.deriveFont(Map.of(TextAttribute.SIZE, (float) line.size, TextAttribute.TRACKING, line.size > 80 ? .12f : .02f)));
				FontMetrics m = g.getFontMetrics();
				int shown = Math.clamp((int) Math.floor((t - line.from) * line.speed) + 1, 0, line.text.length());
				String text = line.text.substring(0, t < line.from ? 0 : shown);
				int x = line.x.equals("c") ? (W - m.stringWidth(line.text)) / 2 : Integer.parseInt(line.x);
				// тень, чтобы читалось и на снегу, и ореол, как у старого экрана
				for (int d = 5; d > 0; d--) { g.setColor(new Color(8, 10, 9, 38)); for (int[] o : new int[][]{{d, d}, {-d, d}, {d, -d}, {-d, -d}, {0, d}, {d, 0}, {0, -d}, {-d, 0}}) g.drawString(text, x + o[0], line.y + o[1]); }
				g.setColor(new Color(236, 224, 186)); g.drawString(text, x, line.y);
				for (int i = line.red.nextSetBit(0); i >= 0 && i < text.length(); i = line.red.nextSetBit(i + 1)) { g.setColor(new Color(226, 74, 52)); g.drawString(text.substring(i, i + 1), x + m.stringWidth(text.substring(0, i)), line.y); }
				boolean typing = shown < line.text.length() || t < line.from;
				if (typing || (int) (t * 2.6) % 2 == 0) { g.setColor(new Color(236, 224, 186, 220)); g.fillRect(x + m.stringWidth(text) + line.size / 8, line.y - (int) (line.size * .72), (int) (line.size * .5), (int) (line.size * .84)); }
			}
			g.dispose();
			for (int i = 0; i < raw.length; i += 4) { out[i] = raw[i + 3]; out[i + 1] = raw[i + 2]; out[i + 2] = raw[i + 1]; out[i + 3] = raw[i]; }
			to.write(out);
		}
		to.flush();
	}
}
