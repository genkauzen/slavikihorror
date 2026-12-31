package ru.slaviki.horror.dev;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.Map;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** tools/quit.sh: много раз создать мир, побегать и выйти в меню. Не вышел за 15 секунд - печатает, чего ждёт игра. У игроков выключено. */
final class Quits {
	private static int done, age, idle;
	private static volatile long leftAt;
	private static MinecraftServer last;

	private Quits() {
	}

	static void start(int rounds) {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			last = server;
			if (server.getPlayerList().getPlayers().isEmpty() || leftAt != 0) {
				return;
			}
			var player = server.getPlayerList().getPlayers().getFirst();
			ServerLevel level = server.overworld();
			if (age % 8 == 0) {
				double turn = level.random.nextDouble() * 6.28;
				int far = age % 40 == 0 ? 160 : 24;
				BlockPos to = BlockPos.containing(player.getX() + Math.cos(turn) * far, 0, player.getZ() + Math.sin(turn) * far);
				level.getChunk(to);
				player.teleportTo(level, to.getX() + .5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, to.getX(), to.getZ()), to.getZ() + .5, 0, 0);
			}
			if (age % 50 == 25) {
				LanCheck.build(level, player.blockPosition());
			}
			if (++age == 110 + level.random.nextInt(8)) {
				leftAt = System.nanoTime();
				Minecraft.getInstance().execute(() -> {
					Minecraft mc = Minecraft.getInstance();
					mc.level.disconnect();
					mc.disconnect(new TitleScreen());
					System.out.println("[Quit] " + ++done + ": вышел за " + (System.nanoTime() - leftAt) / 1_000_000 + " мс");
					age = 0;
					leftAt = 0;
				});
			} else if (age > 130) {
				age = 0;
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level != null || mc.getOverlay() != null || !(mc.screen instanceof TitleScreen) || ++idle < 10) {
				return;
			}
			idle = 0;
			if (done >= rounds) {
				System.out.println("[Quit] ок, выходов без зависания: " + done);
				mc.stop();
				return;
			}
			mc.createWorldOpenFlows().createFreshLevel("quit", new LevelSettings("quit", GameType.SURVIVAL, false, Difficulty.NORMAL, false, new GameRules(), WorldDataConfiguration.DEFAULT),
					new WorldOptions(1922 + done, true, false), all -> all.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), mc.screen);
		});
		Thread guard = new Thread(() -> {
			while (true) {
				try {
					Thread.sleep(1000);
				} catch (InterruptedException e) {
					return;
				}
				long left = leftAt;
				if (left != 0 && System.nanoTime() - left > 15_000_000_000L) {
					System.out.println("[Quit] ПЛОХО: зависло на выходе после " + done + " удачных");
					dump();
					System.out.flush();
					Runtime.getRuntime().halt(1);
				}
			}
		}, "quit-guard");
		guard.setDaemon(true);
		guard.start();
	}

	private static void dump() {
		for (ServerLevel level : last.getAllLevels()) {
			var map = level.getChunkSource().chunkMap;
			System.out.println("[Quit] " + level.dimension().location() + ": работа " + map.hasWork() + ", свет " + level.getChunkSource().getLightEngine().hasLightWork());
			fields("карта", map);
			for (Class<?> c = map.getClass(); c != Object.class; c = c.getSuperclass()) {
				for (Field f : c.getDeclaredFields()) {
					try {
						f.setAccessible(true);
						Object it = f.get(map);
						if (it != null && (it.getClass().getName().contains("class_") || it.getClass().getName().startsWith("net.minecraft.server.level")) && !(it instanceof ServerLevel)) {
							fields(f.getName(), it);
						}
					} catch (ReflectiveOperationException | RuntimeException e) {
						// не открывается - пропускаем
					}
				}
			}
		}
		Thread.getAllStackTraces().forEach((thread, steps) -> {
			System.out.println("[Quit] поток " + thread.getName() + " " + thread.getState());
			for (int i = 0; i < Math.min(14, steps.length); i++) {
				System.out.println("[Quit]    " + steps[i]);
			}
		});
	}

	private static void fields(String name, Object of) {
		for (Class<?> c = of.getClass(); c != Object.class; c = c.getSuperclass()) {
			for (Field f : c.getDeclaredFields()) {
				try {
					f.setAccessible(true);
					Object it = f.get(of);
					int size = it instanceof Collection<?> all ? all.size() : it instanceof Map<?, ?> all ? all.size() : 0;
					if (size > 0) {
						String text = String.valueOf(it);
						System.out.println("[Quit]   " + name + "." + f.getName() + " (" + f.getType().getSimpleName() + "): " + size + " " + text.substring(0, Math.min(300, text.length())));
					}
				} catch (ReflectiveOperationException | RuntimeException e) {
					// не открывается - пропускаем
				}
			}
		}
	}
}
