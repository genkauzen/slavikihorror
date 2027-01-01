package ru.slaviki.horror.client.sky;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.client.atmos.Atmosphere;
import ru.slaviki.horror.night.Aurora;

/**
 * Ночное небо вдали от городов: звёзды разной силы и цвета, Млечный Путь с пылью, метеоры, спутник, тонкая дымка, полярное сияние.
 * Вращается вместе с луной. Всё зависит только от времени мира, поэтому у друзей небо одинаковое.
 */
public final class NightSky {
	private static final int STARS = 4600;
	/** Ось Млечного Пути: полоса идёт наискось через зенит, а не вдоль горизонта */
	private static final Vector3f POLE = new Vector3f(.42f, .30f, .86f).normalize();
	private static final Vector3f SHIFT = new Vector3f(), TURNED = new Vector3f();
	private static final int METEOR = 20 * 28;

	private static final FloatBuffer NUMBERS = BufferUtils.createFloatBuffer(16);
	private static final Matrix4f VIEW = new Matrix4f(), SKY = new Matrix4f(), BACK = new Matrix4f();
	private static int noise, starVao, domeVao, starProgram, domeProgram;

	private NightSky() {
	}

	public static void init() {
		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
			@Override
			public ResourceLocation getFabricId() {
				return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "night_sky");
			}

			@Override
			public void onResourceManagerReload(ResourceManager manager) {
				RenderSystem.recordRenderCall(() -> compile(manager));
			}
		});
	}

	private static void compile(ResourceManager manager) {
		try {
			int stars = program(manager, "stars"), dome = program(manager, "dome");
			GL20.glDeleteProgram(starProgram);
			GL20.glDeleteProgram(domeProgram);
			starProgram = stars;
			domeProgram = dome;
			if (starVao == 0) {
				build();
			}
		} catch (IOException e) {
			starProgram = 0;      // остаётся ванильное небо
			LogUtils.getLogger().error("Не собралось ночное небо", e);
		}
	}

	public static boolean active(ClientLevel level) {
		return starProgram != 0 && Atmosphere.customSky() && level.dimensionType().hasSkyLight();
	}

	public static void draw(ClientLevel level, float partial, Matrix4f pose, Matrix4f projection, Vec3 eye) {
		if (!active(level)) {
			return;
		}
		float bright = level.getStarBrightness(partial) * 2 * (1 - level.getRainLevel(partial));
		if (bright < .01f) {
			return;
		}
		SKY.identity().rotateY(-Mth.HALF_PI).rotateX(level.getTimeOfDay(partial) * Mth.TWO_PI);
		BACK.set(SKY).invert();
		// периодический сдвиг: рядом похож на настоящий параллакс, а за тысячи блоков никуда не уезжает
		SHIFT.set((float) Math.sin(eye.x / 70), (float) Math.sin(eye.y / 45) * .7f, (float) Math.sin(eye.z / 70)).mul(.055f);
		BACK.transformDirection(SHIFT);
		VIEW.set(projection).mul(pose).mul(SKY);
		float time = (level.getGameTime() % 1_200_000 + partial) / 20;

		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		BufferUploader.invalidate();

		GlStateManager._glUseProgram(domeProgram);
		GlStateManager._glBindVertexArray(domeVao);
		common(domeProgram, bright, time);
		GL20.glUniform3f(at(domeProgram, "uPole"), POLE.x, POLE.y, POLE.z);
		meteor(level.getGameTime(), partial);
		int unit = GlStateManager._getActiveTexture();
		GlStateManager._activeTexture(GL13.GL_TEXTURE0 + 3);
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, noise);
		GL20.glUniform1i(at(domeProgram, "uNoise"), 3);
		// спутник пролетает по дуге раз в три минуты
		float orbit = time % 180 / 45;
		Vector3f craft = new Vector3f(Mth.cos(orbit * Mth.PI), Mth.sin(orbit * Mth.PI), .35f).normalize();
		BACK.transformDirection(craft);
		GL20.glUniform4f(at(domeProgram, "uCraft"), craft.x, craft.y, craft.z, orbit < 1 ? 1 : 0);
		// купол крутится вместе с луной, а сияние стоит над севером: ему нужны верх и север в осях купола
		BACK.transformDirection(TURNED.set(0, 1, 0));
		GL20.glUniform3f(at(domeProgram, "uUp"), TURNED.x, TURNED.y, TURNED.z);
		BACK.transformDirection(TURNED.set(0, 0, -1));
		GL20.glUniform3f(at(domeProgram, "uNorth"), TURNED.x, TURNED.y, TURNED.z);
		GL20.glUniform1f(at(domeProgram, "uAurora"), Aurora.now(level.getDayTime(), partial));
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 36);
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
		GlStateManager._activeTexture(unit);

		GL11.glEnable(GL32.GL_PROGRAM_POINT_SIZE);
		GlStateManager._glUseProgram(starProgram);
		GlStateManager._glBindVertexArray(starVao);
		common(starProgram, bright, time);
		GL20.glUniform1f(at(starProgram, "uScale"), Minecraft.getInstance().getMainRenderTarget().height / 1080f);
		GL11.glDrawArrays(GL11.GL_POINTS, 0, STARS);
		GL11.glDisable(GL32.GL_PROGRAM_POINT_SIZE);

		GlStateManager._glUseProgram(0);
		GlStateManager._glBindVertexArray(0);
		BufferUploader.invalidate();
		RenderSystem.enableCull();
		// renderSky держит depthMask(false) до конца: сразу после getStarBrightness ванилла рисует darkBuffer под горизонтом,
		// и включённая запись глубины превращала его в чёрное плато под землёй ночью
		RenderSystem.depthMask(false);
		RenderSystem.enableDepthTest();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
	}

	private static void common(int program, float bright, float time) {
		NUMBERS.clear();
		GL20.glUniformMatrix4fv(at(program, "uMatrix"), false, VIEW.get(NUMBERS));
		GL20.glUniform1f(at(program, "uBright"), bright);
		GL20.glUniform1f(at(program, "uTime"), time);
		GL20.glUniform3f(at(program, "uShift"), SHIFT.x, SHIFT.y, SHIFT.z);
	}

	/** Один метеор примерно в полминуты, а в редкие минуты - целый поток */
	private static void meteor(long tick, float partial) {
		boolean shower = RandomSource.create(tick / 2400 * 31 + 5).nextInt(14) == 0;
		int every = shower ? 44 : METEOR;
		RandomSource random = RandomSource.create(tick / every * 7919 + 17);
		int length = 9 + random.nextInt(16), start = random.nextInt(every - length);
		float progress = (tick % every + partial - start) / length;
		Vector3f from = new Vector3f(random.nextFloat() * 2 - 1, .35f + random.nextFloat() * .65f, random.nextFloat() * 2 - 1).normalize();
		Vector3f to = new Vector3f(from).add((random.nextFloat() - .5f) * .9f, -.12f - random.nextFloat() * .3f, (random.nextFloat() - .5f) * .9f).normalize();
		BACK.transformDirection(from);
		BACK.transformDirection(to);
		GL20.glUniform3f(at(domeProgram, "uFrom"), from.x, from.y, from.z);
		GL20.glUniform3f(at(domeProgram, "uTo"), to.x, to.y, to.z);
		GL20.glUniform2f(at(domeProgram, "uMeteor"), progress, progress > 0 && progress < 1 ? .5f + random.nextFloat() * .9f : 0);
	}

	private static void build() {
		RandomSource random = RandomSource.create(1922);
		Vector3f side = new Vector3f(POLE).cross(0, 1, 0).normalize(), across = new Vector3f(POLE).cross(side);
		Vector3f[] clusters = new Vector3f[9];
		for (int i = 0; i < clusters.length; i++) {
			clusters[i] = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize();
		}
		FloatBuffer stars = BufferUtils.createFloatBuffer(STARS * 8);
		for (int i = 0; i < STARS; i++) {
			Vector3f at = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize();
			boolean band = i < STARS * .45f;
			if (band) {
				float angle = random.nextFloat() * Mth.TWO_PI;
				at.set(side).mul(Mth.cos(angle)).add(new Vector3f(across).mul(Mth.sin(angle))).add(new Vector3f(POLE).mul((float) random.nextGaussian() * .13f)).normalize();
			} else if (i < STARS * .48f) {
				at.mul(.035f + .03f * random.nextFloat()).add(clusters[i % clusters.length]).normalize();
			}
			// много слабых, единицы ярких
			float power = (float) Math.pow(random.nextFloat(), band ? 7 : 5);
			float heat = random.nextFloat();
			Vector3f color = heat < .16f ? new Vector3f(1, .72f, .48f) : heat < .34f ? new Vector3f(1, .92f, .76f) : heat < .70f ? new Vector3f(.92f, .95f, 1) : new Vector3f(.66f, .78f, 1);
			stars.put(at.x).put(at.y).put(at.z).put(power).put(color.x).put(color.y).put(color.z).put(random.nextFloat());
		}
		starVao = upload(stars.flip(), 4, 4);
		FloatBuffer cube = BufferUtils.createFloatBuffer(36 * 3);
		int[][] faces = {{0, 1, 2}, {1, 2, 0}, {2, 0, 1}};
		for (int[] f : faces) {
			for (int s = -1; s <= 1; s += 2) {
				float[][] quad = {{-1, -1}, {1, -1}, {1, 1}, {-1, -1}, {1, 1}, {-1, 1}};
				for (float[] q : quad) {
					float[] v = new float[3];
					v[f[0]] = s;
					v[f[1]] = q[0];
					v[f[2]] = q[1];
					cube.put(v);
				}
			}
		}
		domeVao = upload(cube.flip(), 3);
		noise = noise();
	}

	private static int noise() {
		java.nio.ByteBuffer random = BufferUtils.createByteBuffer(32 * 32 * 32);
		RandomSource source = RandomSource.create(1922);
		for (int i = 0; i < random.capacity(); i++) {
			random.put(i, (byte) source.nextInt(256));
		}
		int texture = GL11.glGenTextures();
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
		GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
		GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
		GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
		GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
		GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_R8, 32, 32, 32, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, random);
		GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
		return texture;
	}

	private static int upload(FloatBuffer data, int... sizes) {
		int vao = GL30.glGenVertexArrays();
		GlStateManager._glBindVertexArray(vao);
		GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, GL15.glGenBuffers());
		GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
		int stride = 0, offset = 0;
		for (int size : sizes) {
			stride += size * 4;
		}
		for (int i = 0; i < sizes.length; i++) {
			GL20.glEnableVertexAttribArray(i);
			GL20.glVertexAttribPointer(i, sizes[i], GL11.GL_FLOAT, false, stride, offset);
			offset += sizes[i] * 4;
		}
		GlStateManager._glBindVertexArray(0);
		GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
		BufferUploader.invalidate();
		return vao;
	}

	private static int at(int program, String name) {
		return GlStateManager._glGetUniformLocation(program, name);
	}

	private static int program(ResourceManager manager, String name) throws IOException {
		int program = GL20.glCreateProgram();
		for (int type : new int[]{GL20.GL_VERTEX_SHADER, GL20.GL_FRAGMENT_SHADER}) {
			String file = name + (type == GL20.GL_VERTEX_SHADER ? ".vsh" : ".fsh");
			int shader = GL20.glCreateShader(type);
			try (var in = manager.open(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "shaders/sky/" + file))) {
				GL20.glShaderSource(shader, new String(in.readAllBytes(), StandardCharsets.UTF_8));
			}
			GL20.glCompileShader(shader);
			if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
				throw new IOException(file + ": " + GL20.glGetShaderInfoLog(shader));
			}
			GL20.glAttachShader(program, shader);
			GL20.glDeleteShader(shader);
		}
		GL20.glBindAttribLocation(program, 0, "Place");
		GL20.glBindAttribLocation(program, 1, "Tint");
		GL20.glLinkProgram(program);
		if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
			throw new IOException(name + ": " + GL20.glGetProgramInfoLog(program));
		}
		return program;
	}
}
