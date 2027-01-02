package ru.slaviki.studio;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.studio.mixin.MinecraftAccessor;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

/**
 * Съёмка: своя камера, туман, кадры 1920x1080 (рендер 4K, сжатый вдвое) и видео.
 * Пока идёт запись, время игры идёт по кадрам видео, а не по часам: рывков нет, даже если рендер медленный.
 */
public final class Studio {
	static final int HEIGHT = Integer.parseInt(System.getenv().getOrDefault("STUDIO_HEIGHT", "1080"));
	static final int WIDTH = HEIGHT * 16 / 9;
	/** Кадры видео рисуются в свой размер: в 4K мак захлёбывается. Снимки остаются со сглаживанием. */
	private static final int SCALE = 2;

	/** Кадр камеры: откуда, куда, угол обзора, наклон */
	public record Cam(Vec3 eye, Vec3 target, float fov, float roll) {
		Cam lerp(Cam to, double t) {
			return new Cam(eye.lerp(to.eye, t), target.lerp(to.target, t),
					(float) Mth.lerp(t, fov, to.fov), (float) Mth.lerp(t, roll, to.roll));
		}
	}

	public record Fog(float start, float end, float r, float g, float b) { }

	@FunctionalInterface
	interface Path3 {
		/** t от 0 до 1 */
		Cam at(double t);
	}

	private static Path3 path;
	private static double pathStart;
	private static double pathTicks;
	private static float shake;
	public static volatile Fog fog;
	/** Рисовать в записи экран мода: приборы, цель, плашки */
	static boolean overlay;

	private static long ticks;

	private static final Queue<String> SHOTS = new ArrayDeque<>();
	private static final TextureTarget[] TARGETS = new TextureTarget[SCALE + 1];
	/** Идёт рендер кадра, а не экрана */
	public static boolean capturing;

	private static volatile boolean recording;
	private static final Semaphore SERVER_TICKS = new Semaphore(0);
	private static double virtualTime;
	private static long skew;
	private static double frameMs;
	private static boolean frameReady;
	private static int frames;
	private static Process ffmpeg;
	private static OutputStream video;

	private static final AtomicInteger PENDING = new AtomicInteger();
	private static final Semaphore QUEUE = new Semaphore(4);
	private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "studio-writer");
		thread.setDaemon(true);
		return thread;
	});

	private Studio() { }

	// ---------- камера ----------

	static void camera(Cam cam) {
		path = t -> cam;
		pilot = null;
		pathTicks = 0;
	}

	static void animate(Path3 next, double duration) {
		path = next;
		pilot = null;
		pathStart = ticks;
		pathTicks = duration;
	}

	static void cameraOff() {
		path = null;
		pilot = null;
		shake = 0;
	}

	/** Камера, которая думает сама: раз в тик даёт новое место, между тиками плывёт */
	private static java.util.function.UnaryOperator<Cam> pilot;
	private static Cam was, is;

	static void pilot(java.util.function.UnaryOperator<Cam> next) {
		pilot = next;
		was = is = next == null ? null : next.apply(null);
	}

	static void shake(float amount) {
		shake = amount;
	}

	static boolean moving() {
		return path != null && ticks < pathStart + pathTicks;
	}

	/** null = обычная камера игрока */
	public static Cam current(float partialTick) {
		Path3 p = pilot != null && is != null ? t -> was.lerp(is, partialTick) : path;
		if (p == null) {
			return null;
		}
		double now = ticks + partialTick;
		Cam cam = p.at(pathTicks <= 0 ? 1 : Mth.clamp((now - pathStart) / pathTicks, 0, 1));
		if (shake > 0) {
			// дыхание оператора: медленные несовпадающие волны
			double a = Math.sin(now * .071) + .5 * Math.sin(now * .173 + 1.7) + .2 * Math.sin(now * .41 + .3);
			double b = Math.sin(now * .059 + 2.1) + .5 * Math.sin(now * .147 + .6) + .2 * Math.sin(now * .37 + 1.1);
			double reach = cam.target.distanceTo(cam.eye) * .012 * shake;
			cam = new Cam(cam.eye.add(a * .012 * shake, b * .010 * shake, 0), cam.target.add(b * reach, a * reach, 0),
					cam.fov, cam.roll + (float) (a * .25 * shake));
		}
		return cam;
	}

	// ---------- время ----------

	/** Конец клиентского тика */
	static void onTick() {
		ticks++;
		if (pilot != null) {
			was = is;
			is = pilot.apply(is);
			was = was == null ? is : was;
		}
		if (recording) {
			SERVER_TICKS.release();
		}
	}

	/** Подменяет часы игры, вызывается раз за кадр */
	public static long time(long real) {
		if (!recording) {
			return real - skew;
		}
		// сервер мира не успел за клиентом: ждём, кадр не снимаем
		frameReady = SERVER_TICKS.availablePermits() <= 1;
		if (frameReady) {
			virtualTime += frameMs;
		}
		skew = real - (long) virtualTime;
		return (long) virtualTime;
	}

	/** Можно ли серверу мира сделать тик */
	public static boolean serverMayTick() {
		return !recording || SERVER_TICKS.tryAcquire();
	}

	// ---------- съёмка ----------

	static void shot(String name) {
		SHOTS.add(name);
	}

	static boolean busy() {
		return !SHOTS.isEmpty() || PENDING.get() > 0;
	}

	static boolean isRecording() {
		return recording;
	}

	/** Время в ролике */
	static double seconds() {
		return frames * frameMs / 1000;
	}

	static void startRecording(String name, int fps, boolean film) throws IOException {
		Path out = output("video", name + ".mp4");
		String filter = (film ? "eq=saturation=0.85:gamma=1.18:contrast=1.05,vignette=PI/6,noise=alls=4:allf=t," : "")
				+ "scale=out_color_matrix=bt709:out_range=tv";
		String binary = System.getenv().getOrDefault("STUDIO_FFMPEG", "ffmpeg");
		List<String> command = new ArrayList<>(List.of(binary, "-y", "-loglevel", "error",
				"-f", "rawvideo", "-pix_fmt", "rgb24", "-s", WIDTH + "x" + HEIGHT, "-r", String.valueOf(fps), "-i", "-",
				"-vf", filter, "-c:v", "libx264", "-preset", "medium", "-crf", film ? "21" : "15", "-pix_fmt", "yuv420p",
				"-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-movflags", "+faststart", out.toString()));
		ffmpeg = new ProcessBuilder(command).redirectErrorStream(true)
				.redirectOutput(new File(Minecraft.getInstance().gameDirectory, "studio-ffmpeg.log")).start();
		video = ffmpeg.getOutputStream();
		SERVER_TICKS.drainPermits();
		virtualTime = net.minecraft.Util.getMillis() - skew;
		frameMs = 1000.0 / fps;
		frames = 0;
		frameReady = false;
		Sounds.start(out);
		recording = true;
	}

	static void stopRecording() {
		if (!recording) {
			return;
		}
		recording = false;
		Sounds.stop();
		OutputStream stream = video;
		Process process = ffmpeg;
		PENDING.incrementAndGet();
		WRITER.execute(() -> {
			try {
				stream.close();
				int code = process.waitFor();
				if (code != 0) {
					throw new IOException("ffmpeg завершился с кодом " + code + ", см. run/studio-ffmpeg.log");
				}
			} catch (IOException | InterruptedException e) {
				e.printStackTrace();
			} finally {
				PENDING.decrementAndGet();
			}
		});
	}

	/** Перед кадром на экран. true = экран в этот раз не перерисовывать */
	public static boolean beforeRender(Minecraft mc, DeltaTracker delta) {
		if (mc.level == null || mc.player == null) {
			return false;
		}
		String shot = SHOTS.peek();
		if (shot != null) {
			NativeImage image = capture(mc, delta, SCALE);
			PENDING.incrementAndGet();
			SHOTS.poll();
			WRITER.execute(() -> {
				try (image) {
					writePng(shrink(image, SCALE), output("photo", shot + ".png"));
				} catch (IOException e) {
					e.printStackTrace();
				} finally {
					PENDING.decrementAndGet();
				}
			});
		}
		if (!recording) {
			return false;
		}
		if (frameReady) {
			frameReady = false;
			NativeImage image = capture(mc, delta, 1);
			OutputStream stream = video;
			QUEUE.acquireUninterruptibly();
			PENDING.incrementAndGet();
			WRITER.execute(() -> {
				try (image) {
					stream.write(shrink(image, 1));
				} catch (IOException e) {
					e.printStackTrace();
				} finally {
					QUEUE.release();
					PENDING.decrementAndGet();
				}
			});
			frames++;
		}
		return true;      // окно показывает снятые кадры, второй раз мир не рисуем
	}

	/** Рендер мира в отдельный буфер, окно игры не трогаем */
	private static NativeImage capture(Minecraft mc, DeltaTracker delta, int scale) {
		int w = WIDTH * scale;
		int h = HEIGHT * scale;
		if (TARGETS[scale] == null) {
			TARGETS[scale] = new TextureTarget(w, h, true, Minecraft.ON_OSX);
		}
		TextureTarget target = TARGETS[scale];
		Window window = mc.getWindow();
		RenderTarget main = mc.getMainRenderTarget();
		int oldWidth = window.getWidth();
		int oldHeight = window.getHeight();
		capturing = true;
		try {
			((MinecraftAccessor) mc).studio$setMainRenderTarget(target);
			window.setWidth(w);
			window.setHeight(h);
			target.bindWrite(true);
			mc.gameRenderer.renderLevel(delta);
			mc.renderBuffers().bufferSource().endBatch();
			ru.slaviki.horror.gear.client.StudioTablet.effect(target, delta.getGameTimeDeltaTicks());
			if (mc.screen != null) {
				screen(mc, delta, scale);
			} else if (!mc.options.hideGui) {
				badge(mc, delta, window, scale);
			}
			show(target, main);
			return Screenshot.takeScreenshot(target);
		} finally {
			capturing = false;
			window.setWidth(oldWidth);
			window.setHeight(oldHeight);
			if (restore > 0) {
				window.setGuiScale(restore);
				restore = 0;
			}
			((MinecraftAccessor) mc).studio$setMainRenderTarget(main);
			main.bindWrite(true);
		}
	}

	/** Снятый кадр в окно игры, с полями по пропорциям */
	private static void show(RenderTarget from, RenderTarget to) {
		float k = Math.min((float) to.width / from.width, (float) to.height / from.height);
		int w = Math.round(from.width * k), h = Math.round(from.height * k), x = (to.width - w) / 2, y = (to.height - h) / 2;
		to.clear(Minecraft.ON_OSX);
		com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER, from.frameBufferId);
		com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
		com.mojang.blaze3d.platform.GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, x, y, x + w, y + h, org.lwjgl.opengl.GL11C.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11C.GL_LINEAR);
		from.bindWrite(true);
	}

	/** Открытый экран (планшет, терминал) поверх мира, в размер кадра */
	private static void screen(Minecraft mc, DeltaTracker delta, int scale) {
		Window window = mc.getWindow();
		double oldScale = window.getGuiScale();
		int w = mc.screen.width, h = mc.screen.height;
		window.setGuiScale(4 * scale);
		// журнал и вопросы раскладывают страницу при открытии: размер кадра говорим им по-настоящему, один раз
		if (recording && (w != window.getGuiScaledWidth() || h != window.getGuiScaledHeight())) {
			mc.screen.resize(mc, window.getGuiScaledWidth(), window.getGuiScaledHeight());
			w = mc.screen.width;
			h = mc.screen.height;
		}
		mc.screen.width = window.getGuiScaledWidth();
		mc.screen.height = window.getGuiScaledHeight();
		try {
			mc.gameRenderer.render(delta, false);
		} finally {
			if (mc.screen != null) {
				mc.screen.width = w;
				mc.screen.height = h;
			}
			restore = oldScale;
		}
	}

	/** Из всего экрана игрока в кадр идёт только жетон: полоски и прицел съёмке не нужны */
	private static void badge(Minecraft mc, DeltaTracker delta, Window window, int scale) {
		double old = window.getGuiScale();
		window.setGuiScale(4 * scale);
		var ortho = new org.joml.Matrix4f().setOrtho(0, (float) (window.getWidth() / window.getGuiScale()), (float) (window.getHeight() / window.getGuiScale()), 0, 1000, 21000);
		com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);
		com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(ortho, com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
		var stack = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
		stack.pushMatrix();
		stack.translation(0, 0, -11000);
		com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
		com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
		var graphics = new net.minecraft.client.gui.GuiGraphics(mc, mc.renderBuffers().bufferSource());
		ru.slaviki.horror.client.Rimed.render(graphics, delta.getGameTimeDeltaPartialTick(false));
		ru.slaviki.horror.client.intruder.GrabView.hud(graphics, delta.getGameTimeDeltaPartialTick(false));
		ru.slaviki.horror.client.badge.BadgeView.render(graphics, delta.getGameTimeDeltaPartialTick(false));
		ru.slaviki.horror.gear.client.StudioTablet.hud(graphics, delta);
		if (overlay) {
			net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.invoker().onHudRender(graphics, delta);
		}
		graphics.flush();
		stack.popMatrix();
		com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
		restore = old;
	}

	private static double restore;

	/** Среднее по 2x2: сглаживает края и мелкие пиксели текстур */
	private static byte[] shrink(NativeImage image, int scale) {
		int[] src = image.getPixelsRGBA();
		int stride = WIDTH * scale;
		byte[] out = new byte[WIDTH * HEIGHT * 3];
		IntStream.range(0, HEIGHT).parallel().forEach(y -> {
			int o = y * WIDTH * 3;
			for (int x = 0; x < WIDTH; x++) {
				int i = y * scale * stride + x * scale;
				int a = src[i];
				if (scale == 1) {
					out[o++] = (byte) a;
					out[o++] = (byte) (a >> 8);
					out[o++] = (byte) (a >> 16);
					continue;
				}
				int b = src[i + 1];
				int c = src[i + stride];
				int d = src[i + stride + 1];
				for (int shift = 0; shift < 24; shift += 8) {
					out[o++] = (byte) (((a >> shift & 255) + (b >> shift & 255) + (c >> shift & 255) + (d >> shift & 255) + 2) >> 2);
				}
			}
		});
		return out;
	}

	private static void writePng(byte[] rgb, Path file) throws IOException {
		try (NativeImage image = new NativeImage(WIDTH, HEIGHT, false)) {
			for (int y = 0, i = 0; y < HEIGHT; y++) {
				for (int x = 0; x < WIDTH; x++, i += 3) {
					image.setPixelRGBA(x, y, 0xFF000000 | (rgb[i + 2] & 255) << 16 | (rgb[i + 1] & 255) << 8 | rgb[i] & 255);
				}
			}
			image.writeToFile(file);
		}
	}

	private static Path output(String kind, String file) throws IOException {
		Path dir = Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize().getParent().resolve("showcase").resolve(kind);
		Files.createDirectories(dir);
		return dir.resolve(file);
	}
}
