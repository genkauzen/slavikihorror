package ru.slaviki.studio;

import java.util.LinkedHashMap;
import java.util.Map;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

/** Ловит длинные кадры: пока кадр тянется, записывает, чем занят поток отрисовки. В журнале строки [Hitch]. */
public class Hitch implements ClientModInitializer {
	private static final int LONG = 45;
	private static final int SLOW = 50;
	private static volatile long started, ticking;
	private static volatile Thread ticker;
	private static volatile Thread render;
	private static long second, worst;
	private static int frames;

	@Override
	public void onInitializeClient() {
		Map<String, Integer> seen = new LinkedHashMap<>();
		WorldRenderEvents.START.register(context -> {
			long now = System.nanoTime();
			long took = (now - started) / 1_000_000;
			synchronized (seen) {
				if (started != 0 && took > LONG && took < 5000) {
					StringBuilder out = new StringBuilder("[Hitch] " + took + " мс");
					seen.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(3).forEach(e -> out.append("\n[Hitch]   x").append(e.getValue()).append(' ').append(e.getKey()));
					System.out.println(out);
				}
				seen.clear();
			}
			frames++;
			worst = Math.max(worst, took);
			if (now - second > 1_000_000_000L) {
				var server = net.minecraft.client.Minecraft.getInstance().getSingleplayerServer();
				long[] ticks = server == null ? new long[1] : server.getTickTimesNanos().clone();
				java.util.Arrays.sort(ticks);
				System.out.printf(java.util.Locale.ROOT, "[Fps] %d худший кадр %d мс, сервер %.1f / %.1f мс%n", frames, worst, ticks[ticks.length / 2] / 1e6, ticks[ticks.length - 1] / 1e6);
				frames = 0;
				worst = 0;
				second = now;
			}
			render = Thread.currentThread();
			started = now;
		});
		Thread watcher = new Thread(() -> {
			while (true) {
				try {
					Thread.sleep(4);
				} catch (InterruptedException e) {
					return;
				}
				if (render == null || (System.nanoTime() - started) / 1_000_000 < 24) {
					continue;
				}
				StringBuilder line = new StringBuilder();
				int count = 0;
				for (StackTraceElement at : render.getStackTrace()) {
					if (count++ < 2 || at.getClassName().startsWith("ru.slaviki") || at.getClassName().contains("sodium") || count < 14) {
						line.append(at.getClassName().replaceAll(".*\\.", "")).append('.').append(at.getMethodName()).append(':').append(at.getLineNumber()).append(" < ");
					}
					if (count > 40) {
						break;
					}
				}
				synchronized (seen) {
					seen.merge(line.toString(), 1, Integer::sum);
				}
			}
		}, "slaviki-hitch");
		watcher.setDaemon(true);
		watcher.start();
		server();
	}

	/** То же для сервера: чем он занят в тик длиннее SLOW мс */
	private static void server() {
		ServerTickEvents.START_SERVER_TICK.register(server -> {
			ticker = Thread.currentThread();
			ticking = System.nanoTime();
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> ticking = 0);
		Thread watcher = new Thread(() -> {
			Map<String, Integer> seen = new LinkedHashMap<>();
			long tick = 0, took = 0;
			while (true) {
				try {
					Thread.sleep(5);
				} catch (InterruptedException e) {
					return;
				}
				long from = ticking;
				if (from != tick) {
					if (took > SLOW) {
						StringBuilder out = new StringBuilder("[Hitch] сервер " + took + " мс");
						seen.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5).forEach(e -> out.append("\n[Hitch]   x").append(e.getValue()).append(' ').append(e.getKey()));
						System.out.println(out);
					}
					seen.clear();
					tick = from;
					took = 0;
				}
				if (from == 0) {
					continue;
				}
				took = (System.nanoTime() - from) / 1_000_000;
				if (took > 20) {
					StringBuilder line = new StringBuilder();
					int count = 0;
					for (StackTraceElement at : ticker.getStackTrace()) {
						if (count++ < 16 || at.getClassName().startsWith("ru.slaviki")) {
							line.append(at.getClassName().replaceAll(".*\\.", "")).append('.').append(at.getMethodName()).append(':').append(at.getLineNumber()).append(" < ");
						}
					}
					seen.merge(line.toString(), 1, Integer::sum);
				}
			}
		}, "slaviki-hitch-server");
		watcher.setDaemon(true);
		watcher.start();
	}
}
