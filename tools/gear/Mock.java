package ru.slaviki.horror.gear.client;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipFile;

import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;
import org.lwjgl.opengl.CGL;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33C;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.Tape;

/**
 * Экраны приборов картинками, без игры: тот же код рисования, те же шейдеры на настоящей видеокарте (контекст без окна),
 * та же запись кадров. Запуск: tools/gear/screens.sh [картинка вместо мира]
 */
public final class Mock {
	private static final Path RES = Path.of("src/main/resources/assets");
	private static final Map<ResourceLocation, BufferedImage> PICTURES = new HashMap<>();
	private static final int SCALE = 3;
	private static ZipFile game;
	private static Path out;

	// ---------- холст ----------

	private record Glyph(BufferedImage sheet, int x, int y, int w, int h, int up, int advance) {
	}

	private static final Map<Integer, Glyph> GLYPHS = new HashMap<>();

	private static final class Picture implements Canvas {
		final BufferedImage image;
		final JsonObject lang;
		final int w, h;

		Picture(int w, int h, String lang) throws IOException {
			this.w = w;
			this.h = h;
			image = new BufferedImage(w * SCALE, h * SCALE, BufferedImage.TYPE_INT_ARGB);
			this.lang = JsonParser.parseString(Files.readString(RES.resolve("slaviki_gear/lang/" + lang + ".json"))).getAsJsonObject();
		}

		private void blend(int x, int y, int argb) {
			if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) {
				return;
			}
			int a = argb >>> 24, old = image.getRGB(x, y), rgb = 0xFF000000;
			for (int s = 0; s <= 16; s += 8) {
				rgb |= ((argb >> s & 255) * a + (old >> s & 255) * (255 - a)) / 255 << s;
			}
			image.setRGB(x, y, rgb);
		}

		@Override
		public int width() {
			return w;
		}

		@Override
		public int height() {
			return h;
		}

		@Override
		public void rect(int x, int y, int w, int h, int argb) {
			for (int j = y * SCALE; j < (y + h) * SCALE; j++) {
				for (int i = x * SCALE; i < (x + w) * SCALE; i++) {
					blend(i, j, argb);
				}
			}
		}

		@Override
		public void text(String text, float x, float y, int argb, float scale) {
			float at = Math.round(x) * SCALE, top = Math.round(y) * SCALE, k = scale * SCALE;
			for (int code : text.codePoints().toArray()) {
				Glyph g = GLYPHS.get(code);
				if (g == null) {
					at += 4 * k;
					continue;
				}
				for (int j = 0; j < g.h * k; j++) {
					for (int i = 0; i < g.w * k; i++) {
						if (g.sheet.getRGB(g.x + (int) (i / k), g.y + (int) (j / k)) >>> 24 > 100) {
							blend((int) at + i, (int) (top + (7 - g.up) * k) + j, argb);
						}
					}
				}
				at += g.advance * k;
			}
		}

		@Override
		public int textWidth(String text) {
			return text.codePoints().map(code -> GLYPHS.containsKey(code) ? GLYPHS.get(code).advance : 4).sum();
		}

		@Override
		public List<String> wrap(String text, int width) {
			List<String> lines = new ArrayList<>();
			for (String part : text.split("\n", -1)) {
				String line = "";
				for (String word : part.split(" ")) {
					if (!line.isEmpty() && textWidth(line + " " + word) > width) {
						lines.add(line);
						line = word;
					} else {
						line = line.isEmpty() ? word : line + " " + word;
					}
				}
				lines.add(line);
			}
			return lines;
		}

		@Override
		public void picture(ResourceLocation id, int x, int y, int w, int h, float u, float v, int uw, int vh, int tw, int th, int argb) {
			BufferedImage from = PICTURES.computeIfAbsent(id, key -> load(key.getNamespace() + "/" + key.getPath()));
			for (int j = 0; j < h * SCALE; j++) {
				for (int i = 0; i < w * SCALE; i++) {
					float tu = (u + (i + .5f) / (w * SCALE) * uw) / tw, tv = (v + (j + .5f) / (h * SCALE) * vh) / th;
					int c = from.getRGB(Math.floorMod((int) (tu * from.getWidth()), from.getWidth()), Math.floorMod((int) (tv * from.getHeight()), from.getHeight()));
					int tinted = 0;
					for (int s = 0; s <= 24; s += 8) {
						tinted |= (c >>> s & 255) * (argb >>> s & 255) / 255 << s;
					}
					blend(x * SCALE + i, y * SCALE + j, tinted);
				}
			}
		}

		@Override
		public String tr(String key, Object... args) {
			if (!lang.has(key)) {
				throw new IllegalStateException("нет перевода " + key);
			}
			return String.format(lang.get(key).getAsString(), args);
		}

		void save(String name) throws IOException {
			ImageIO.write(image, "png", out.resolve(name + ".png").toFile());
		}
	}

	private static BufferedImage load(String path) {
		try {
			return ImageIO.read(RES.resolve(path).toFile());
		} catch (IOException e) {
			throw new IllegalStateException(path, e);
		}
	}

	private static void font() throws IOException {
		var providers = JsonParser.parseReader(new InputStreamReader(game.getInputStream(game.getEntry("assets/minecraft/font/include/default.json")), StandardCharsets.UTF_8))
				.getAsJsonObject().getAsJsonArray("providers");
		for (var entry : providers) {
			JsonObject p = entry.getAsJsonObject();
			BufferedImage sheet = ImageIO.read(game.getInputStream(game.getEntry("assets/minecraft/textures/" + p.get("file").getAsString().substring(10))));
			var rows = p.getAsJsonArray("chars");
			int cell = sheet.getHeight() / rows.size();
			for (int r = 0; r < rows.size(); r++) {
				int[] codes = rows.get(r).getAsString().codePoints().toArray();
				int cw = sheet.getWidth() / codes.length;
				for (int i = 0; i < codes.length; i++) {
					int wide = 0;
					for (int x = 0; x < cw; x++) {
						for (int y = 0; y < cell; y++) {
							if (sheet.getRGB(i * cw + x, r * cell + y) >>> 24 != 0) {
								wide = x + 1;
							}
						}
					}
					if (codes[i] != 0 && wide > 0) {
						GLYPHS.putIfAbsent(codes[i], new Glyph(sheet, i * cw, r * cell, wide, cell, p.get("ascent").getAsInt(), wide + 1));
					}
				}
			}
		}
	}

	// ---------- видеокарта без окна ----------

	private static void context() {
		PointerBuffer format = BufferUtils.createPointerBuffer(1);
		IntBuffer count = BufferUtils.createIntBuffer(1);
		check(CGL.CGLChoosePixelFormat(BufferUtils.createIntBuffer(4).put(new int[]{CGL.kCGLPFAOpenGLProfile, 0x3200, CGL.kCGLPFAAccelerated, 0}).flip(), format, count) == 0 && format.get(0) != 0, "нет формата");
		PointerBuffer context = BufferUtils.createPointerBuffer(1);
		check(CGL.CGLCreateContext(format.get(0), 0, context) == 0, "нет контекста");
		CGL.CGLSetCurrentContext(context.get(0));
		GL.createCapabilities();
		System.out.println("OpenGL: " + GL33C.glGetString(GL33C.GL_VERSION));
	}

	private static void check(boolean ok, String what) {
		if (!ok) {
			throw new IllegalStateException(what);
		}
	}

	private static int shader(int type, String code) {
		int id = GL33C.glCreateShader(type);
		GL33C.glShaderSource(id, code);
		GL33C.glCompileShader(id);
		check(GL33C.glGetShaderi(id, GL33C.GL_COMPILE_STATUS) == 1, GL33C.glGetShaderInfoLog(id));
		return id;
	}

	private static int texture(BufferedImage image) {
		int w = image.getWidth(), h = image.getHeight();
		ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
		for (int y = h - 1; y >= 0; y--) {
			for (int x = 0; x < w; x++) {
				int c = image.getRGB(x, y);
				pixels.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) 255);
			}
		}
		int id = GL33C.glGenTextures();
		GL33C.glBindTexture(GL33C.GL_TEXTURE_2D, id);
		GL33C.glTexParameteri(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_MIN_FILTER, GL33C.GL_NEAREST);
		GL33C.glTexParameteri(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_MAG_FILTER, GL33C.GL_NEAREST);
		GL33C.glTexImage2D(GL33C.GL_TEXTURE_2D, 0, GL33C.GL_RGBA8, w, h, 0, GL33C.GL_RGBA, GL33C.GL_UNSIGNED_BYTE, pixels.flip());
		return id;
	}

	private static int framebuffer(int texture) {
		int id = GL33C.glGenFramebuffers();
		GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, id);
		GL33C.glFramebufferTexture2D(GL33C.GL_FRAMEBUFFER, GL33C.GL_COLOR_ATTACHMENT0, GL33C.GL_TEXTURE_2D, texture, 0);
		check(GL33C.glCheckFramebufferStatus(GL33C.GL_FRAMEBUFFER) == GL33C.GL_FRAMEBUFFER_COMPLETE, "framebuffer");
		return id;
	}

	/** Настоящий шейдер мода поверх картинки */
	private static BufferedImage effect(String name, BufferedImage world, float noise, float seed) throws IOException {
		int w = world.getWidth(), h = world.getHeight();
		String vertex = new String(game.getInputStream(game.getEntry("assets/minecraft/shaders/program/blit.vsh")).readAllBytes(), StandardCharsets.UTF_8);
		int program = GL33C.glCreateProgram();
		GL33C.glAttachShader(program, shader(GL33C.GL_VERTEX_SHADER, vertex));
		GL33C.glAttachShader(program, shader(GL33C.GL_FRAGMENT_SHADER, Files.readString(RES.resolve("minecraft/shaders/program/slaviki_gear_" + name + ".fsh"))));
		GL33C.glBindAttribLocation(program, 0, "Position");
		GL33C.glLinkProgram(program);
		check(GL33C.glGetProgrami(program, GL33C.GL_LINK_STATUS) == 1, GL33C.glGetProgramInfoLog(program));
		// все uniform из json должны быть в программе, иначе игра ругается в лог
		for (var u : JsonParser.parseString(Files.readString(RES.resolve("minecraft/shaders/program/slaviki_gear_" + name + ".json"))).getAsJsonObject().getAsJsonArray("uniforms")) {
			String uniform = u.getAsJsonObject().get("name").getAsString();
			check(GL33C.glGetUniformLocation(program, uniform) >= 0, name + ": нет uniform " + uniform);
		}
		int source = texture(world);
		int target = framebuffer(texture(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)));
		GL33C.glViewport(0, 0, w, h);
		GL33C.glUseProgram(program);
		GL33C.glBindTexture(GL33C.GL_TEXTURE_2D, source);
		GL33C.glUniformMatrix4fv(GL33C.glGetUniformLocation(program, "ProjMat"), false, new org.joml.Matrix4f().setOrtho(0, w, 0, h, .1f, 1000).get(new float[16]));
		GL33C.glUniform2f(GL33C.glGetUniformLocation(program, "InSize"), w, h);
		GL33C.glUniform2f(GL33C.glGetUniformLocation(program, "OutSize"), w, h);
		GL33C.glUniform1f(GL33C.glGetUniformLocation(program, "Noise"), noise);
		GL33C.glUniform1f(GL33C.glGetUniformLocation(program, "Seed"), seed);
		GL33C.glBindVertexArray(GL33C.glGenVertexArrays());
		GL33C.glBindBuffer(GL33C.GL_ARRAY_BUFFER, GL33C.glGenBuffers());
		GL33C.glBufferData(GL33C.GL_ARRAY_BUFFER, new float[]{0, 0, 500, w, 0, 500, 0, h, 500, w, h, 500}, GL33C.GL_STATIC_DRAW);
		GL33C.glEnableVertexAttribArray(0);
		GL33C.glVertexAttribPointer(0, 3, GL33C.GL_FLOAT, false, 0, 0);
		GL33C.glDrawArrays(GL33C.GL_TRIANGLE_STRIP, 0, 4);
		ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
		GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, target);
		GL33C.glReadPixels(0, 0, w, h, GL33C.GL_BGRA, GL33C.GL_UNSIGNED_BYTE, pixels);
		check(GL33C.glGetError() == 0, "ошибка OpenGL в " + name);
		BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < w * h; i++) {
			result.setRGB(i % w, h - 1 - i / w, 0xFF000000 | (pixels.get(i * 4) & 255) | (pixels.get(i * 4 + 1) & 255) << 8 | (pixels.get(i * 4 + 2) & 255) << 16);
		}
		return result;
	}

	/** Запись: кадры снимаются без ожидания, порядок и картинка не портятся, чужое состояние GL цело */
	private static byte[] record(BufferedImage world) throws IOException, InterruptedException {
		int fbo = framebuffer(texture(world));
		int foreign = GL33C.glGenBuffers();
		GL33C.glBindBuffer(GL33C.GL_PIXEL_PACK_BUFFER, foreign);
		GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, 0);
		byte[] jpeg = null;
		long worst = 0;
		int got = 0, asked = 0;
		try (Grabber grabber = new Grabber(Tape.WIDTH, Tape.HEIGHT)) {
			for (int i = 0; i < 60; i++) {
				long start = System.nanoTime();
				asked += grabber.grab(fbo, world.getWidth(), world.getHeight(), asked) ? 1 : 0;
				Grabber.Shot shot = grabber.poll();
				if (i > 5) {
					worst = Math.max(worst, System.nanoTime() - start);
				}
				if (shot != null) {
					check(shot.tag() == got++, "кадры перепутались");
					jpeg = Jpeg.encode(shot.bgr(), Tape.WIDTH, Tape.HEIGHT, Tape.MAX_FRAME);
				}
				Thread.sleep(8);
			}
			check(GL33C.glGetInteger(GL33C.GL_PIXEL_PACK_BUFFER_BINDING) == foreign && GL33C.glGetInteger(GL33C.GL_FRAMEBUFFER_BINDING) == 0, "испорчено состояние GL");
		}
		GL33C.glBindBuffer(GL33C.GL_PIXEL_PACK_BUFFER, 0);
		check(GL33C.glGetError() == 0 && got > 50, "запись: ошибка GL или мало кадров, " + got);
		// самый тяжёлый кадр - чистый шум
		byte[] noise = new byte[Tape.WIDTH * Tape.HEIGHT * 3];
		new java.util.Random(1).nextBytes(noise);
		int heavy = Jpeg.encode(noise, Tape.WIDTH, Tape.HEIGHT, Tape.MAX_FRAME).length;
		System.out.printf("запись: кадров %d из %d, на кадр в потоке игры не больше %.2f мс, JPEG %d байт, шум %d байт%n", got, asked, worst / 1e6, jpeg.length, heavy);
		return jpeg;
	}

	// ---------- данные для примера ----------

	private static BufferedImage crop(BufferedImage from, int w, int h) {
		BufferedImage to = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		var g = to.createGraphics();
		double k = Math.max((double) w / from.getWidth(), (double) h / from.getHeight());
		int dw = (int) Math.ceil(from.getWidth() * k), dh = (int) Math.ceil(from.getHeight() * k);
		g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(from, (w - dw) / 2, (h - dh) / 2, dw, dh, Color.BLACK, null);
		g.dispose();
		return to;
	}

	private static final MapPaint.Heights LAND = new MapPaint.Heights() {
		private double raw(int x, int z) {
			double r = Math.abs(z - 40 * Math.sin(x / 90.0) - 30 - x * .1);      // река
			double hills = 22 * Math.sin(x / 61.0 + 1) * Math.cos(z / 74.0) + 16 * Math.sin((x + z) / 37.0) + 7 * Math.sin(x / 13.0 - z / 17.0) + 3 * Math.sin(z / 5.0 + x / 7.0);
			double peak = 62 * Math.exp(-((x - 150.0) * (x - 150) + (z + 90.0) * (z + 90)) / 5200);
			return 62 + Math.min(1, r / 60) * (18 + hills) + peak * Math.min(1, r / 40);
		}

		@Override
		public int height(int x, int z) {
			double wander = 210 + 50 * Math.sin(Math.atan2(z >> 4, x >> 4) * 5);
			return Math.hypot((x >> 4) * 16, (z >> 4) * 16 * 1.5) > wander ? UNKNOWN : (int) Math.max(62, raw(x, z));
		}

		@Override
		public boolean water(int x, int z) {
			return raw(x, z) < 63;
		}

		/** Дом буквой Г, сарай и две вышки */
		@Override
		public boolean built(int x, int z) {
			return x >= -8 && x < 9 && z >= -52 && z < -41 || x >= -8 && x < -1 && z >= -41 && z < -34 || x >= 16 && x < 23 && z >= -40 && z < -34
					|| x >= 1 && x < 8 && z >= -113 && z < -106 || x >= 86 && x < 93 && z >= -33 && z < -26;
		}
	};

	private static GearNet.CamInfo cam(int x, int z, float charge, int alarm, float yaw, String kind, String site, int height) {
		return new GearNet.CamInfo(new BlockPos(x, 70 + height, z), true, charge, alarm, yaw, false, kind.equals("store") ? "Сарай" : "", new ru.slaviki.horror.gear.CamSpot(kind, site, height));
	}

	public static void main(String[] args) throws Exception {
		game = new ZipFile(args[0]);
		out = Path.of(args[1]);
		Files.createDirectories(out);
		BufferedImage scene = ImageIO.read(new File(args[2]));
		font();
		context();
		ResourceLocation map = ResourceLocation.fromNamespaceAndPath("mock", "map"), video = ResourceLocation.fromNamespaceAndPath("mock", "video");

		for (int[] size : new int[][]{{480, 270}, {320, 240}}) {
			int w = size[0], h = size[1];
			String lang = w == 480 ? "ru_ru" : "en_us", tail = w == 480 ? "" : "_small";
			var cams = List.of(cam(-5, -48, .87f, -1, 200, "bed", "#home", 0), cam(4, -112, .41f, 7, 75, "radio", "#tower", 21), cam(4, -107, .9f, -1, 0, "stairs", "#tower", 9),
					cam(6, -43, .81f, -1, 180, "generator", "#home", -14), cam(9, -40, .64f, 31, -30, "door", "#home", 0), cam(19, -37, .12f, -1, 120, "store", "#home", 1),
					cam(89, -29, 1, -1, 90, "roof", "#tower", 24), cam(91, -27, 0, -1, -90, "radio", "#tower", 20), cam(-4, -50, .7f, -1, 20, "cellar", "#home", -6),
					cam(-70, 6, .55f, -1, 220, "forest", "", 0), cam(-64, 12, .5f, -1, 160, "water", "", -1));
			var marks = List.of(new GearNet.MarkInfo(-90, -40, w == 480 ? "Старая вышка" : "Old tower", 0xD8503A), new GearNet.MarkInfo(60, 60, w == 480 ? "Дом" : "Home", 0xE6B840), new GearNet.MarkInfo(128, -70, "", 0x5FB4D8));
			var friends = List.of(new GearNet.FriendInfo("Slavik", -40, 70));
			var data = new GearNet.TabletState(GearNet.TabletState.UPDATE, "Slavik", .64f, cams, marks, friends);
			BufferedImage world = crop(scene, w * SCALE, h * SCALE);

			for (float noise : new float[]{0, .55f}) {
				Picture c = new Picture(w, h, lang);
				c.image.createGraphics().drawImage(effect("night", world, noise, .37f), 0, 0, null);
				TabletArt.draw(c, new TabletArt.State(false, data, 0, true, noise, 17000, 5, 200, null, 300, 5, 15));
				c.save("tablet_camera" + (noise > 0 ? "_noise" : "") + tail);
			}
			Picture c = null;
			int[] plan = SchemeArt.plan(w, h);
			for (int tier : new int[]{ru.slaviki.horror.gear.CamPlan.ALL, ru.slaviki.horror.gear.CamPlan.DOWN}) {
				double scale = Math.max(161.0 / (plan[2] - 50), 124.0 / (plan[3] - 70));
				int[] drawing = new int[plan[2] * plan[3]];
				MapPaint.plan(drawing, plan[2], plan[3], 10, -50, scale, LAND, cams, tier);
				BufferedImage painted = new BufferedImage(plan[2], plan[3], BufferedImage.TYPE_INT_ARGB);
				painted.setRGB(0, 0, plan[2], plan[3], drawing, 0, plan[2]);
				PICTURES.put(map, painted);
				c = new Picture(w, h, lang);
				TabletArt.draw(c, new TabletArt.State(0, data, -1, false, 0, 17000, 17000, 5, 0, false, null, null, 0, 0, null, w - 60, 84, 3,
						new SchemeArt.Scheme(tier, 0, new TabletArt.View(map, 10, -50, scale), -1), 1, false));
				c.save("tablet_scheme" + (tier == ru.slaviki.horror.gear.CamPlan.ALL ? "" : "_down") + tail);
			}
			c = new Picture(w, h, lang);
			TabletArt.draw(c, new TabletArt.State(false, new GearNet.TabletState(GearNet.TabletState.LOCKED, "Slavik", 0, List.of(), List.of(), List.of()), -1, false, 0, 17000, 5, 0, null, 0, 0, 3));
			c.save("tablet_locked" + tail);
			int mw = w - 2 * TabletArt.EDGE, mh = h - 2 * TabletArt.EDGE - TabletArt.BAR;
			for (double zoom : new double[]{1, 2}) {
				int[] pixels = new int[mw * mh];
				long start = System.nanoTime();
				MapPaint.paint(pixels, mw, mh, 10, 10, zoom, LAND);
				MapPaint.marks(pixels, mw, mh, 10, 10, zoom, data, 14, 12, 215);
				System.out.printf("карта %dx%d за %.1f мс%n", mw, mh, (System.nanoTime() - start) / 1e6);
				BufferedImage painted = new BufferedImage(mw, mh, BufferedImage.TYPE_INT_ARGB);
				painted.setRGB(0, 0, mw, mh, pixels, 0, mw);
				PICTURES.put(map, painted);
				c = new Picture(w, h, lang);
				TabletArt.draw(c, new TabletArt.State(true, data, -1, false, 0, 17000, 5, 0, new TabletArt.View(map, 10, 10, zoom), 0, 0, 3));
				c.save("tablet_map" + (int) zoom + tail);
			}
			for (float noise : new float[]{0, .7f}) {
				c = new Picture(w, h, lang);
				c.image.createGraphics().drawImage(effect("vhs", world, noise, .61f), 0, 0, null);
				VhsArt.draw(c, new VhsArt.State(.72f, 17000, 5, noise, 1, 15));
				c.save("headcam" + (noise > 0 ? "_noise" : "") + tail);
			}
			byte[] jpeg = record(world);
			BufferedImage frame = new BufferedImage(Tape.WIDTH, Tape.HEIGHT, BufferedImage.TYPE_INT_ARGB);
			int[] pixels = Jpeg.decode(jpeg, Tape.WIDTH, Tape.HEIGHT);
			TvArt.gain(pixels);
			frame.setRGB(0, 0, Tape.WIDTH, Tape.HEIGHT, pixels, 0, Tape.WIDTH);
			PICTURES.put(video, frame);
			var label = new Tape.Label(new UUID(0, 0), "Slavik", 5, 17000);
			for (float noise : new float[]{.05f, .8f}) {
				c = new Picture(w, h, lang);
				TvArt.draw(c, new TvArt.State(label, video, false, true, 87, 150, noise, 21));
				c.save("tv" + (noise > .5f ? "_noise" : "") + tail);
			}
			c = new Picture(w, h, lang);
			TvArt.draw(c, new TvArt.State(label, null, false, false, 0, 0, 1, 8));
			c.save("tv_blank" + tail);
		}
		short[] cells = new short[512 * 512];
		for (int i = 0; i < cells.length; i++) {
			cells[i] = (short) (i * 31);
		}
		Path file = out.resolve("r.0.0.map");
		MapStore.write(file, cells);
		check(java.util.Arrays.equals(cells, MapStore.load(file)), "карта сохранилась с ошибкой");
		Files.write(file, new byte[]{1, 2, 3});
		check(MapStore.load(file)[5] == 0 && MapStore.load(out.resolve("нет.map")) == null, "битый кусок карты");
		Files.delete(file);
		System.out.println("ЭКРАНЫ ГОТОВЫ: " + out);
	}
}
