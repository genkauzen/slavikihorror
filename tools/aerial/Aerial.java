import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/** Рисует съёмку парка (gametest Aerial): вид сверху, рельеф, виды под углом. Запуск: tools/aerial/run.sh */
public final class Aerial {
	static int size, low;
	static float[] high;
	static short[] top, side;
	static int[] color, wall;
	static float[] light;

	public static void main(String[] a) throws Exception {
		load(Path.of(a[0]), a[2].split(":"));
		light();
		Path out = Files.createDirectories(Path.of(a[1]));
		for (int i = 3; i < a.length; i++) {
			String[] v = a[i].split(",");
			switch (v[0]) {
				case "top" -> save(top(num(v[2]), num(v[3]), num(v[4]), Integer.parseInt(v[5])), out, v[1]);
				case "plan" -> save(plan(Integer.parseInt(v[2]), Path.of(v[3]), Path.of(v[4])), out, v[1]);
				case "relief" -> save(relief(Integer.parseInt(v[2])), out, v[1]);
				// имя, откуда x,z, высота над землёй, куда x,z, угол обзора, дымка
				case "view" -> save(view(num(v[2]), num(v[3]), num(v[4]), num(v[5]), num(v[6]), num(v[7]), num(v[8])), out, v[1]);
			}
		}
	}

	static double num(String s) { return Double.parseDouble(s); }

	static void save(BufferedImage image, Path out, String name) throws IOException {
		ImageIO.write(image, "png", out.resolve(name + ".png").toFile());
		System.out.println(name + " " + image.getWidth() + "x" + image.getHeight());
	}

	static void load(Path base, String[] jars) throws IOException {
		try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(base + ".bin")), 1 << 20))) {
			size = in.readInt();
			low = in.readInt();
			high = new float[size * size];
			top = new short[size * size];
			side = new short[size * size];
			byte[] raw = new byte[size * size * 2];
			for (int k = 0; k < 3; k++) {
				in.readFully(raw);
				for (int i = 0; i < size * size; i++) {
					short v = (short) (raw[i * 2] << 8 | raw[i * 2 + 1] & 255);
					if (k == 0) high[i] = v; else if (k == 1) top[i] = v; else side[i] = v;
				}
			}
		}
		List<String> names = Files.readAllLines(Path.of(base + ".txt"));
		color = new int[names.size()];
		wall = new int[names.size()];
		List<ZipFile> zips = new ArrayList<>();
		for (String jar : jars) if (jar.endsWith(".jar")) zips.add(new ZipFile(jar));
		for (int i = 0; i < color.length; i++) {
			String[] p = names.get(i).split(" ");
			String[] id = p[0].split(":");
			int map = Integer.parseInt(p[1], 16);
			color[i] = pick(zips, jars, id, map, "_top", "");
			wall[i] = pick(zips, jars, id, map, "_side", "", "_top");
		}
	}

	static int pick(List<ZipFile> zips, String[] jars, String[] id, int map, String... ends) throws IOException {
		String n = id[1];
		if (n.equals("snow") || n.equals("snow_block") || n.equals("powder_snow")) return 0xF4F8FD;
		if (n.equals("water") || n.endsWith("seagrass") || n.startsWith("kelp")) return 0x35566E;
		if (n.endsWith("ice")) return 0xA9C8DE;
		if (n.equals("spruce_leaves")) return 0x3A5A41;
		if (n.endsWith("_leaves")) return 0x56694A;
		if (n.equals("grass_block") || n.contains("grass") || n.contains("fern")) return 0x8B8F6B;
		String bare = n.replaceAll("_(stairs|slab|wall|fence|fence_gate|pane|carpet|button|pressure_plate)$", "");
		if (bare.equals("dirt_path")) return 0xA88B62;
		for (String b : new String[]{n, bare, bare + "s", bare + "_planks", n.replace("_wood", "_log")}) {
			for (String end : ends) {
				String path = "assets/" + id[0] + "/textures/block/" + b + end + ".png";
				InputStream in = null;
				for (ZipFile z : zips) if (z.getEntry(path) != null) { in = z.getInputStream(z.getEntry(path)); break; }
				for (String dir : jars) if (in == null && !dir.endsWith(".jar") && Files.exists(Path.of(dir, path))) in = Files.newInputStream(Path.of(dir, path));
				if (in == null) continue;
				BufferedImage t = ImageIO.read(in);
				long r = 0, g = 0, bl = 0, c = 0;
				for (int x = 0; x < t.getWidth(); x++) for (int y = 0; y < t.getWidth() && y < t.getHeight(); y++) {
					int q = t.getRGB(x, y);
					if (q >>> 24 < 128) continue;
					r += q >> 16 & 255; g += q >> 8 & 255; bl += q & 255; c++;
				}
				if (c > 0) return (int) (r / c) << 16 | (int) (g / c) << 8 | (int) (bl / c);
			}
		}
		return map == 0x7C00 ? 0x3A5A41 : map;      // цвет растений на карте игры ядовито-зелёный
	}

	static float h(int x, int z) {
		return high[Math.clamp(z, 0, size - 1) * size + Math.clamp(x, 0, size - 1)];
	}

	/** Низкое зимнее солнце с северо-запада: тени по высотам и мягкая темнота в ямах */
	static void light() {
		light = new float[size * size];
		float[] soft = blur(high, 6), wide = blur(high, 40);
		IntStream.range(0, size).parallel().forEach(z -> {
			for (int x = 0; x < size; x++) {
				float y = h(x, z), sun = 1;
				for (float d = 1; d < 70; d += d < 12 ? 1 : 2) {
					float over = h(Math.round(x - d * .8f), Math.round(z - d * .6f)) - (y + d * .62f);
					if (over > 0) { sun = Math.min(sun, Math.max(0, 1 - over * .8f)); if (sun == 0) break; }
				}
				float slope = (h(x + 1, z) - h(x - 1, z)) * .8f + (h(x, z + 1) - h(x, z - 1)) * .6f;
				float face = Math.clamp(.82f + slope * .16f, .45f, 1.25f);
				float pit = Math.clamp(1 + (y - soft[z * size + x]) * .03f, .7f, 1.1f) * Math.clamp(1 + (y - wide[z * size + x]) * .006f, .82f, 1.1f);
				light[z * size + x] = (.44f + .6f * sun * face) * pit;
			}
		});
	}

	static float[] blur(float[] in, int r) {
		float[] mid = new float[in.length], out = new float[in.length];
		for (int pass = 0; pass < 2; pass++) {
			boolean across = pass == 0;
			float[] from = across ? in : mid, to = across ? mid : out;
			IntStream.range(0, size).parallel().forEach(i -> {
				double sum = 0;
				for (int k = -r; k <= r; k++) sum += from[at(across, i, Math.clamp(k, 0, size - 1))];
				for (int j = 0; j < size; j++) {
					to[at(across, i, j)] = (float) (sum / (2 * r + 1));
					sum += from[at(across, i, Math.min(size - 1, j + r + 1))] - from[at(across, i, Math.max(0, j - r))];
				}
			});
		}
		return out;
	}

	static int at(boolean across, int i, int j) { return across ? i * size + j : j * size + i; }

	/** Свет: солнце тёплое, тень синяя */
	static int lit(int c, float l) {
		float cold = Math.clamp(1 - l, 0, .6f);
		return clip((c >> 16 & 255) * l * (1 - cold * .28f)) << 16 | clip((c >> 8 & 255) * l * (1 - cold * .1f)) << 8 | clip((c & 255) * l * (1 + cold * .22f));
	}

	static int clip(float v) { return Math.clamp(Math.round(v), 0, 255); }

	static int mix(int a, int b, float t) {
		return clip((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t) << 16 | clip((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t) << 8 | clip((a & 255) * (1 - t) + (b & 255) * t);
	}

	/** Снег на хвое тонкий, сверху дерево остаётся тёмным */
	static int cover(int i) {
		int c = color[top[i]];
		int under = color[side[i]];
		return c == 0xF4F8FD && (under == 0x3A5A41 || under == 0x56694A) ? mix(under, c, .42f) : c;
	}

	/** cx, cz - середина, side - сколько блоков, px - сторона картинки */
	static BufferedImage top(double cx, double cz, double span, int px) {
		BufferedImage out = new BufferedImage(px, px, BufferedImage.TYPE_INT_RGB);
		double step = span / px;
		int n = Math.max(1, (int) Math.ceil(step * 1.5));
		IntStream.range(0, px).parallel().forEach(v -> {
			for (int u = 0; u < px; u++) {
				float r = 0, g = 0, b = 0;
				for (int k = 0; k < n * n; k++) {
					int x = (int) Math.floor(cx - span / 2 + (u + (k % n + .5) / n) * step) - low, z = (int) Math.floor(cz - span / 2 + (v + (k / n + .5) / n) * step) - low;
					if (x < 0 || z < 0 || x >= size || z >= size) continue;
					int c = lit(cover(z * size + x), light[z * size + x]);
					r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
				}
				out.setRGB(u, v, clip(r / n / n) << 16 | clip(g / n / n) << 8 | clip(b / n / n));
			}
		});
		return out;
	}

	/** Вид сверху с дорогами и номерами мест. names: строки «id номер название» */
	static BufferedImage plan(int px, Path data, Path names) throws IOException {
		BufferedImage out = top(low + size / 2., low + size / 2., size, px);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		double k = (double) px / size;
		Map<String, String[]> titles = new HashMap<>();
		for (String line : Files.readAllLines(names)) titles.put(line.split(" ")[0], line.split(" ", 3));
		List<String> lines = Files.readAllLines(data);
		for (boolean edge : new boolean[]{true, false}) for (String line : lines) {
			String[] p = line.split(" ");
			if (!p[0].equals("road")) continue;
			float wide = switch (p[1]) { case "HIGHWAY" -> 9; case "DIRT" -> 6; default -> 4; };
			int c = switch (p[1]) { case "HIGHWAY" -> 0xF2C230; case "DIRT" -> 0xC9793A; case "ICE" -> 0x3E8BD8; case "FOREST" -> 0x8C4A1E; default -> 0xC2303A; };
			float[] dash = p[1].equals("PATH") ? new float[]{5, 11} : p[1].equals("FOREST") || p[1].equals("ICE") ? new float[]{18, 10} : null;
			g.setStroke(new java.awt.BasicStroke((edge ? wide + 5 : wide) * px / 4600f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND, 1, edge ? null : dash, 0));
			if (edge && dash != null) continue;
			g.setColor(new Color(edge ? 0x2A2018 : c));
			var path = new java.awt.geom.Path2D.Double();
			for (int i = 2; i < p.length; i++) {
				String[] d = p[i].split(",");
				double x = (num(d[0]) - low) * k, y = (num(d[1]) - low) * k;
				if (i == 2) path.moveTo(x, y); else path.lineTo(x, y);
			}
			g.draw(path);
		}
		g.setColor(new Color(0xF2C230));
		g.setStroke(new java.awt.BasicStroke(px / 700f));
		g.drawRect((int) ((-256 - low) * k), (int) ((-16 - low) * k), (int) (448 * k), (int) (352 * k));
		lines = new ArrayList<>(lines);
		lines.add("place base -32 160 60");
		for (String line : lines) {
			String[] p = line.split(" ");
			if (!p[0].equals("place")) continue;
			String[] t = titles.get(p[1]);
			double x = (num(p[2]) - low) * k, y = (num(p[3]) - low) * k, r = num(p[4]) * k;
			int b = px / 62;
			g.setColor(new Color(255, 255, 255, 210));
			if (!p[1].equals("base")) g.draw(new java.awt.geom.Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
			double cy = p[1].equals("base") ? y - b * .2 : y - r - b * .75;
			Font bold = new Font("Helvetica Neue", Font.BOLD, b * 11 / 20), name = new Font("Helvetica Neue", Font.BOLD, b / 2);
			int w = g.getFontMetrics(name).stringWidth(t[2]);
			double left = x - (w + b * 1.5) / 2;
			g.setColor(new Color(20, 24, 32, 205));
			g.fill(new java.awt.geom.RoundRectangle2D.Double(left, cy - b / 2., w + b * 1.5, b, b, b));
			g.setColor(new Color(p[1].equals("base") ? 0xF2C230 : p[1].startsWith("hutor") ? 0x9FB3C8 : 0xD8453B));
			g.fill(new java.awt.geom.Ellipse2D.Double(left, cy - b / 2., b, b));
			g.setColor(p[1].equals("base") || p[1].startsWith("hutor") ? new Color(0x18202A) : Color.WHITE);
			g.setFont(bold);
			g.drawString(t[1], (float) (left + b / 2. - g.getFontMetrics().stringWidth(t[1]) / 2.), (float) (cy + b * .2));
			g.setColor(Color.WHITE);
			g.setFont(name);
			g.drawString(t[2], (float) (left + b * 1.2), (float) (cy + b * .18));
		}
		g.dispose();
		return out;
	}

	/** Один рельеф: без деревьев и домов, цвет по высоте, горизонтали через 10 блоков */
	static BufferedImage relief(int px) {
		// нижняя огибающая убирает кроны и крыши
		float[] ground = high.clone();
		for (int pass = 0; pass < 2; pass++) {
			float[] from = ground.clone(), to = ground;
			boolean across = pass == 0;
			IntStream.range(0, size).parallel().forEach(i -> {
				for (int j = 0; j < size; j++) {
					float m = 999;
					for (int k = -5; k <= 5; k++) m = Math.min(m, from[at(across, i, Math.clamp(j + k, 0, size - 1))]);
					to[at(across, i, j)] = m;
				}
			});
		}
		float[] g = blur(blur(ground, 4), 4), wide = blur(g, 60);
		BufferedImage out = new BufferedImage(px, px, BufferedImage.TYPE_INT_RGB);
		int[] tone = {0x3F6E8C, 0x7FA08A, 0xB7C39A, 0xDCCF9E, 0xC79F72, 0xA98272, 0xC9C3CF, 0xFFFFFF};
		float[] mark = {60, 66, 76, 92, 112, 140, 175, 215};
		IntStream.range(0, px).parallel().forEach(v -> {
			for (int u = 0; u < px; u++) {
				int x = (int) ((u + .5) * size / px), z = (int) ((v + .5) * size / px), i = z * size + x;
				float y = g[i];
				int k = 0;
				while (k < mark.length - 2 && y > mark[k + 1]) k++;
				int c = mix(tone[k], tone[k + 1], Math.clamp((y - mark[k]) / (mark[k + 1] - mark[k]), 0, 1));
				int xa = Math.max(0, x - 2), xb = Math.min(size - 1, x + 2), za = Math.max(0, z - 2), zb = Math.min(size - 1, z + 2);
				float slope = (g[z * size + xb] - g[z * size + xa]) * .8f + (g[zb * size + x] - g[za * size + x]) * .6f;
				float l = Math.clamp(.86f + slope * .22f, .35f, 1.3f) * Math.clamp(1 + (y - wide[i]) * .008f, .75f, 1.15f);
				float line = Math.floorDiv((int) Math.floor(g[i]), 10) != Math.floorDiv((int) Math.floor(g[z * size + xb]), 10)
						|| Math.floorDiv((int) Math.floor(g[i]), 10) != Math.floorDiv((int) Math.floor(g[zb * size + x]), 10) ? .82f : 1;
				int b = cover(i) == 0x35566E || color[top[i]] == 0xA9C8DE ? 0x4F87AB : c;
				out.setRGB(u, v, lit(b, l * line));
			}
		});
		return out;
	}

	/** Вид с высоты под углом: луч по колонкам, стены настоящие, даль в морозной дымке */
	static BufferedImage view(double ex, double ez, double up, double tx, double tz, double fov, double haze) {
		int w = 2560, hgt = 1440, ss = 2, W = w * ss, H = hgt * ss;
		double ox = ex - low, oz = ez - low, oy = h((int) ox, (int) oz) + up;
		double gx = tx - low, gz = tz - low, gy = h((int) gx, (int) gz);
		double yaw = Math.atan2(gz - oz, gx - ox), far = Math.hypot(gx - ox, gz - oz), pitch = Math.atan2(gy - oy, far);
		double f = W / 2. / Math.tan(Math.toRadians(fov / 2));
		double fx = Math.cos(yaw) * Math.cos(pitch), fy = Math.sin(pitch), fz = Math.sin(yaw) * Math.cos(pitch);
		double rx = -Math.sin(yaw), rz = Math.cos(yaw);
		double ux = -Math.cos(yaw) * Math.sin(pitch), uy = Math.cos(pitch), uz = -Math.sin(yaw) * Math.sin(pitch);
		float peak = 0;
		for (float y : high) peak = Math.max(peak, y);
		final float roof = peak + 1;
		int[] buffer = new int[W * H];
		IntStream.range(0, H).parallel().forEach(v -> {
			for (int u = 0; u < W; u++) {
				double a = (u - W / 2. + .5) / f, b = -(v - H / 2. + .5) / f;
				double dx = fx + rx * a + ux * b, dy = fy + uy * b, dz = fz + rz * a + uz * b, n = Math.sqrt(dx * dx + dy * dy + dz * dz);
				buffer[v * W + u] = ray(ox, oy, oz, dx / n, dy / n, dz / n, roof, haze);
			}
		});
		BufferedImage out = new BufferedImage(w, hgt, BufferedImage.TYPE_INT_RGB);
		for (int v = 0; v < hgt; v++) for (int u = 0; u < w; u++) {
			int r = 0, g = 0, b = 0;
			for (int k = 0; k < ss * ss; k++) {
				int c = buffer[(v * ss + k / ss) * W + u * ss + k % ss];
				r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
			}
			out.setRGB(u, v, r / (ss * ss) << 16 | g / (ss * ss) << 8 | b / (ss * ss));
		}
		return out;
	}

	static int sky(double dy) {
		float t = (float) Math.clamp(dy * 2.6, 0, 1);
		return mix(0xDDE4EC, 0x86A9CF, t);
	}

	static int ray(double ox, double oy, double oz, double dx, double dy, double dz, float roof, double haze) {
		double t = 0;
		if (oy > roof) { if (dy >= 0) return sky(dy); t = (oy - roof) / -dy; }
		double px = ox + dx * t, pz = oz + dz * t;
		int x = (int) Math.floor(px), z = (int) Math.floor(pz), sx = dx > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
		double stepX = Math.abs(1 / dx), stepZ = Math.abs(1 / dz);
		double nx = t + (dx > 0 ? x + 1 - px : px - x) * stepX, nz = t + (dz > 0 ? z + 1 - pz : pz - z) * stepZ;
		boolean alongX = true;
		for (int i = 0; i < 12000; i++) {
			double next = Math.min(nx, nz);
			if (x >= 0 && z >= 0 && x < size && z < size) {
				int at = z * size + x;
				float ground = high[at] + 1;
				double in = oy + dy * t, end = oy + dy * next;
				if (in <= ground && i > 0) {
					// вошли сбоку: стена
					float deep = (float) (ground - in);
					int c = deep < 1 ? cover(at) : wall[side[at]];
					float l = (alongX ? sx > 0 ? .92f : .6f : sz > 0 ? .84f : .55f) * (.55f + .45f * Math.min(1.2f, light[at])) * Math.clamp(1.05f - deep * .035f, .55f, 1);
					return fog(lit(c, l), t, dy, haze);
				}
				if (end <= ground) return fog(lit(cover(at), light[at]), (oy - ground) / -dy, dy, haze);
			} else if (i > 0 && (sx > 0 && x >= size || sx < 0 && x < 0 || sz > 0 && z >= size || sz < 0 && z < 0)) return fog(0xE4EAF1, 1e5, dy, haze);
			if (dy >= 0 && oy + dy * next > roof) return sky(dy);
			t = next;
			if (nx < nz) { nx += stepX; x += sx; alongX = true; } else { nz += stepZ; z += sz; alongX = false; }
		}
		return sky(dy);
	}

	static int fog(int c, double t, double dy, double haze) {
		return mix(c, 0xDDE4EC, (float) (1 - Math.exp(-Math.pow(t / haze, 1.6))));
	}
}
