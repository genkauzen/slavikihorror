import static org.lwjgl.opengl.GL33.*;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

/** Шейдеры картинки на настоящей видеокарте, но без игры: собираются ли, и что делают с условной комнатой и готовым кадром */
public class ShaderCheck {
	/** -Dshaders=папка: те же проверки на прошлых шейдерах, для «до и после» */
	static final Path DIR = Path.of(System.getProperty("shaders", "src/main/resources/assets/slavikihorror/shaders/atmos"));

	static int shader(String name, int type) throws Exception {
		int s = glCreateShader(type);
		glShaderSource(s, (Files.readString(DIR.resolve(name)).replace("#pragma beams", Files.readString(DIR.resolve("beams.glsl")))).replaceAll("(?m)//.*$", ""));
		glCompileShader(s);
		if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) {
			throw new IllegalStateException(name + ": " + glGetShaderInfoLog(s));
		}
		return s;
	}

	static int program(String name) throws Exception {
		return program("screen", name);
	}

	static int program(String points, String name) throws Exception {
		int p = glCreateProgram();
		glAttachShader(p, shader(points + ".vsh", GL_VERTEX_SHADER));
		glAttachShader(p, shader(name + ".fsh", GL_FRAGMENT_SHADER));
		glLinkProgram(p);
		if (glGetProgrami(p, GL_LINK_STATUS) == 0) {
			throw new IllegalStateException(name + ": " + glGetProgramInfoLog(p));
		}
		System.out.println("собрался " + name);
		return p;
	}

	static int at(int p, String n) {
		int l = glGetUniformLocation(p, n);
		if (l < 0) {
			throw new IllegalStateException("нет параметра " + n);
		}
		return l;
	}

	static void set(int p, String n, float... v) {
		int l = glGetUniformLocation(p, n);
		if (l >= 0) {
			switch (v.length) {
				case 1 -> glUniform1f(l, v[0]);
				case 2 -> glUniform2f(l, v[0], v[1]);
				case 3 -> glUniform3f(l, v[0], v[1], v[2]);
				default -> glUniform4fv(l, v);
			}
		}
	}

	static void unit(int p, String n, int unit, int kind, int texture) {
		glActiveTexture(GL_TEXTURE0 + unit);
		glBindTexture(kind, texture);
		int l = glGetUniformLocation(p, n);
		if (l >= 0) {
			glUniform1i(l, unit);
		}
	}

	/** Таблица света игры при яркости 50%: только лампы */
	static double game(double level) {
		double x = level / 15, v = Math.min(1, x / (4 - 3 * x) * 1.45);
		v = v * .96 + .03;
		v = v * .5 + (1 - Math.pow(1 - v, 4)) * .5;
		return v * .96 + .03;
	}

	static double lamp(double level) {
		double d = Math.min(1, level / 8);
		return Math.min(Math.pow(level / 15, 1.15), d * d * (3 - 2 * d));
	}

	/**
	 * Та же комната ночью целиком, как её собирает Atmosphere: доски, свет по таблице, луч, туман, тени, цвет. now - нынешняя таблица света, иначе прошлая.
	 * kind: 0 - темнота, 1 - фонарик, 2 - факел в руке, 3 - лампа под потолком
	 */
	static void night(int kind, boolean now) throws Exception {
		int w = 960, h = 540;
		Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), (float) w / h, .05f, 640), inverse = new Matrix4f(projection).invert();
		FloatBuffer deep = room(projection, w, h);
		ByteBuffer paint = BufferUtils.createByteBuffer(w * h * 4), map = BufferUtils.createByteBuffer(96 * 48 * 96 * 4);
		float[] eye = {48, 24.62f, 48};
		double[] bulb = {46.5, 26.5, 44.5};
		for (int z = 0; z < 96; z++) {
			for (int y = 0; y < 48; y++) {
				for (int x = 0; x < 96; x++) {
					boolean air = x >= 44 && x < 52 && y >= 23 && y < 27 && z >= 42 && z < 50;
					double level = kind != 3 || !air ? 0 : 15 - Math.abs(x + .5 - bulb[0]) - Math.abs(y + .5 - bulb[1]) - Math.abs(z + .5 - bulb[2]);
					int at = ((z * 48 + y) * 96 + x) * 4;
					map.put(at, (byte) (Math.max(0, level) * 17)).put(at + 2, (byte) (air ? 0 : 255));
				}
			}
		}
		for (int i = 0; i < w * h; i++) {
			Vector4f p = inverse.transform(new Vector4f((i % w + .5f) / w * 2 - 1, (i / w + .5f) / h * 2 - 1, deep.get(i) * 2 - 1, 1));
			double x = p.x / p.w, y = p.y / p.w, z = p.z / p.w;
			double level = kind == 2 ? 14 * (1 - Math.sqrt(x * x + (y + .32) * (y + .32) + z * z) / 9.5)
					: kind == 3 ? 15 - Math.abs(x + 48 - bulb[0]) - Math.abs(y + 24.62 - bulb[1]) - Math.abs(z + 48 - bulb[2]) : 0;
			level = Math.max(0, level);
			// тёмный дуб с щелями между досками, стол и шкаф светлее
			boolean floor = y < -1.6, gap = floor ? Math.floorMod((int) Math.floor(z * 16), 4) == 0 : Math.floorMod((int) Math.floor((Math.abs(x) > 3.98 ? z : x) * 16), 8) == 0;
			boolean box = y > -1.6 && y < .41 && z > -5.99 && z < -3.3 && Math.abs(x) < 3.3;
			double[] wood = box ? new double[]{.45, .36, .24} : new double[]{.27, .18, .09};
			double side = floor || y > 2.3 ? 1 : .8, keep = now ? lamp(level) : lamp(level) * game(level), warm = level > 0 ? 1 : 0, l = lamp(level);
			double[] light = {keep, keep * (1 - warm * (.26 - .18 * l)), keep * (1 - warm * (.54 - .30 * l))}, least = {.116, .131, .150};
			for (int k = 0; k < 3; k++) {
				double v = wood[k] * side * (gap ? .6 : 1) * (now ? Math.max(light[k], least[k]) : light[k]);
				paint.put(i * 4 + k, (byte) Math.round(255 * v));
			}
			paint.put(i * 4 + 3, (byte) 255);
		}
		int depth = texture(GL_NEAREST);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT32F, w, h, 0, GL_DEPTH_COMPONENT, GL_FLOAT, deep);
		int plain = texture(GL_LINEAR);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, paint);
		int volume = glGenTextures(), noise = glGenTextures();
		ByteBuffer random = BufferUtils.createByteBuffer(32 * 32 * 32);
		java.util.Random dice = new java.util.Random(7);
		for (int i = 0; i < random.capacity(); i++) {
			random.put(i, (byte) dice.nextInt(256));
		}
		glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
		for (int t : new int[]{volume, noise}) {
			glBindTexture(GL_TEXTURE_3D, t);
			glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
			glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
			if (t == volume) {
				glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, 96, 48, 96, 0, GL_RGBA, GL_UNSIGNED_BYTE, map);
			} else {
				glTexImage3D(GL_TEXTURE_3D, 0, GL_R8, 32, 32, 32, 0, GL_RED, GL_UNSIGNED_BYTE, random);
			}
		}
		int fog = program("fog"), beam = program("beam"), shade = program("shade"), spread = program("upsample"), grade = program("grade");
		int[] frames = {glGenFramebuffers(), glGenFramebuffers()}, colors = {texture(GL_LINEAR), texture(GL_LINEAR)};
		for (int i = 0; i < 2; i++) {
			glBindTexture(GL_TEXTURE_2D, colors[i]);
			glTexImage2D(GL_TEXTURE_2D, 0, i == 0 ? GL_RGBA16F : GL_RGBA8, w / (2 - i), h / (2 - i), 0, GL_RGBA, GL_UNSIGNED_BYTE, i == 0 ? null : paint);
			glBindFramebuffer(GL_FRAMEBUFFER, frames[i]);
			glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colors[i], 0);
		}
		float[] at = {.3f, -.24f, -.15f, 1}, to = {0, 0, -1, 0}, held = {0, -.32f, 0, 14 / 15f * .55f};
		for (int p : new int[]{fog, shade, beam, spread}) {
			glUseProgram(p);
			glBindFramebuffer(GL_FRAMEBUFFER, frames[p == fog || p == shade ? 0 : 1]);
			glViewport(0, 0, p == fog || p == shade ? w / 2 : w, p == fog || p == shade ? h / 2 : h);
			unit(p, "uDepth", 0, GL_TEXTURE_2D, depth);
			unit(p, "uLight", 1, GL_TEXTURE_3D, volume);
			unit(p, "uNoise", 2, GL_TEXTURE_3D, noise);
			unit(p, "uColor", 3, GL_TEXTURE_2D, plain);
			unit(p, "uFog", 4, GL_TEXTURE_2D, colors[0]);
			int l = glGetUniformLocation(p, "uInverse");
			if (l >= 0) {
				glUniformMatrix4fv(l, false, inverse.get(BufferUtils.createFloatBuffer(16)));
			}
			set(p, "uCamera", eye);
			set(p, "uSize", 96, 48, 96);
			set(p, "uSky", .078f, .112f, .160f);
			set(p, "uWarm", 1, .64f, .34f);
			set(p, "uDensity", .027f);
			set(p, "uGround", 23);
			set(p, "uLift", 16);
			set(p, "uUpper", .35f);
			set(p, "uWind", 1);
			set(p, "uFar", 160);
			set(p, "uWorld", eye);
			set(p, "uNear", .13f);
			set(p, "uNight", .16f);
			set(p, "uPlanes", .05f, 640);
			set(p, "uTexel", (p == beam ? 1f : 2f) / w, (p == beam ? 1f : 2f) / h);
			set(p, "uStrength", p == beam ? .62f : 1);
			for (String n : new String[]{"uLamps", "uBeams"}) {
				l = glGetUniformLocation(p, n);
				if (l >= 0) {
					glUniform1i(l, kind == (n.equals("uLamps") ? 2 : 1) ? 1 : 0);
				}
			}
			set(p, "uLamp", held);
			set(p, "uBeamAt", at);
			set(p, "uBeamTo", to);
			glEnable(GL_BLEND);
			if (p == fog) {
				glDisable(GL_BLEND);
			} else if (p == shade) {
				glBlendFuncSeparate(GL_ZERO, GL_ONE, GL_ZERO, GL_SRC_ALPHA);
			} else if (p == beam) {
				glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
			} else {
				glBlendFuncSeparate(GL_ONE, GL_SRC_ALPHA, GL_ZERO, GL_ONE);
			}
			glDrawArrays(GL_TRIANGLES, 0, 3);
		}
		glDisable(GL_BLEND);
		target(w, h);
		glUseProgram(grade);
		unit(grade, "uColor", 0, GL_TEXTURE_2D, colors[1]);
		glActiveTexture(GL_TEXTURE0 + 1);
		glBindTexture(GL_TEXTURE_2D, colors[1]);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
		glGenerateMipmap(GL_TEXTURE_2D);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_BASE_LEVEL, 2);
		glActiveTexture(GL_TEXTURE0);
		int copy = texture(GL_LINEAR);
		glBindFramebuffer(GL_READ_FRAMEBUFFER, frames[1]);
		glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 0, 0, w, h, 0);
		glUniform1i(at(grade, "uGlow"), 1);
		for (String n : new String[]{"uStrength", "uNight", "uLids", "uEyes", "uCold"}) {
			set(grade, n, 1);
		}
		glDrawArrays(GL_TRIANGLES, 0, 3);
		glBindFramebuffer(GL_READ_FRAMEBUFFER, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
		String file = "ночь_" + new String[]{"темнота", "фонарик", "факел", "лампа"}[kind] + (now ? "" : "_до") + ".png";
		save(file, w, h);
		BufferedImage out = ImageIO.read(new File("build/shaders/" + file));
		double[] third = new double[3];
		for (int i = 0; i < w * h; i++) {
			int c = out.getRGB(i % w, i / w);
			third[Math.min(2, i / w * 3 / h)] += ((c >> 16 & 255) * .2126 + (c >> 8 & 255) * .7152 + (c & 255) * .0722) / (w * h / 3.);
		}
		System.out.printf("%s: верх %.1f, середина %.1f, низ %.1f из 255%n", file, third[0], third[1], third[2]);
	}

	static int texture(int filter) {
		int t = glGenTextures();
		glBindTexture(GL_TEXTURE_2D, t);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter == GL_NEAREST ? GL_NEAREST : GL_LINEAR);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		return t;
	}

	static void target(int w, int h) {
		int t = texture(GL_LINEAR);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
		glBindFramebuffer(GL_FRAMEBUFFER, glGenFramebuffers());
		glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t, 0);
		glViewport(0, 0, w, h);
	}

	static double[] save(String file, int w, int h) throws Exception {
		ByteBuffer b = BufferUtils.createByteBuffer(w * h * 4);
		glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, b);
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		double sum = 0;
		int white = 0;
		for (int i = 0; i < w * h; i++) {
			int r = b.get(i * 4) & 255, g = b.get(i * 4 + 1) & 255, bl = b.get(i * 4 + 2) & 255;
			out.setRGB(i % w, h - 1 - i / w, r << 16 | g << 8 | bl);
			sum += (r + g + bl) / 3.;
			white += Math.min(r, Math.min(g, bl)) > 248 ? 1 : 0;
		}
		ImageIO.write(out, "png", new File("build/shaders/" + file));
		if (glGetError() != 0) {
			throw new IllegalStateException("ошибка OpenGL");
		}
		return new double[]{sum / w / h, 100. * white / w / h};
	}

	/** Комната 8x4x8 со столом: глубина луча через каждый пиксель */
	static FloatBuffer room(Matrix4f projection, int w, int h) {
		Matrix4f inverse = new Matrix4f(projection).invert();
		FloatBuffer out = BufferUtils.createFloatBuffer(w * h);
		double[][] boxes = {{-1.6, -1.62, -5, .4, -.7, -3.4}, {2.2, -1.62, -5.98, 3.2, .4, -5}};
		for (int i = 0; i < w * h; i++) {
			Vector4f v = inverse.transform(new Vector4f((i % w + .5f) / w * 2 - 1, (i / w + .5f) / h * 2 - 1, 1, 1));
			double[] d = {v.x / v.w, v.y / v.w, v.z / v.w}, lo = {-4, -1.62, -6}, hi = {4, 2.4, 2};
			double t = 1e9;
			for (int k = 0; k < 3; k++) {
				t = Math.min(t, (d[k] > 0 ? hi[k] : lo[k]) / d[k]);
			}
			for (double[] b : boxes) {
				double in = 0, away = 1e9;
				for (int k = 0; k < 3; k++) {
					double a = b[k] / d[k], c = b[k + 3] / d[k];
					in = Math.max(in, Math.min(a, c));
					away = Math.min(away, Math.max(a, c));
				}
				t = in < away && in > 0 ? Math.min(t, in) : t;
			}
			Vector4f p = projection.transform(new Vector4f((float) (d[0] * t), (float) (d[1] * t), (float) (d[2] * t), 1));
			out.put(i, p.z / p.w * .5f + .5f);
		}
		return out;
	}

	/** Кадр камеры на штативе: ночной двор без ламп, человек стоит на фоне стены. Насколько он светлее стены и сколько ряби на ровном месте */
	static void camera(float noise, boolean now) throws Exception {
		String folder = System.getProperty("camera", "src/main/resources/assets/minecraft/shaders/program");
		int s = glCreateShader(GL_FRAGMENT_SHADER), p = glCreateProgram(), w = 960, h = 540;
		glShaderSource(s, java.nio.file.Files.readString(java.nio.file.Path.of(folder, "slaviki_gear_night.fsh")));
		glCompileShader(s);
		int v = glCreateShader(GL_VERTEX_SHADER);
		glShaderSource(v, "#version 150\nout vec2 texCoord;\nvoid main() {\n\tvec2 p = vec2(gl_VertexID == 1 ? 3. : -1., gl_VertexID == 2 ? 3. : -1.);\n\ttexCoord = p * .5 + .5;\n\tgl_Position = vec4(p, 0., 1.);\n}\n");
		glCompileShader(v);
		glAttachShader(p, v);
		glAttachShader(p, s);
		glLinkProgram(p);
		if (glGetProgrami(p, GL_LINK_STATUS) == 0) {
			throw new IllegalStateException("night: " + glGetShaderInfoLog(s) + glGetShaderInfoLog(v) + glGetProgramInfoLog(p));
		}
		ByteBuffer b = BufferUtils.createByteBuffer(w * h * 4);
		for (int i = 0; i < w * h; i++) {
			int x = i % w, y = i / w;
			boolean head = x >= 462 && x < 498 && y >= 330 && y < 366, body = x >= 456 && x < 504 && y >= 190 && y < 330;
			double tone = head ? .55 : body ? (y < 250 ? .20 : .30) : y < 190 ? .62 : (x / 40 % 2 == 0 ? .30 : .36);
			int c = (int) (255 * tone * (head || body ? (now ? 1 : .42) : .42));
			b.put((byte) c).put((byte) c).put((byte) c).put((byte) 255);
		}
		b.flip();
		int color = texture(GL_LINEAR);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, b);
		target(w, h);
		glUseProgram(p);
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_2D, color);
		set(p, "InSize", w, h);
		set(p, "Seed", .37f);
		set(p, "Noise", noise);
		glDrawArrays(GL_TRIANGLES, 0, 3);
		String file = "камера_" + Math.round(noise * 100) + (now ? "" : "_до") + ".png";
		save(file, w, h);
		BufferedImage out = ImageIO.read(new File("build/shaders/" + file));
		double[] man = spot(out, 462, 215, 36, 110), wall = spot(out, 566, 215, 28, 110);
		System.out.printf("камера, помехи %.2f: человек %.0f, стена %.0f, рябь на стене %.1f%n", noise, man[0], wall[0], wall[1]);
	}

	/** VHS-C камера: проверяет компиляцию slaviki_gear_vhs.fsh на OpenGL 3.2 Core и сохраняет кадры 0/50/100 */
	static void vhs(float noise) throws Exception {
		String folder = System.getProperty("camera", "src/main/resources/assets/minecraft/shaders/program");
		int s = glCreateShader(GL_FRAGMENT_SHADER), p = glCreateProgram(), w = 960, h = 540;
		glShaderSource(s, java.nio.file.Files.readString(java.nio.file.Path.of(folder, "slaviki_gear_vhs.fsh")));
		glCompileShader(s);
		int v = glCreateShader(GL_VERTEX_SHADER);
		glShaderSource(v, "#version 150\nout vec2 texCoord;\nvoid main() {\n\tvec2 p = vec2(gl_VertexID == 1 ? 3. : -1., gl_VertexID == 2 ? 3. : -1.);\n\ttexCoord = p * .5 + .5;\n\tgl_Position = vec4(p, 0., 1.);\n}\n");
		glCompileShader(v);
		glAttachShader(p, v);
		glAttachShader(p, s);
		glLinkProgram(p);
		if (glGetProgrami(p, GL_LINK_STATUS) == 0) {
			throw new IllegalStateException("vhs: " + glGetShaderInfoLog(s) + glGetShaderInfoLog(v) + glGetProgramInfoLog(p));
		}
		ByteBuffer b = BufferUtils.createByteBuffer(w * h * 4);
		for (int i = 0; i < w * h; i++) {
			int x = i % w, y = i / w;
			boolean lamp = (x - 240) * (x - 240) + (y - 340) * (y - 340) < 900;
			boolean stripe = x > 620 && x < 700 && y > 180 && y < 400;
			boolean person = x > 455 && x < 505 && y > 160 && y < 350;
			int r = lamp ? 255 : stripe ? 210 : person ? 140 : y < 180 ? 150 : 62;
			int g = lamp ? 225 : stripe ? 60 : person ? 110 : y < 180 ? 165 : 74;
			int bl = lamp ? 145 : stripe ? 52 : person ? 90 : y < 180 ? 185 : 88;
			b.put((byte) r).put((byte) g).put((byte) bl).put((byte) 255);
		}
		b.flip();
		int color = texture(GL_LINEAR);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, b);
		target(w, h);
		glUseProgram(p);
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_2D, color);
		set(p, "InSize", w, h);
		set(p, "Seed", .41f);
		set(p, "Noise", noise);
		set(p, "Time", 12.3f);
		glDrawArrays(GL_TRIANGLES, 0, 3);
		String file = "vhs_" + Math.round(noise * 100) + ".png";
		double[] res = save(file, w, h);
		System.out.printf("vhs, помехи %.2f: средняя яркость %.1f, белых %.2f%%%n", noise, res[0], res[1]);
	}

	static double[] spot(BufferedImage in, int x0, int y0, int w, int h) {
		double sum = 0, square = 0;
		for (int y = y0; y < y0 + h; y++) {
			for (int x = x0; x < x0 + w; x++) {
				double g = in.getRGB(x, in.getHeight() - 1 - y) >> 8 & 255;
				sum += g;
				square += g * g;
			}
		}
		sum /= w * h;
		return new double[]{sum, Math.sqrt(square / (w * h) - sum * sum)};
	}

	public static void main(String[] frames) throws Exception {
		if (!GLFW.glfwInit()) {
			throw new IllegalStateException("GLFW");
		}
		GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, 0);
		GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
		GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
		GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
		GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, 1);
		long window = GLFW.glfwCreateWindow(64, 64, "", 0, 0);
		GLFW.glfwMakeContextCurrent(window);
		GL.createCapabilities();
		glBindVertexArray(glGenVertexArrays());
		program("fog");
		program("beam");
		program("upsample");
		program("flakes", "flakes");
		int shade = program("shade"), grade = program("grade");

		for (int kind = 0; kind < 4; kind++) {
			night(kind, System.getProperty("shaders") == null);
		}
		for (float noise : new float[]{0, .5f, 1}) {
			camera(noise, System.getProperty("camera") == null);
		}
		for (float noise : new float[]{0, .5f, 1}) {
			vhs(noise);
		}
		glActiveTexture(GL_TEXTURE0);
		int w = 960, h = 540;
		Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), (float) w / h, .05f, 640);
		int depth = texture(GL_NEAREST);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT32F, w, h, 0, GL_DEPTH_COMPONENT, GL_FLOAT, room(projection, w, h));
		target(w, h);
		glUseProgram(shade);
		glBindTexture(GL_TEXTURE_2D, depth);
		glUniform1i(at(shade, "uDepth"), 0);
		glUniformMatrix4fv(at(shade, "uInverse"), false, new Matrix4f(projection).invert().get(BufferUtils.createFloatBuffer(16)));
		glUniform2f(at(shade, "uTexel"), 1f / w, 1f / h);
		glUniform1f(at(shade, "uStrength"), 1);
		glDrawArrays(GL_TRIANGLES, 0, 3);
		System.out.printf("комната: средняя яркость %.0f из 255%n", save("room.png", w, h)[0]);

		for (String frame : frames) {
			BufferedImage in = ImageIO.read(new File(frame));
			w = in.getWidth();
			h = in.getHeight();
			ByteBuffer b = BufferUtils.createByteBuffer(w * h * 4);
			for (int i = 0; i < w * h; i++) {
				int c = in.getRGB(i % w, h - 1 - i / w);
				b.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) 255);
			}
			b.flip();
			int color = texture(GL_LINEAR);
			glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, b);
			// в игре свечение берётся с картинки вчетверо меньше: те же мипы, сдвинутые на два
			int glow = texture(GL_LINEAR_MIPMAP_LINEAR);
			glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, b);
			glGenerateMipmap(GL_TEXTURE_2D);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_BASE_LEVEL, 2);
			String name = new File(frame).getName().replace(".png", "");
			float[][] looks = {{1, 0}, {.5f, 0}, {1, 1}};
			String[] names = {"ровно", "вышел_в_темноту", "увидел"};
			for (int i = 0; i < looks.length; i++) {
				target(w, h);
				glUseProgram(grade);
				glActiveTexture(GL_TEXTURE1);
				glBindTexture(GL_TEXTURE_2D, glow);
				glActiveTexture(GL_TEXTURE0);
				glBindTexture(GL_TEXTURE_2D, color);
				glUniform1i(at(grade, "uColor"), 0);
				glUniform1i(at(grade, "uGlow"), 1);
				glUniform1f(at(grade, "uStrength"), 1);
				glUniform1f(at(grade, "uNight"), 1);
				glUniform1f(at(grade, "uLids"), 1);
				glUniform1f(at(grade, "uEyes"), looks[i][0]);
				glUniform1f(at(grade, "uShock"), looks[i][1]);
				glDrawArrays(GL_TRIANGLES, 0, 3);
				double[] r = save(name + "_" + i + ".png", w, h);
				System.out.printf("%s, %s: яркость %.0f, выбито в белое %.2f%%%n", name, names[i], r[0], r[1]);
			}
		}
		GLFW.glfwTerminate();
	}
}
