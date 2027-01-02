package ru.slaviki.horror.park;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Включена ли карта второй главы в этом мире. Ответ нужен до создания первого куска земли, поэтому лежит отдельным файлом
 * data/slaviki_park.on. Новый мир получает его сразу, старый - только после tools/chapter2.py: без переноса новая земля
 * встала бы к старой стеной.
 */
public final class ParkWorld {
	private static final Logger LOG = LoggerFactory.getLogger("slavikihorror/park");
	private static final String MARK = "slaviki_park.on";

	private ParkWorld() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(ParkWorld::open);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			if (Atlas.on()) {
				var state = server.overworld().getChunkSource().getGeneratorState();
				net.minecraft.Util.backgroundExecutor().execute(() -> ru.slaviki.horror.story.build.Nooks.warm(state, new net.minecraft.core.BlockPos(-32, 0, 160), 3200));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> Atlas.on(false));
	}

	private static void open(MinecraftServer server) {
		Path world = server.getWorldPath(LevelResource.ROOT).normalize(), mark = world.resolve("data").resolve(MARK);
		boolean fresh = !server.getWorldData().overworldData().isInitialized(), natural = server.getWorldData().worldGenOptions().generateStructures()
				&& !server.getWorldData().isFlatWorld() && !server.getWorldData().isDebugWorld();
		if (fresh && natural && !Files.exists(mark) && !Boolean.getBoolean("slaviki.park.off")) {
			try {
				Files.createDirectories(mark.getParent());
				Files.writeString(mark, "2.0");
			} catch (IOException e) {
				LOG.error("Не записать отметку карты парка", e);
				return;
			}
		}
		if (!Files.exists(mark)) {
			return;
		}
		long from = System.nanoTime();
		Atlas.on(true);
		Roads.get();
		int stops = Stops.get().all().size();
		LOG.info("Карта парка готова за {} мс: дорог {}, построек {}", (System.nanoTime() - from) / 1_000_000, Roads.get().all().size(), stops);
	}
}
