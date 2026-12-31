import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Подписи к роликам: java tools/Label.java список.tsv папка. Строка: имя, вид (label|card), номер, заголовок, пояснение */
public class Label {
	public static void main(String[] a) throws Exception {
		System.setProperty("java.awt.headless", "true");
		for (String line : Files.readAllLines(Path.of(a[0]))) {
			String[] p = line.split("\t", -1);
			BufferedImage im = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = im.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			Font big = new Font("PT Sans Narrow", Font.BOLD, 1), small = new Font("PT Sans", Font.PLAIN, 1);
			boolean card = p[1].equals("card");
			if (card) {
				g.setColor(new Color(0x0c0d0c));
				g.fillRect(0, 0, 1920, 1080);
			}
			int x = card ? 240 : 64, y = card ? 520 : 64;
			float n = card ? 260 : 84, t = card ? 92 : 46, s = card ? 44 : 30;
			g.setFont(big.deriveFont(n));
			int w = g.getFontMetrics().stringWidth(p[2]);
			int tx = x + w + (card ? 60 : 24);
			g.setFont(small.deriveFont(s));
			int wide = g.getFontMetrics().stringWidth(p[4]);
			g.setFont(big.deriveFont(t));
			wide = Math.max(wide, g.getFontMetrics().stringWidth(p[3]));
			if (!card) {
				g.setColor(new Color(8, 9, 8, 190));
				g.fillRect(x - 24, y - 16, tx - x + wide + 52, 116);
			}
			int base = card ? y + 90 : y + 72;
			g.setColor(new Color(0xd9a441));
			g.setFont(big.deriveFont(n));
			g.drawString(p[2], x, base);
			g.setColor(new Color(0xece9df));
			g.setFont(big.deriveFont(t));
			g.drawString(p[3], tx, card ? base - 90 : base - 30);
			g.setColor(new Color(0xa9a89f));
			g.setFont(small.deriveFont(s));
			g.drawString(p[4], tx, card ? base - 10 : base + 8);
			ImageIO.write(im, "png", new File(a[1], p[0] + ".png"));
		}
	}
}
