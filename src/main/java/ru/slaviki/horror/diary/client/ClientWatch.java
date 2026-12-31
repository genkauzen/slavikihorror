package ru.slaviki.horror.diary.client;

import java.util.Locale;

import com.mojang.blaze3d.platform.GlUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import ru.slaviki.horror.consent.Consent;
import ru.slaviki.horror.diary.Diary;
import ru.slaviki.horror.diary.Watch;

/** Раз в полминуты рассказывает хозяину мира, как игра идёт на этом компьютере: кадры, рывки, память, свежие ошибки. */
public final class ClientWatch {
	private static final int EVERY = 20 * 30;
	private static long last, worst, sum;
	private static int frames, jerks, ticks;
	private static boolean told, allowed;

	private ClientWatch() {
	}

	public static void init() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
			allowed = false;
			told = false;
			ticks = 0;
			forget();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> allowed = false);
		ClientPlayNetworking.registerGlobalReceiver(Consent.Reports.TYPE, (payload, context) -> {
			allowed = payload.allowed();
			ticks = 0;
		});
		WorldRenderEvents.START.register(context -> frame());
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null || mc.player == null) {
				return;
			}
			if (mc.isPaused()) {
				last = 0;       // пауза - не рывок
				return;
			}
			// свой мир - файл остаётся здесь же, чужому хозяину только с разрешения
			if (!allowed && !mc.hasSingleplayerServer()) {
				return;
			}
			ticks++;
			// через 10 секунд после входа - что за компьютер, ещё через 10 - первые кадры, дальше раз в полминуты
			if (told ? ticks == 200 || ticks % EVERY == 0 : ticks == 200) {
				send(mc);
			}
		});
	}

	private static void frame() {
		long now = System.nanoTime();
		if (last != 0) {
			long took = now - last;
			frames++;
			sum += took;
			worst = Math.max(worst, took);
			if (took > 100_000_000) {
				jerks++;
			}
		}
		last = now;
	}

	private static void forget() {
		last = worst = sum = 0;
		frames = jerks = 0;
	}

	private static void send(Minecraft mc) {
		if (!ClientPlayNetworking.canSend(Watch.Report.TYPE)) {
			return;
		}
		if (!told) {
			told = true;
			ticks = 0;
			ClientPlayNetworking.send(new Watch.Report(cut(Diary.machine() + ", " + GlUtil.getRenderer() + ", " + GlUtil.getOpenGLVersion() + ", окно " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()
					+ ", дальность " + mc.options.renderDistance().get() + "\nтекстуры: " + mc.getResourcePackRepository().getSelectedIds().stream().filter(id -> id.startsWith("file/") || id.contains("slaviki")).collect(java.util.stream.Collectors.joining(", ")) + "\nмоды: " + Diary.mods())));
			forget();
			return;
		}
		Runtime java = Runtime.getRuntime();
		String text = String.format(Locale.ROOT, "кадров в секунду %.0f, худший кадр %d мс, рывков %d, память %d из %d МБ%s", sum == 0 ? 0 : frames * 1e9 / sum, worst / 1_000_000, jerks,
				java.totalMemory() - java.freeMemory() >> 20, java.maxMemory() >> 20, mc.isWindowActive() ? "" : ", окно свёрнуто или не в фокусе");
		// у хозяина мира ошибки уже попали в дневник напрямую
		String errors = mc.hasSingleplayerServer() ? "" : Diary.pending(Watch.Report.MAX - text.length() - 50);
		ClientPlayNetworking.send(new Watch.Report(cut(errors.isEmpty() ? text : text + "\nошибки:\n" + errors)));
		forget();
	}

	private static String cut(String text) {
		return text.length() > Watch.Report.MAX ? text.substring(0, Watch.Report.MAX) : text;
	}
}
