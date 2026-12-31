package ru.slaviki.horror.dev;

import com.mojang.logging.LogUtils;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

/** Только для ./dev.sh wild: обычный мир со всеми модами сборки, итоги пишутся в лог строками [PackCheck] */
public class PackCheck implements ClientModInitializer {
	static final boolean ON = Boolean.getBoolean("slaviki.wild") && FabricLoader.getInstance().isDevelopmentEnvironment();
	private static final Logger LOG = LogUtils.getLogger();
	private static int ticks;
	private static BlockPos log;

	@Override
	public void onInitializeClient() {
		if (ON) {
			ClientTickEvents.END_CLIENT_TICK.register(PackCheck::tick);
		}
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.getOverlay() != null) {
			return;
		}
		int now = ++ticks;
		if (now == 520 && "1".equals(System.getenv("SLAVIKI_WILD_EXIT"))) {
			mc.level.disconnect();
			mc.disconnect(new TitleScreen());
			mc.stop();
			return;
		}
		if (now != 60 && now != 80 && now != 200 && now != 500) {
			return;
		}
		if (now == 500) {
			mc.setScreen(null);
			Screenshot.grab(mc.gameDirectory, "pack_wild.png", mc.getMainRenderTarget(), message -> { });
			LOG.info("[PackCheck] fps {}", mc.getFps());
			LOG.info("[PackCheck] done");
			return;
		}
		mc.getSingleplayerServer().execute(() -> server(mc.getSingleplayerServer().overworld(), now));
	}

	private static void server(ServerLevel level, int now) {
		if (now == 60) {
			LOG.info("[PackCheck] recipe feather: {}", level.getRecipeManager()
					.byKey(ResourceLocation.fromNamespaceAndPath("slavikihorror", "string_from_feather")).isPresent());
			LOG.info("[PackCheck] terralith biomes: {}", level.registryAccess().registryOrThrow(Registries.BIOME).keySet()
					.stream().filter(id -> id.getNamespace().equals("terralith")).count());
			LOG.info("[PackCheck] weathering blocks: {}", level.registryAccess().registryOrThrow(Registries.BLOCK).keySet()
					.stream().filter(id -> id.getNamespace().equals("immersive_weathering")).count());
			var found = level.findClosestBiome3d(biome -> biome.unwrapKey()
							.filter(key -> key.location().getNamespace().equals("terralith")).isPresent(),
					level.getSharedSpawnPos(), 3000, 32, 64);
			LOG.info("[PackCheck] nearest terralith: {}", found == null ? "none"
					: found.getSecond().unwrapKey().orElseThrow().location() + " " + found.getFirst());
			if (found != null) {
				BlockPos to = found.getFirst();
				level.getChunk(to);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, to.getX(), to.getZ());
				level.players().forEach(p -> p.teleportTo(level, to.getX() + .5, y + 12, to.getZ() + .5, 0, 20));
				level.players().forEach(p -> {
					p.getAbilities().flying = true;
					p.onUpdateAbilities();
				});
			}
		} else if (now == 80) {
			// бревно с листвой в воздухе: рубим и смотрим, осыпается ли листва быстро
			log = level.players().getFirst().blockPosition().above(20);
			level.setBlockAndUpdate(log, Blocks.OAK_LOG.defaultBlockState());
			for (BlockPos pos : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
				if (!pos.equals(log)) {
					level.setBlockAndUpdate(pos, Blocks.OAK_LEAVES.defaultBlockState());
				}
			}
		} else {
			if (leaves(level) == 26) {
				level.destroyBlock(log, false);
				LOG.info("[PackCheck] log cut, leaves 26");
				new Thread(() -> {
					try {
						Thread.sleep(8000);
					} catch (InterruptedException e) {
						return;
					}
					level.getServer().execute(() -> LOG.info("[PackCheck] leaves left after 8s: {}", leaves(level)));
				}, "pack-check").start();
			} else {
				LOG.info("[PackCheck] leaves before cut: {}", leaves(level));
			}
		}
	}

	private static long leaves(ServerLevel level) {
		return BlockPos.betweenClosedStream(log.offset(-1, -1, -1), log.offset(1, 1, 1))
				.filter(pos -> level.getBlockState(pos).is(Blocks.OAK_LEAVES)).count();
	}
}
