package ru.slaviki.tests.story;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Насколько мир лесистый: ./gradlew --offline runSurvey -Pseed=1 -Pwoods. Доли биомов на карте 4x4 км вокруг спавна
 * и сколько земли закрыто кронами в пробных кусках каждого биома.
 */
final class Woods {
	private static final int R = 2000, STEP = 40;

	private Woods() {
	}

	static List<String> look(ServerLevel level, BlockPos spawn) {
		var source = level.getChunkSource().getGenerator().getBiomeSource();
		var sampler = level.getChunkSource().randomState().sampler();
		Map<String, List<BlockPos>> at = new HashMap<>();
		int land = 0;
		for (int x = -R; x <= R; x += STEP) {
			for (int z = -R; z <= R; z += STEP) {
				BlockPos pos = new BlockPos(spawn.getX() + x, 200, spawn.getZ() + z);
				var biome = source.getNoiseBiome(pos.getX() >> 2, 50, pos.getZ() >> 2, sampler);
				if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER)) {
					continue;
				}
				land++;
				at.computeIfAbsent(biome.unwrapKey().orElseThrow().location().toString(), k -> new ArrayList<>()).add(pos);
			}
		}
		List<String> out = new ArrayList<>();
		double cover = 0, open = 0;
		Map<Double, String> sorted = new TreeMap<>((a, b) -> Double.compare(b, a));
		for (var each : at.entrySet()) {
			double share = each.getValue().size() / (double) land;
			if (share < .012) {
				continue;
			}
			int probes = Math.max(3, (int) Math.round(share * 36));
			double shade = 0, trunks = 0, bare = 0;
			for (int i = 0; i < probes; i++) {
				BlockPos pos = each.getValue().get((int) ((i + .5) / probes * each.getValue().size()));
				double[] one = chunk(level.getChunk(pos.getX() >> 4, pos.getZ() >> 4));
				shade += one[0] / probes;
				trunks += one[1] / probes;
				bare += one[0] < .08 ? 1. / probes : 0;
			}
			cover += share * shade;
			open += share * bare;
			sorted.put(share + sorted.size() * 1e-9, String.format("%4.1f%%  кроны %3.0f%%  стволов %4.1f  голых кусков %3.0f%%  %s",
					share * 100, shade * 100, trunks, bare * 100, each.getKey()));
		}
		out.addAll(sorted.values());
		{
			for (var piece : ru.slaviki.horror.story.Sites.main(level, ru.slaviki.horror.story.Sites.TOWERS)) {
				double shade = 0, trunks = 0;
				int all = 0;
				for (int x = -3; x <= 2; x++) {
					for (int z = -3; z <= 2; z++) {
						// кольцо 16-48 блоков, без самой вышки
						if (Math.max(Math.abs(x * 2 + 1), Math.abs(z * 2 + 1)) > 2) {
							int cx = piece.origin.getX() + x * 16 + 8 >> 4, cz = piece.origin.getZ() + z * 16 + 8 >> 4;
							for (int i = 0; i < 9; i++) {
								level.getChunk(cx + i % 3 - 1, cz + i / 3 - 1);
							}
							double[] one = chunk(level.getChunk(cx, cz));
							shade += one[0];
							trunks += one[1];
							all++;
						}
					}
				}
				out.add(String.format("вышка %s: вокруг кроны %.0f%%, стволов на кусок %.1f, биом %s", piece.origin.toShortString(), shade / all * 100, trunks / all,
						level.getBiome(piece.origin).unwrapKey().orElseThrow().location()));
			}
		}
		out.add(String.format("итого: под кронами %.0f%% суши, голых кусков %.0f%%", cover * 100, open * 100));
		return out;
	}

	/** Доля столбцов под листвой и число стволов в куске 16x16 */
	private static double[] chunk(LevelChunk chunk) {
		int leaves = 0, trunks = 0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
				boolean leaf = false, trunk = false;
				for (int y = top; y > top - 45; y--) {
					var state = chunk.getBlockState(pos.set(x, y, z));
					leaf |= state.is(BlockTags.LEAVES);
					if (state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD)) {
						trunk = chunk.getBlockState(pos.set(x, y + 1, z)).is(BlockTags.LOGS) && chunk.getBlockState(pos.set(x, y + 3, z)).is(BlockTags.LOGS);
						break;
					}
				}
				leaves += leaf ? 1 : 0;
				trunks += trunk ? 1 : 0;
			}
		}
		return new double[]{leaves / 256., trunks};
	}
}
