package ru.slaviki.horror.client.atmos;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;
import ru.slaviki.horror.SlavikiHorror;

/** Полноэкранный шейдер напрямую через OpenGL: ванильный ShaderInstance не умеет трёхмерные текстуры */
final class Program {
	private final int id;
	private final Map<String, Integer> places = new HashMap<>();

	Program(ResourceManager resources, String fragment) throws IOException {
		this(resources, "screen", fragment);
	}

	Program(ResourceManager resources, String points, String fragment) throws IOException {
		int vertex = compile(resources, points + ".vsh", GL20.GL_VERTEX_SHADER);
		int pixel = compile(resources, fragment + ".fsh", GL20.GL_FRAGMENT_SHADER);
		id = GL20.glCreateProgram();
		GL20.glAttachShader(id, vertex);
		GL20.glAttachShader(id, pixel);
		GL20.glLinkProgram(id);
		GL20.glDeleteShader(vertex);
		GL20.glDeleteShader(pixel);
		if (GL20.glGetProgrami(id, GL20.GL_LINK_STATUS) == 0) {
			throw new IOException(fragment + ": " + GL20.glGetProgramInfoLog(id));
		}
	}

	private static int compile(ResourceManager resources, String name, int type) throws IOException {
		ResourceLocation at = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "shaders/atmos/" + name);
		String source;
		try (var in = resources.open(at)) {
			source = new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)//.*$", "");     // драйверы не любят кириллицу
		}
		if (source.contains("#pragma beams")) {
			try (var in = resources.open(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "shaders/atmos/beams.glsl"))) {
				source = source.replace("#pragma beams", new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)//.*$", ""));
			}
		}
		int shader = GL20.glCreateShader(type);
		GL20.glShaderSource(shader, source);
		GL20.glCompileShader(shader);
		if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
			throw new IOException(name + ": " + GL20.glGetShaderInfoLog(shader));
		}
		return shader;
	}

	void use() {
		GL20.glUseProgram(id);
	}

	void close() {
		GL20.glDeleteProgram(id);
	}

	private int at(String name) {
		return places.computeIfAbsent(name, n -> GL20.glGetUniformLocation(id, n));
	}

	void set(String name, int value) {
		GL20.glUniform1i(at(name), value);
	}

	void set(String name, float value) {
		GL20.glUniform1f(at(name), value);
	}

	void set(String name, float x, float y) {
		GL20.glUniform2f(at(name), x, y);
	}

	void set(String name, double x, double y, double z) {
		GL20.glUniform3f(at(name), (float) x, (float) y, (float) z);
	}

	void set(String name, float[] vec4s) {
		GL20.glUniform4fv(at(name), vec4s);
	}

	void set(String name, Matrix4f matrix) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			FloatBuffer buffer = stack.mallocFloat(16);
			GL20.glUniformMatrix4fv(at(name), false, matrix.get(buffer));
		}
	}
}
