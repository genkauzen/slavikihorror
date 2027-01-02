package ru.slaviki.horror.fest.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import ru.slaviki.horror.client.atmos.Atmosphere;
import ru.slaviki.horror.client.sky.SleighView;
import ru.slaviki.horror.fest.FestInit;

/**
 * Небо с открытки поверх ванильного: переливы по часам и погоде, гало в мороз, два слоя облаков, дальние горы.
 * С шейдерпаком Iris и в виде «ваниль» (F7) не рисуется. Весь кадр - несколько сотен вершин.
 */
public final class SkyPainter {
	private static final ResourceLocation CLOUD_LONG = FestInit.id("textures/sky/cloud_long.png"), CLOUD_PUFF = FestInit.id("textures/sky/cloud_puff.png"),
			RIDGE_FAR = FestInit.id("textures/sky/ridge_far.png"), RIDGE_NEAR = FestInit.id("textures/sky/ridge_near.png");

	/** Час суток, зенит, середина, полоса у горизонта, цвет облаков, сила длинных и кучевых */
	private record Hour(int time, int zenith, int middle, int low, int cloud, float streaks, float puffs) {
	}

	private static final Hour[] HOURS = {
			new Hour(0, 0x7394D1, 0xEBC2B2, 0xFFCC85, 0xFFDBB3, .85f, .35f),
			new Hour(2500, 0x669EDB, 0xA8D1EB, 0xDBEBF5, 0xFFF7F0, .45f, .6f),
			new Hour(6000, 0x4D9ED1, 0x8CD4E3, 0xD1F0F2, 0xFFFFFF, .3f, .55f),
			new Hour(10500, 0x5C94D1, 0xB8CCE6, 0xF2E6DB, 0xFFF2E6, .55f, .5f),
			new Hour(12000, 0x5C6BB3, 0xE69E9E, 0xFFAD66, 0xFFB894, .9f, .35f),
			new Hour(13100, 0x14245F, 0x2E428F, 0x7A6194, 0x6A608F, .6f, .25f),
			new Hour(14500, 0x040612, 0x080D1F, 0x0F172E, 0x1C2238, .3f, .2f),
			new Hour(21800, 0x040612, 0x080D1F, 0x0F172E, 0x1C2238, .3f, .2f),
			new Hour(23000, 0x5C6BA8, 0xC79EB3, 0xFFBD7A, 0xFFC7A8, .85f, .25f),
			new Hour(24000, 0x7394D1, 0xEBC2B2, 0xFFCC85, 0xFFDBB3, .85f, .35f)};

	private static final int[] RING = {-4, 2, 9, 22, 45, 90};
	private static final int AROUND = 24;

	private SkyPainter() {
	}

	public static boolean active(ClientLevel level) {
		return level != null && Atmosphere.customSky() && level.dimension() == Level.OVERWORLD && level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL;
	}

	/** Цвета часа: 0 зенит, 1 середина, 2 низ, 3 облака; [4] сила длинных и кучевых */
	private static float[][] palette(ClientLevel level, float partial) {
		float t = (level.getDayTime() % 24000) + partial;
		int i = 1;
		while (i < HOURS.length - 1 && HOURS[i].time < t) {
			i++;
		}
		Hour a = HOURS[i - 1], b = HOURS[i];
		float k = Mth.clamp((t - a.time) / (b.time - a.time), 0, 1);
		float[][] out = {mix(a.zenith, b.zenith, k), mix(a.middle, b.middle, k), mix(a.low, b.low, k), mix(a.cloud, b.cloud, k),
				{Mth.lerp(k, a.streaks, b.streaks), Mth.lerp(k, a.puffs, b.puffs)}};
		// в снег небо молочное: всё тянется к серому той же яркости
		float rain = level.getRainLevel(partial), light = ru.slaviki.horror.night.Night.daylight(level.getDayTime());
		float[][] grey = {{.60f, .64f, .70f}, {.72f, .75f, .80f}, {.78f, .80f, .84f}, {.66f, .69f, .75f}};
		float dim = .07f + .93f * light;
		for (int c = 0; c < 4; c++) {
			for (int n = 0; n < 3; n++) {
				out[c][n] = Mth.lerp(rain, out[c][n], grey[c][n] * dim);
			}
		}
		out[4][0] *= 1 - rain * .6f;
		out[4][1] = Mth.lerp(rain, out[4][1], 1);
		return out;
	}

	private static float[] mix(int a, int b, float k) {
		float[] out = new float[3];
		for (int i = 0; i < 3; i++) {
			int shift = 16 - i * 8;
			out[i] = Mth.lerp(k, a >> shift & 255, b >> shift & 255) / 255f;
		}
		return out;
	}

	/** Где солнце: та же ось, что у ванильного неба */
	private static Vector3f sun(ClientLevel level, float partial) {
		float a = level.getTimeOfDay(partial) * Mth.TWO_PI;
		return new Vector3f(-Mth.sin(a), Mth.cos(a), 0);
	}

	/** Переливы неба: после ванильного купола, но до солнца, луны и звёзд */
	public static void backdrop(ClientLevel level, float partial, Matrix4f pose) {
		float[][] p = palette(level, partial);
		Vector3f sun = sun(level, partial);
		float glow = Mth.clamp(1 - Math.abs(sun.y) * 2.2f, 0, 1);      // заря только у горизонта
		begin(pose);
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (int i = 0; i < AROUND; i++) {
			for (int r = 0; r < RING.length - 1; r++) {
				ring(buffer, p, sun, glow, r, i);
				ring(buffer, p, sun, glow, r, i + 1);
				ring(buffer, p, sun, glow, r + 1, i + 1);
				ring(buffer, p, sun, glow, r + 1, i);
			}
		}
		BufferUploader.drawWithShader(buffer.buildOrThrow());
		// смешивание оставляем включённым: ваниль включила его до нас и рисует им зарю
		end(true);
	}

	private static void ring(BufferBuilder buffer, float[][] p, Vector3f sun, float glow, int r, int i) {
		float a = i * Mth.TWO_PI / AROUND, e = RING[r] * Mth.DEG_TO_RAD;
		float x = Mth.cos(a) * Mth.cos(e), y = Mth.sin(e), z = Mth.sin(a) * Mth.cos(e);
		float[] color = r <= 1 ? p[2] : r <= 3 ? p[1] : p[0];
		// в сторону солнца заря ярче и выше, напротив остаётся холоднее
		float to = (x * sun.x + z * sun.z) * .5f + .5f;
		float warm = r <= 2 ? glow * (1 - to) * .65f : 0;
		float alpha = r == 0 ? 0 : r == 1 ? .8f : .93f;
		buffer.addVertex(x * 100, y * 100, z * 100).setColor(Mth.lerp(warm, color[0], p[1][0] * .8f), Mth.lerp(warm, color[1], p[1][1] * .82f),
				Mth.lerp(warm, color[2], p[1][2]), alpha);
	}

	/** Гало, первая звезда, облака и горы: поверх солнца, луны и звёзд */
	public static void scenery(ClientLevel level, float partial, Matrix4f pose, Vec3 eye) {
		float[][] p = palette(level, partial);
		float rain = level.getRainLevel(partial);
		Vector3f sun = sun(level, partial);
		begin(pose);
		halo(level, sun, rain);
		firstStar(level, partial, rain);
		float time = (level.getGameTime() % 1_200_000) + partial;
		float open = SleighView.flying() ? .08f : 1;
		// верхний слой ползёт медленнее нижнего и меньше смещается от шагов
		clouds(CLOUD_LONG, p[3], p[4][0] * open, 1.25f, .18f, time * .000018f + (float) (eye.x % 9000) / 9000, (float) (eye.z % 9000) / 9000);
		clouds(CLOUD_PUFF, p[3], p[4][1] * open * .8f, .75f, .22f, time * .00005f + (float) (eye.x % 3000) / 3000, time * .000012f + (float) (eye.z % 3000) / 3000);
		float[] fog = RenderSystem.getShaderFogColor();
		// горы того же тона, что туман, только чуть темнее и синее; дальние растворяются сильнее
		float slide = (float) Math.sin(eye.x / 900) * .03f + (float) Math.sin(eye.z / 1100) * .02f;
		ridge(RIDGE_FAR, 90, -4, 20, slide, tone(fog, p[0], .22f, .93f), .9f * (1 - rain * .7f));
		ridge(RIDGE_NEAR, 86, -6, 5.5f, slide * 2.2f + .37f, tone(fog, p[0], .2f, .86f), (1 - rain * .6f) * .85f);
		skirt(tone(fog, p[0], .1f, .74f), eye.y > 55 ? 1 - rain * .5f : 0);
		end(false);
	}

	private static float[] tone(float[] fog, float[] zenith, float cold, float dark) {
		return new float[]{Mth.lerp(cold, fog[0], zenith[0]) * dark, Mth.lerp(cold, fog[1], zenith[1]) * dark, Mth.lerp(cold, fog[2], zenith[2]) * dark};
	}

	private static void ridge(ResourceLocation texture, float radius, float bottom, float top, float shift, float[] color, float alpha) {
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, texture);
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		for (int i = 0; i < AROUND * 2; i++) {
			float a = i * Mth.TWO_PI / (AROUND * 2), b = (i + 1) * Mth.TWO_PI / (AROUND * 2);
			float u = i * 3f / (AROUND * 2) + shift, v = (i + 1) * 3f / (AROUND * 2) + shift;
			float ax = Mth.cos(a) * radius, az = Mth.sin(a) * radius, bx = Mth.cos(b) * radius, bz = Mth.sin(b) * radius;
			buffer.addVertex(ax, top, az).setUv(u, 0).setColor(color[0], color[1], color[2], alpha);
			buffer.addVertex(ax, bottom, az).setUv(u, 1).setColor(color[0], color[1], color[2], alpha);
			buffer.addVertex(bx, bottom, bz).setUv(v, 1).setColor(color[0], color[1], color[2], alpha);
			buffer.addVertex(bx, top, bz).setUv(v, 0).setColor(color[0], color[1], color[2], alpha);
		}
		BufferUploader.drawWithShader(buffer.buildOrThrow());
	}

	/** Сплошное под горами, чтобы между ними и миром не просвечивало небо */
	private static void skirt(float[] color, float alpha) {
		if (alpha <= 0) {
			return;
		}
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (int i = 0; i < AROUND; i++) {
			float a = i * Mth.TWO_PI / AROUND, b = (i + 1) * Mth.TWO_PI / AROUND;
			float ax = Mth.cos(a) * 85.8f, az = Mth.sin(a) * 85.8f, bx = Mth.cos(b) * 85.8f, bz = Mth.sin(b) * 85.8f;
			buffer.addVertex(ax, -6, az).setColor(color[0], color[1], color[2], alpha);
			buffer.addVertex(ax, -45, az).setColor(color[0], color[1], color[2], alpha);
			buffer.addVertex(bx, -45, bz).setColor(color[0], color[1], color[2], alpha);
			buffer.addVertex(bx, -6, bz).setColor(color[0], color[1], color[2], alpha);
		}
		BufferUploader.drawWithShader(buffer.buildOrThrow());
	}

	private static final int[] HIGH = {3, 8, 15, 26, 42, 64, 89};

	private static void clouds(ResourceLocation texture, float[] color, float cover, float scale, float low, float du, float dv) {
		if (cover < .02f) {
			return;
		}
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, texture);
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		for (int i = 0; i < AROUND; i++) {
			for (int r = 0; r < HIGH.length - 1; r++) {
				for (int[] c : new int[][]{{r, i}, {r, i + 1}, {r + 1, i + 1}, {r + 1, i}}) {
					float a = c[1] * Mth.TWO_PI / AROUND, e = HIGH[c[0]] * Mth.DEG_TO_RAD;
					float x = Mth.cos(a) * Mth.cos(e), y = Mth.sin(e), z = Mth.sin(a) * Mth.cos(e);
					// как плоский потолок облаков: к горизонту они сжимаются вдаль
					float k = scale / (y + low);
					buffer.addVertex(x * 95, y * 95, z * 95).setUv(x * k * .5f + du, z * k * .5f + dv)
							.setColor(color[0], color[1], color[2], cover * (c[0] == 0 ? 0 : c[0] == 1 ? .55f : .9f));
				}
			}
		}
		BufferUploader.drawWithShader(buffer.buildOrThrow());
	}

	/** В ясный мороз вокруг солнца и луны мягкое сияние и кольцо */
	private static void halo(ClientLevel level, Vector3f sun, float rain) {
		float frost = (1 - rain) * Atmosphere.snow();
		if (frost < .05f) {
			return;
		}
		boolean day = sun.y > 0;
		Vector3f to = day ? sun : new Vector3f(sun).negate();
		if (to.y < .06f) {
			return;
		}
		float strength = frost * Mth.clamp(to.y * 4, 0, 1) * (day ? 1 : .7f);
		float r = day ? 1 : .68f, g = day ? .9f : .8f, b = day ? .74f : 1;
		Vector3f side = new Vector3f(0, 0, 1), up = new Vector3f(side).cross(to).normalize();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		// радиус (в радианах) и яркость по кольцам: ядро, провал и узкое кольцо на 22 градусах
		float[][] rings = {{.05f, .22f}, {.16f, .07f}, {.30f, 0}, {.35f, 0}, {.385f, .13f}, {.43f, 0}};
		for (int i = 0; i < 40; i++) {
			for (int n = 0; n < rings.length - 1; n++) {
				point(buffer, to, side, up, rings[n], i, r, g, b, strength);
				point(buffer, to, side, up, rings[n + 1], i, r, g, b, strength);
				point(buffer, to, side, up, rings[n + 1], i + 1, r, g, b, strength);
				point(buffer, to, side, up, rings[n], i + 1, r, g, b, strength);
			}
		}
		BufferUploader.drawWithShader(buffer.buildOrThrow());
		RenderSystem.defaultBlendFunc();
	}

	private static void point(BufferBuilder buffer, Vector3f to, Vector3f side, Vector3f up, float[] ring, int i, float r, float g, float b, float strength) {
		float a = i * Mth.TWO_PI / 40, s = Mth.sin(ring[0]), c = Mth.cos(ring[0]);
		float x = to.x * c + (side.x * Mth.cos(a) + up.x * Mth.sin(a)) * s;
		float y = to.y * c + (side.y * Mth.cos(a) + up.y * Mth.sin(a)) * s;
		float z = to.z * c + (side.z * Mth.cos(a) + up.z * Mth.sin(a)) * s;
		buffer.addVertex(x * 98, y * 98, z * 98).setColor(r, g, b, ring[1] * strength);
	}

	/** Синий час: одна яркая звезда раньше остальных, на закате */
	private static void firstStar(ClientLevel level, float partial, float rain) {
		float t = level.getDayTime() % 24000 + partial;
		float shine = Mth.clamp((t - 12300) / 500, 0, 1) * Mth.clamp((14600 - t) / 900, 0, 1) * (1 - rain);
		if (shine <= 0) {
			return;
		}
		shine *= .85f + .15f * Mth.sin(t * .23f);
		Vector3f to = new Vector3f(-.72f, .52f, -.35f).normalize(), side = new Vector3f(to).cross(0, 1, 0).normalize(), up = new Vector3f(side).cross(to);
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		for (float[] s : new float[][]{{.9f, .1f}, {.1f, .9f}, {.28f, .28f}}) {
			for (float[] q : new float[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
				Vector3f at = new Vector3f(to).mul(97).add(new Vector3f(side).mul(q[0] * s[0])).add(new Vector3f(up).mul(q[1] * s[1]));
				buffer.addVertex(at.x, at.y, at.z).setColor(.92f, .95f, 1, shine * (s[0] == s[1] ? .9f : .55f));
			}
		}
		BufferUploader.drawWithShader(buffer.buildOrThrow());
		RenderSystem.defaultBlendFunc();
	}

	private static void begin(Matrix4f pose) {
		RenderSystem.getModelViewStack().pushMatrix().set(pose);
		RenderSystem.applyModelViewMatrix();
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
	}

	/** depthMask остаётся выключенным: ванильный renderSky держит его так до конца */
	private static void end(boolean blend) {
		RenderSystem.enableCull();
		RenderSystem.enableDepthTest();
		RenderSystem.defaultBlendFunc();
		if (!blend) {
			RenderSystem.disableBlend();
		}
		RenderSystem.getModelViewStack().popMatrix();
		RenderSystem.applyModelViewMatrix();
	}
}
