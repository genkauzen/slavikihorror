package ru.slaviki.tests.story;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Roads;

/** Кусок парка картинкой сверху и цифрами: -Ppark=x:z:радиус[,x:z:радиус...] */
final class ParkSurvey {
	private ParkSurvey() {
	}

	static void look(ServerLevel level, String what) throws Exception {
		System.out.println("[Survey] карта парка " + (Atlas.on() ? "включена" : "ВЫКЛЮЧЕНА"));
		for (String one : what.split(",")) {
			String[] p = one.split(":");
			int cx = Integer.parseInt(p[0]), cz = Integer.parseInt(p[1]), r = Integer.parseInt(p[2]), w = r * 2;
			long begin = System.nanoTime();
			int shown = 0, trees = 0, chunks = 0, off = 0, worst = 0, road = 0;
			Map<String, Integer> biomes = new TreeMap<>();
			BufferedImage image = new BufferedImage(w, w, BufferedImage.TYPE_INT_RGB);
			int[][] high = new int[w][w];
			for (int x = cx - r >> 4; x <= cx + r >> 4; x++) {
				for (int z = cz - r >> 4; z <= cz + r >> 4; z++, chunks++) {
					LevelChunk chunk = level.getChunk(x, z);
					biomes.merge(level.getBiome(new BlockPos((x << 4) + 8, 100, (z << 4) + 8)).unwrapKey().map(k -> k.location().getPath()).orElse("?"), 1, Integer::sum);
					for (int dx = 0; dx < 16; dx++) {
						for (int dz = 0; dz < 16; dz++) {
							int px = (x << 4) + dx - cx + r, pz = (z << 4) + dz - cz + r;
							if (px < 0 || pz < 0 || px >= w || pz >= w) {
								continue;
							}
							int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz);
							BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos((x << 4) + dx, y, (z << 4) + dz);
							MapColor color = MapColor.NONE;
							while (color == MapColor.NONE && at.getY() > -60) {
								color = chunk.getBlockState(at).getMapColor(level, at);
								at.move(0, -1, 0);
							}
							high[px][pz] = at.getY() + 1;
							image.setRGB(px, pz, color.col);
							if (at.getY() > 75 && color == MapColor.WATER && shown++ % 400 == 0 && shown < 4000) {
								StringBuilder stack = new StringBuilder();
								for (int i = 4; i > -6; i--) {
									stack.append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(at.above(i)).getBlock()).getPath()).append(' ');
								}
								System.out.println("[Survey] вода на высоте " + at.toShortString() + " земля " + Roads.get().height(at.getX(), at.getZ()) + ": " + stack + level.getBiome(at.above(2)).unwrapKey().get().location());
							}
							int floor = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, dx, dz);
							if (chunk.getBlockState(at.set((x << 4) + dx, floor, (z << 4) + dz)).is(BlockTags.LOGS)) {
								trees++;
							}
							Roads.Spot spot = Roads.get().near(at.getX() + .5, at.getZ() + .5, 0);
							if (spot != null && Atlas.place(at.getX(), at.getZ()) == null) {
								road++;
								int miss = Math.abs(floor - (int) Math.round(spot.y()));
								off += miss > 1 ? 1 : 0;
								worst = Math.max(worst, miss);
							}
						}
					}
				}
			}
			for (int x = w - 1; x > 0; x--) {
				for (int z = w - 1; z > 0; z--) {
					double shade = Math.clamp(1 + (high[x][z] - high[x - 1][z - 1]) * .09, .6, 1.3);
					int c = image.getRGB(x, z);
					image.setRGB(x, z, (int) Math.min(255, (c >> 16 & 255) * shade) << 16 | (int) Math.min(255, (c >> 8 & 255) * shade) << 8 | (int) Math.min(255, (c & 255) * shade));
				}
			}
			File out = new File(System.getProperty("slaviki.park.out", "."), "park_" + cx + "_" + cz + ".png");
			javax.imageio.ImageIO.write(image, "png", out);
			System.out.printf("[Survey] %d %d: %d кусков, %.1f мс на кусок, стволов на кусок %.1f, дороги колонок %d, не на своей высоте %d, худшее %d, биомы %s, %s%n",
					cx, cz, chunks, (System.nanoTime() - begin) / 1e6 / chunks, trees / (double) chunks, road, off, worst, biomes, out.getAbsolutePath());
		}
	}
}
