package ru.slaviki.horror.client.atmos;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.client.DarkNight;
import ru.slaviki.horror.client.FlareLight;
import ru.slaviki.horror.client.HeldLight;
import ru.slaviki.horror.client.intruder.GrabView;
import ru.slaviki.horror.gear.client.CameraView;
import ru.slaviki.horror.gear.client.MonitorCapture;
import ru.slaviki.horror.night.Eyes;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.client.FarLights;

/**
 * Картинка как в главном меню: синий туман, тёплые ореолы ламп, чёрные силуэты. Работает без Iris и вместе с Sodium.
 * F7 переключает: полностью, мягко, ваниль. С включённым шейдерпаком Iris отключается сама.
 */
public final class Atmosphere {
	private static final Logger LOG = LogUtils.getLogger();
	private static final Path SAVED = FabricLoader.getInstance().getConfigDir().resolve("slaviki-look.txt");

	/** Сила картинки */
	public enum Look { FULL, FILM, SOFT, VANILLA }

	private static Look look = Look.FULL;
	private static Program fog;
	private static Program upsample;
	private static Program grade;
	private static Program shade;
	private static Program flakes;
	private static Program beam;
	private static LightVolume volume;
	private static int vao;
	private static int half;
	private static int halfColor;
	private static int copy;
	private static int glow, glowBuffer;
	/** Во сколько раз туман мельче экрана: он мягкий, на больших экранах разницы не видно */
	private static int part = 2;
	/** Для замеров в студии, что из картинки сколько стоит: 1 туман, 2 тени, 4 растяжка, 8 хлопья, 16 цвет, 32 копия глубины, 64 луч фонарика */
	public static int skip;
	private static TextureTarget depth;
	private static int width;
	private static int height;
	private static boolean broken;
	/** К какому свету привыкли глаза и сколько его сейчас */
	private static float used = -1, usedBefore, light;
	private static ClientLevel eyesIn;
	private static Method iris;
	private static Object irisApi;
	private static boolean irisPack;

	private Atmosphere() {
	}

	public static void init() {
		load();
		KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.slavikihorror.look", InputConstants.KEY_F7, "key.categories.misc"));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			irisPack = irisInUse();
			while (key.consumeClick()) {
				set(Look.values()[(look.ordinal() + 1) % Look.values().length]);
				mc.gui.setOverlayMessage(Component.translatable("hud.slavikihorror.look." + look.name().toLowerCase(java.util.Locale.ROOT)), false);
			}
			if (mc.level != null && mc.player != null) {
				eyes(mc);
				Fright.tick(mc);
				Snow.tick(mc.level, mc.gameRenderer.getMainCamera().getPosition());
			}
		});
		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
			@Override
			public ResourceLocation getFabricId() {
				return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "atmosphere");
			}

			@Override
			public void onResourceManagerReload(ResourceManager manager) {
				RenderSystem.recordRenderCall(() -> build(manager));
			}
		});
		WorldRenderEvents.LAST.register(context -> {
			fog(context);
			Beam.eyes(context);
			ru.slaviki.horror.client.sky.SleighView.render(context);
			// свет далёких вышек пробивается сквозь туман, поэтому рисуется после него
			FarLights.render(context, strength() > 0 && DarkNight.applies(context.world()) ? mist(context.world().getDayTime()) : .15f);
		});
		if (FabricLoader.getInstance().isModLoaded("iris")) {
			try {
				Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				irisApi = api.getMethod("getInstance").invoke(null);
				iris = api.getMethod("isShaderPackInUse");
			} catch (ReflectiveOperationException e) {
				LOG.warn("Iris другой версии, картинка о шейдерпаке не узнает", e);
			}
		}
		irisPack = irisInUse();
	}

	private static void eyes(Minecraft mc) {
		light = DarkNight.applies(mc.level) ? DarkNight.at(mc.level, mc.gameRenderer.getMainCamera().getPosition()) : 1;
		if (mc.level != eyesIn || used < 0) {
			eyesIn = mc.level;
			used = light;      // вошёл в мир - уже привык
		}
		usedBefore = used;
		used = Eyes.adapt(used, light);
	}

	public static void set(Look next) {
		look = next;
		try {
			Files.writeString(SAVED, look.name());
		} catch (IOException e) {
			LOG.warn("Не сохранился вид", e);
		}
	}

	/** Ночное небо использует те же F7 и проверку Iris, что и атмосфера. */
	public static boolean customSky() {
		return strength() > 0;
	}

	/** Осадки рисуют наши хлопья, а не игра */
	public static boolean ownSnow() {
		return customSky() && Snow.cold() > .5f && ru.slaviki.horror.night.Weather.now() != ru.slaviki.horror.night.Weather.Kind.THAW;
	}

	/** 1 - вокруг зима и картинка мода включена */
	public static float snow() {
		return customSky() ? Snow.cold() : 0;
	}

	/** Насколько небо затянуто зимней мутью */
	public static float pale() {
		return Math.min(.92f, Snow.murk() * .85f) * strength();
	}

	private static void load() {
		try {
			if (Files.exists(SAVED)) {
				look = Look.valueOf(Files.readString(SAVED).trim());
			}
		} catch (IOException | IllegalArgumentException e) {
			LOG.warn("Не прочитался вид", e);
		}
	}

	private static void build(ResourceManager manager) {
		try {
			Program[] next = {new Program(manager, "fog"), new Program(manager, "upsample"), new Program(manager, "grade"), new Program(manager, "shade"),
					new Program(manager, "flakes", "flakes"), new Program(manager, "beam")};
			if (fog != null) {
				fog.close();
				upsample.close();
				grade.close();
				shade.close();
				flakes.close();
				beam.close();
			}
			fog = next[0];
			upsample = next[1];
			grade = next[2];
			shade = next[3];
			flakes = next[4];
			beam = next[5];
			broken = false;
		} catch (IOException e) {
			broken = true;      // игра остаётся с ванильной картинкой
			LOG.error("Шейдер не собрался", e);
		}
	}

	private static float strength() {
		if (look == Look.VANILLA || broken || fog == null) {
			return 0;
		}
		return irisPack ? 0 : look == Look.SOFT ? .5f : 1;
	}

	public static boolean irisActive() {
		return irisPack;
	}

	private static boolean irisInUse() {
		if (iris != null) {
			try {
				return (boolean) iris.invoke(irisApi);
			} catch (ReflectiveOperationException e) {
				iris = null;
			}
		}
		return false;
	}

	private static void fog(WorldRenderContext context) {
		if (MonitorCapture.active()) {
			return;
		}
		float strength = strength();
		ClientLevel level = context.world();
		if (strength == 0 || !DarkNight.applies(level) || context.camera().getFluidInCamera() != FogType.NONE) {
			Beam.clear();
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		RenderTarget main = mc.getMainRenderTarget();
		Keep keep = new Keep();
		size(main.width, main.height);
		if ((skip & 32) == 0) {
			depth.copyDepthFrom(main);      // читать глубину буфера, в который рисуешь, нельзя: на Apple это чёрные точки
		}
		Vec3 eye = context.camera().getPosition();
		volume.update(level, eye);

		float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
		float day = Night.daylight(level.getDayTime());
		float rain = level.getRainLevel(partial);
		float open = level.getBrightness(LightLayer.SKY, BlockPos.containing(eye)) / 15f;
		// днём лёгкая дымка, в сумерках и ночью стена
		Snow.frame(level, partial);
		float cold = Snow.cold(), murk = Snow.murk();
		// зимой муть есть всегда; ночью остаётся и своя густота этой ночи
		float density = Mth.lerp(day, .044f * Math.max(mist(level.getDayTime()), .55f * Math.min(murk, 1.2f)), .0056f + .0066f * murk) * (1 + 1.1f * rain * (1 - cold)) * strength;
		float storm = ru.slaviki.horror.night.Storm.force(level, partial);
		density *= 1 + storm * Mth.lerp(day, .5f, 3.2f) * (1 - .85f * cold);      // днём в шторм видно на несколько десятков блоков
		if (ru.slaviki.horror.frost.Climate.storm(level)) {
			density = Math.max(density, .105f * strength);      // в метель видимость около 20 блоков
		}
		float fogBank = ru.slaviki.horror.night.Weather.presence(ru.slaviki.horror.night.Weather.Kind.FOG, level.getGameTime(), partial);
		if (fogBank > 0f) {
			float bankWave = (float) (.85 + .3 * (.5 + .5 * Math.sin((level.getDayTime() + partial) / 480.0)));
			float fogDensity = Mth.lerp(day, .048f, .034f) * bankWave * strength;
			density = Mth.lerp(fogBank, density, Math.min(.052f * strength, Math.max(density, fogDensity)));
		}
		if (CameraView.active()) {
			density *= .3f;      // объектив светит невидимым светом: туман прячет только даль, а не того, кто стоит в десяти шагах
		}
		density *= 1 - .6f * DarkNight.flash();      // во вспышке туман прозрачнее: силуэт должен читаться
		float flash = DarkNight.flash() * .8f;
		// ночью холодная синева, днём серое небо
		double r = Mth.lerp(day, .078, .56 + .10 * cold) + flash * .30, g = Mth.lerp(day, .112, .62 + .08 * cold) + flash * .34, b = Mth.lerp(day, .160, .68 + .06 * cold) + flash * .42;
		// в дождь ночной туман не светится; в ясную ночь он почти чёрный и наливается синим, только когда выходит луна: тогда и видно, кто в нём стоял
		double moon = .30 + .55 * (Night.gleam(level.getGameTime()) - .62) / 1.25;
		double black = Mth.lerp(day, (1 - .85f * DarkNight.clouds(level)) * moon, 1);
		r *= black;
		g *= black;
		b *= black;
		double dusk = 4 * day * (1 - day);
		r += .05 * dusk;
		g -= .02 * dusk;
		if (fogBank > 0f) {
			double tint = fogBank * .45;
			r = Mth.lerp(tint, r, Mth.lerp(day, .09, .60));
			g = Mth.lerp(tint, g, Mth.lerp(day, .12, .65));
			b = Mth.lerp(tint, b, Mth.lerp(day, .16, .70));
		}
		float dull = 1 - .25f * rain * day;

		Matrix4f inverse = new Matrix4f(context.projectionMatrix()).mul(context.positionMatrix()).invert();
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, half);
		GlStateManager._viewport(0, 0, width / part, height / part);     // мимо кэша игры нельзя: она решит, что размер не менялся
		RenderSystem.disableBlend();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		GlStateManager._glBindVertexArray(vao);
		fog.use();
		flat(0, depth.getDepthTextureId());
		solid(1, volume.texture);
		solid(2, volume.noise);
		flat(3, main.getColorTextureId());
		fog.set("uScene", 3);
		fog.set("uDepth", 0);
		fog.set("uLight", 1);
		fog.set("uNoise", 2);
		fog.set("uInverse", inverse);
		fog.set("uCamera", eye.x - volume.x, eye.y - volume.y, eye.z - volume.z);
		fog.set("uSize", LightVolume.WIDE, LightVolume.HIGH, LightVolume.WIDE);
		// шум повторяется, поэтому координаты держим небольшими: иначе у края мира он пойдёт ступеньками
		fog.set("uWorld", eye.x % 8192, eye.y, eye.z % 8192);
		fog.set("uSky", r * dull, g * dull, b * dull);
		fog.set("uWarm", 1.0, .64, .34);
		fog.set("uOpen", open);
		fog.set("uDensity", density);
		fog.set("uGround", (float) Mth.lerp(cold, level.getSeaLevel() + 2., Snow.ground(level.getSeaLevel() + 2)));
		fog.set("uCold", cold);
		fog.set("uLift", 16 + 24 * cold * Math.max(day, rain));
		fog.set("uUpper", .35f + cold * (.40f * day + .45f * rain));
		fog.set("uWind", 1 + Snow.wind() * .6f);
		fog.set("uTime", (level.getGameTime() % 72000 + partial) / 20f);
		fog.set("uFar", Math.min(180, mc.gameRenderer.getRenderDistance()));
		// у камеры на штативе своя таблица света, с ночным зрением темноты нет вовсе
		boolean lit = CameraView.active() || mc.player != null && mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
		fog.set("uNear", lit ? 0 : Eyes.NEAR);
		fog.set("uNight", .47f * DarkNight.open(level) + .5f * FlareLight.light());
		float[] lamps = HeldLight.lamps(eye);
		fog.set("uLamps", lamps.length / 4);
		if (lamps.length > 0) {
			fog.set("uLamp", lamps);
		}
		Beam.frame(level, eye, partial);
		Beam.send(fog);
		if ((skip & 1) == 0) {
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
		}
		if ((skip & 2) == 0) {
			shade(inverse, strength);
		}
		if ((skip & 64) == 0 && Beam.count() > 0 && volume.ready) {
			beam(main, inverse, eye, strength, partial);
		}
		if ((skip & 4) == 0) {
			spread(main);
		}
		Matrix4f view = new Matrix4f(context.projectionMatrix()).mul(context.positionMatrix());
		solid(1, volume.texture);
		if ((skip & 8) == 0) {
			Snow.draw(flakes, view, eye, volume, new double[]{r * dull, g * dull, b * dull}, (level.getGameTime() % 72000 + partial) / 20f, strength, height, lamps);
		}
		keep.restore();
	}

	/** Мягкие тени в углах и под предметами. Идут в прозрачность уже готового тумана: темнеет предмет, а не туман перед ним, и растягивать второй раз не надо. */
	private static void shade(Matrix4f inverse, float strength) {
		RenderSystem.enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ZERO, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_SRC_ALPHA);
		shade.use();
		flat(0, depth.getDepthTextureId());
		shade.set("uDepth", 0);
		shade.set("uInverse", inverse);
		shade.set("uTexel", (float) part / width, (float) part / height);
		shade.set("uStrength", strength);
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
	}

	/** Луч фонарика на том, что он освещает: добавляется к кадру до тумана, поэтому туман ложится поверх */
	private static void beam(RenderTarget main, Matrix4f inverse, Vec3 eye, float strength, float partial) {
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
		flat(0, copy);
		GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
		main.bindWrite(true);
		RenderSystem.enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
		beam.use();
		flat(0, copy);
		solid(1, volume.texture);
		flat(2, depth.getDepthTextureId());
		beam.set("uColor", 0);
		beam.set("uLight", 1);
		beam.set("uDepth", 2);
		beam.set("uInverse", inverse);
		beam.set("uCamera", eye.x - volume.x, eye.y - volume.y, eye.z - volume.z);
		beam.set("uSize", LightVolume.WIDE, LightVolume.HIGH, LightVolume.WIDE);
		beam.set("uTexel", 1f / width, 1f / height);
		beam.set("uStrength", .62f * Math.min(1, strength * 1.5f));
		Beam.send(beam);
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
	}

	/** Растянуть уменьшенную картинку на экран, не пуская её через края предметов */
	private static void spread(RenderTarget main) {
		main.bindWrite(true);
		RenderSystem.enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
		upsample.use();
		flat(0, halfColor);
		flat(1, depth.getDepthTextureId());
		upsample.set("uFog", 0);
		upsample.set("uDepth", 1);
		upsample.set("uTexel", (float) part / width, (float) part / height);
		upsample.set("uPlanes", .05f, Minecraft.getInstance().gameRenderer.getDepthFar());
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
	}

	/** Ночи разные: одна ясная, со звёздами, другая глухая. Меняется в полдень, когда этого не видно. */
	private static float mist(long time) {
		float roll = net.minecraft.util.RandomSource.create((time + 18000) / 24000 * 7349 + 3).nextFloat();
		return roll < .35f ? .30f : roll < .75f ? .62f : 1.1f;
	}

	/** После руки, до интерфейса */
	public static void grade() {
		if (MonitorCapture.active()) {
			return;
		}
		float strength = strength();
		Minecraft mc = Minecraft.getInstance();
		if (strength == 0 || mc.level == null || (skip & 16) != 0) {
			return;
		}
		RenderTarget main = mc.getMainRenderTarget();
		Keep keep = new Keep();
		size(main.width, main.height);
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
		flat(0, copy);
		GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
		// свечению полный размер не нужен: размываем уменьшенную копию
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, glowBuffer);
		GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width / 4, height / 4, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
		flat(1, glow);
		GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
		main.bindWrite(true);
		RenderSystem.disableBlend();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		GlStateManager._glBindVertexArray(vao);
		grade.use();
		grade.set("uColor", 0);
		grade.set("uGlow", 1);
		// у камеры на штативе свой цвет и своя виньетка: наши тени и привыкание глаз съедали у неё последний свет
		grade.set("uStrength", CameraView.active() ? 0 : strength);
		grade.set("uFilm", look == Look.FILM ? 1f : 0f);
		grade.set("uCold", Snow.cold());
		grade.set("uNight", 1 - Night.daylight(mc.level.getDayTime()));
		grade.set("uTime", mc.level.getGameTime() % 1200 / 20f);
		float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
		float fright = Fright.force(partial);
		grade.set("uFear", Math.min(1.6f, GrabView.force(partial) * 1.5f + fright * .28f));
		grade.set("uShock", Math.min(1f, fright * 1.12f));
		grade.set("uEyes", used < 0 ? 1 : Eyes.gain(Mth.lerp(partial, usedBefore, used), light));
		grade.set("uBlack", GrabView.black(partial));
		grade.set("uLids", ru.slaviki.horror.home.client.HomeClient.scene() ? ru.slaviki.horror.home.client.HomeClient.eyes(partial) : 1);
		grade.set("uBlood", Math.max(GrabView.blood(partial), ru.slaviki.horror.home.client.HomeClient.blood(partial)));
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
		keep.restore();
	}

	private static void flat(int unit, int texture) {
		GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
		GlStateManager._bindTexture(texture);
	}

	private static void solid(int unit, int texture) {
		GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
		GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
	}

	private static void size(int w, int h) {
		if (volume == null) {
			volume = new LightVolume();
			vao = GL30.glGenVertexArrays();
			half = GL30.glGenFramebuffers();
			halfColor = GL11.glGenTextures();
			copy = GL11.glGenTextures();
			glow = GL11.glGenTextures();
			glowBuffer = GL30.glGenFramebuffers();
		}
		if (w == width && h == height) {
			return;
		}
		part = w > 2000 ? 3 : 2;
		width = w;
		height = h;
		if (depth != null) {
			depth.destroyBuffers();
		}
		depth = new TextureTarget(w, h, true, Minecraft.ON_OSX);
		flat(0, halfColor);
		GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, w / part, h / part, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
		linear(GL11.GL_LINEAR);
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, half);
		GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, halfColor, 0);
		flat(0, copy);
		GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
		linear(GL11.GL_LINEAR);
		flat(0, glow);
		GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w / 4, h / 4, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
		linear(GL11.GL_LINEAR_MIPMAP_LINEAR);
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, glowBuffer);
		GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, glow, 0);
	}

	private static void linear(int min) {
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, min);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
	}

	/** Возвращает OpenGL в то состояние, которого ждут игра и Sodium */
	private static final class Keep {
		private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
		private final int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		private final int array = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
		private final int[] textures = new int[4];

		Keep() {
			for (int i = 0; i < textures.length; i++) {
				GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
				textures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			}
		}

		void restore() {
			for (int i = 0; i < textures.length; i++) {
				solid(i, 0);
				flat(i, textures[i]);
			}
			GlStateManager._activeTexture(unit);
			GlStateManager._glUseProgram(program);
			GlStateManager._glBindVertexArray(array);
			BufferUploader.invalidate();
			Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
			RenderSystem.defaultBlendFunc();
			RenderSystem.disableBlend();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
		}
	}
}
