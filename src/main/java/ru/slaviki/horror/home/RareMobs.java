package ru.slaviki.horror.home;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.Level;

/**
 * Обычные монстры Верхнего мира в DIVISOR раз реже: урезан общий потолок естественного спавна.
 * Режь шанс вместо потолка - мир всё равно набил бы до полного, только медленнее.
 * Спавнеры, структуры со своими жильцами и Intruder (он MISC) не тронуты.
 */
public final class RareMobs {
	public static final int DIVISOR = 5;

	private RareMobs() {
	}

	/** alive - сколько монстров уже есть, chunks - сколько чанков участвуют в спавне (289 на одного игрока) */
	public static boolean room(int alive, int chunks) {
		return alive < MobCategory.MONSTER.getMaxInstancesPerChunk() * chunks / 289 / DIVISOR;
	}

	public static boolean allows(ServerLevel level, MobCategory category, StructureManager structures, BlockPos pos) {
		if (category != MobCategory.MONSTER || level.dimension() != Level.OVERWORLD) {
			return true;
		}
		NaturalSpawner.SpawnState state = level.getChunkSource().getLastSpawnState();
		if (state == null || room(state.getMobCategoryCounts().getInt(category), state.getSpawnableChunkCount())) {
			return true;
		}
		// хижины ведьм, аванпосты и прочие со своим населением
		return structures.getAllStructuresAt(pos).keySet().stream().anyMatch(structure ->
				structure.spawnOverrides().containsKey(category) && structures.getStructureWithPieceAt(pos, structure).isValid());
	}
}
