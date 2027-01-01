import static org.lwjgl.opengl.GL33.*;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

/** Купол неба без игры: собирается ли, как выглядит сияние и сколько стоит. Кадры в build/shaders/sky_*.png */
public class SkyCheck {
	static final Path DIR = Path.of("src/main/resources/assets/slavikihorror/shaders/sky");
	static final int W = 1920, H = 1080;

	static int shader(int program, String name, int type) throws Exception {
		int s = glCreateShader(type);
		glShaderSource(s, Files.readString(DIR.resolve(name)));
		glCompileShader(s);
		if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) {
			throw new IllegalStateException(name + ": " + glGetShaderInfoLog(s));
		}
		glAttachShader(program, s);
		return s;
	}

	public static void main(String[] args) throws Exception {
		if (!GLFW.glfwInit()) {
			throw new IllegalStateException("GLFW");
		}
		GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, 0);
		GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
		GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
		GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
		GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, 1);
		GLFW.glfwMakeContextCurrent(GLFW.glfwCreateWindow(64, 64, "", 0, 0));
		GL.createCapabilities();
		int p = glCreateProgram();
		shader(p, "dome.vsh", GL_VERTEX_SHADER);
		shader(p, "dome.fsh", GL_FRAGMENT_SHADER);
		glLinkProgram(p);
		if (glGetProgrami(p, GL_LINK_STATUS) == 0) {
			throw new IllegalStateException(glGetProgramInfoLog(p));
		}
		glBindVertexArray(glGenVertexArrays());
		FloatBuffer cube = BufferUtils.createFloatBuffer(108);
		int[][] faces = {{0, 1, 2}, {1, 2, 0}, {2, 0, 1}};
		for (int[] f : faces) {
			for (int s = -1; s <= 1; s += 2) {
				for (float[] q : new float[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, -1}, {1, 1}, {-1, 1}}) {
					float[] v = new float[3];
					v[f[0]] = s;
					v[f[1]] = q[0];
					v[f[2]] = q[1];
					cube.put(v);
				}
			}
		}
		glBindBuffer(GL_ARRAY_BUFFER, glGenBuffers());
		glBufferData(GL_ARRAY_BUFFER, cube.flip(), GL_STATIC_DRAW);
		int place = glGetAttribLocation(p, "Place");
		glEnableVertexAttribArray(place);
		glVertexAttribPointer(place, 3, GL_FLOAT, false, 12, 0);

		ByteBuffer random = BufferUtils.createByteBuffer(32 * 32 * 32);
		java.util.Random dice = new java.util.Random(1922);
		for (int i = 0; i < random.capacity(); i++) {
			random.put(i, (byte) dice.nextInt(256));
		}
		glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_3D, glGenTextures());
		glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
		glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
		glTexImage3D(GL_TEXTURE_3D, 0, GL_R8, 32, 32, 32, 0, GL_RED, GL_UNSIGNED_BYTE, random);

		glBindFramebuffer(GL_FRAMEBUFFER, glGenFramebuffers());
		int color = glGenRenderbuffers();
		glBindRenderbuffer(GL_RENDERBUFFER, color);
		glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, W, H);
		glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, color);
		glViewport(0, 0, W, H);
		glUseProgram(p);
		new File("build/shaders").mkdirs();
		glUniform1i(glGetUniformLocation(p, "uNoise"), 0);
		glUniform1f(glGetUniformLocation(p, "uBright"), 1);
		glUniform3f(glGetUniformLocation(p, "uPole"), .42f, .30f, .86f);
		glUniform3f(glGetUniformLocation(p, "uUp"), 0, 1, 0);
		glUniform3f(glGetUniformLocation(p, "uNorth"), 0, 0, -1);
		// куда смотрим: поворот от севера, наклон вверх, время, сила
		float[][] looks = {{0, 22, 100, 0}, {0, 22, 100, 1}, {0, 22, 160, .5f}, {60, 40, 100, 1}, {0, 80, 100, 1}, {180, 25, 100, 1}};
		for (int i = 0; i < looks.length; i++) {
			float[] l = looks[i];
			FloatBuffer m = new Matrix4f().perspective((float) Math.toRadians(75), (float) W / H, .05f, 640)
					.rotateX((float) Math.toRadians(-l[1])).rotateY((float) Math.toRadians(l[0])).get(BufferUtils.createFloatBuffer(16));
			glUniformMatrix4fv(glGetUniformLocation(p, "uMatrix"), false, m);
			glUniform1f(glGetUniformLocation(p, "uTime"), l[2]);
			glUniform1f(glGetUniformLocation(p, "uAurora"), l[3]);
			glFinish();
			long from = System.nanoTime();
			for (int n = 0; n < 60; n++) {
				glClearColor(.004f, .006f, .016f, 1);
				glClear(GL_COLOR_BUFFER_BIT);
				glDrawArrays(GL_TRIANGLES, 0, 36);
			}
			glFinish();
			double ms = (System.nanoTime() - from) / 60e6;
			ByteBuffer b = BufferUtils.createByteBuffer(W * H * 4);
			glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, b);
			BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
			for (int k = 0; k < W * H; k++) {
				out.setRGB(k % W, H - 1 - k / W, (b.get(k * 4) & 255) << 16 | (b.get(k * 4 + 1) & 255) << 8 | b.get(k * 4 + 2) & 255);
			}
			ImageIO.write(out, "png", new File("build/shaders/sky_" + i + ".png"));
			System.out.printf("кадр %d: %.2f мс%n", i, ms);
		}
		if (glGetError() != 0) {
			throw new IllegalStateException("ошибка OpenGL");
		}
	}
}
