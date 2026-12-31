package ru.slaviki.studio;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.build.PlacePiece;

/** Ищет в обычном мире место, где удобно снимать: ровный пятачок в нужном биоме */
final class Nature {
	private Nature() {
	}

	static BlockPos find(ServerLevel level, String biome, int skip) {
		ResourceLocation id = ResourceLocation.parse(biome);
		BlockPos from = level.getSharedSpawnPos().offset(skip * 700, 0, skip * 350);
		var found = level.findClosestBiome3d(holder -> holder.is(id), from, 6400, 32, 64);
		if (found == null) {
			throw new IllegalStateException("Рядом нет биома " + biome);
		}
		BlockPos center = found.getFirst();
		BlockPos best = null;
		int least = Integer.MAX_VALUE;
		for (int x = -64; x <= 64; x += 8) {
			for (int z = -64; z <= 64; z += 8) {
				level.getChunk(center.offset(x, 0, z));       // без чанка высота была бы дном мира
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.offset(x, 0, z));
				if (!level.getBiome(at).is(id) || !level.getFluidState(at.below()).isEmpty()) {
					continue;
				}
				int rough = 0;
				for (int dx = -6; dx <= 6; dx += 2) {
					for (int dz = -6; dz <= 6; dz += 2) {
						level.getChunk(at.offset(dx, 0, dz));
						rough += Math.min(8, Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX() + dx, at.getZ() + dz) - at.getY()));
					}
				}
				// ровнее всего озеро: берега нужны сухие на 14 блоков вокруг
				for (int i = 0; i < 16; i++) {
					BlockPos shore = at.offset((int) (Math.cos(i * Math.PI / 8) * (i % 2 == 0 ? 14 : 8)), 0, (int) (Math.sin(i * Math.PI / 8) * (i % 2 == 0 ? 14 : 8)));
					level.getChunk(shore);
					rough += level.getFluidState(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, shore).below()).isEmpty() ? 0 : 1000;
				}
				if (rough < least) {
					least = rough;
					best = at;
				}
			}
		}
		return best == null ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center) : best;
	}

	/** Группа из двух или трёх вышек обычного мира, ближняя к точке появления */
	static List<PlacePiece> towers(ServerLevel level) {
		var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
		var structure = registry.getHolder(ResourceKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath("slaviki_story", "towers"))).orElseThrow();
		List<BlockPos> places = new ArrayList<>();
		places.add(Sites.find(level, Sites.TOWERS));
		for (int i = 0; i < 12; i++) {
			if (i > 0) {
				var next = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure),
						level.getSharedSpawnPos().offset((i % 4 - 1) * 900, 0, (i / 4 - 1) * 900), 3, false);
				if (next == null) {
					continue;
				}
				places.add(next.getFirst());
			}
			BlockPos at = places.getLast();
			if (at == null) {
				continue;
			}
			last = level.getChunk(at.getX() >> 4, at.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure.value());
			List<PlacePiece> group = last != null ? last.getPieces().stream().filter(PlacePiece.class::isInstance).map(PlacePiece.class::cast).toList() : List.of();
			System.out.println("[Studio] группа у " + at.toShortString() + ": " + group.size());
			if (group.size() > 1) {
				return group;
			}
		}
		throw new IllegalStateException("Не нашлось двух вышек рядом");
	}

	private static StructureStart last;

	/** Сюжетная постройка этого вида; земля вокруг догружается */
	static PlacePiece site(ServerLevel level, String kind) {
		BlockPos at = Sites.find(level, kind);
		var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ResourceLocation.fromNamespaceAndPath("slaviki_story", kind));
		var start = at == null || structure == null ? null : level.getChunk(at.getX() >> 4, at.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
		PlacePiece piece = Sites.NOOKS.contains(kind) ? ru.slaviki.horror.story.StudioPlace.nook(level, level.getSharedSpawnPos(), kind) : start == null ? null : start.getPieces().stream().filter(PlacePiece.class::isInstance).map(PlacePiece.class::cast).findFirst().orElse(null);
		if (piece == null) {
			throw new IllegalStateException("Нет места " + kind);
		}
		var box = piece.getBoundingBox();
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
		return piece;
	}

	/** Отрезки тропы от первой вышки группы к соседней, по порядку */
	static List<ru.slaviki.horror.story.trail.TrailPiece> trail(ServerLevel level) {
		towers(level);
		var trail = last.getPieces().stream().filter(ru.slaviki.horror.story.trail.TrailPiece.class::isInstance).map(ru.slaviki.horror.story.trail.TrailPiece.class::cast).toList();
		if (trail.isEmpty()) {
			throw new IllegalStateException("Тропы нет");
		}
		return trail;
	}

	/** Точка на тропе в far шагах от конца k-го отрезка: вперёд или назад по её изгибам */
	static net.minecraft.world.phys.Vec3 along(List<ru.slaviki.horror.story.trail.TrailPiece> trail, int k, double far) {
		var at = net.minecraft.world.phys.Vec3.atBottomCenterOf(trail.get(k).end());
		int step = far > 0 ? 1 : -1;
		double left = Math.abs(far);
		for (int i = far > 0 ? k + 1 : k; i >= 0 && i < trail.size(); i += step) {
			var to = net.minecraft.world.phys.Vec3.atBottomCenterOf(far > 0 ? trail.get(i).end() : trail.get(i).start());
			double long1 = Math.hypot(to.x - at.x, to.z - at.z);
			if (long1 >= left) {
				return at.lerp(to, left / Math.max(.01, long1));
			}
			left -= long1;
			at = to;
		}
		return at;
	}

	/** Земля под точкой, кусок мира догружается */
	static double ground(ServerLevel level, double x, double z) {
		level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
	}
}
