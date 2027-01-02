package ru.slaviki.horror.story.build;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.mixin.StructureStateAccessor;

/**
 * Где ставить постройку: одно обязательное место в кольце min..max блоков от точки спавна и, если grid, ещё по одному на клетку обычной сетки.
 * Наследует ванильную сетку, поэтому команда /locate работает.
 */
public final class Spots extends RandomSpreadStructurePlacement {
	public static final MapCodec<Spots> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
			Codec.INT.fieldOf("salt").forGetter(Spots::seed),
			Codec.INT.fieldOf("spacing").forGetter(Spots::spacing),
			Codec.INT.fieldOf("separation").forGetter(Spots::separation),
			Codec.BOOL.fieldOf("grid").forGetter(s -> s.grid),
			Codec.INT.fieldOf("min").forGetter(s -> s.min),
			Codec.INT.fieldOf("max").forGetter(s -> s.max),
			RegistryCodecs.homogeneousList(Registries.BIOME).fieldOf("preferred").forGetter(s -> s.preferred),
			Codec.BOOL.optionalFieldOf("deep", false).forGetter(s -> s.deep)).apply(in, Spots::new));
	/** Высоко над землёй: иначе вместо поверхности спросили бы биом пещеры под холмом */
	private static final int SKY = 200 >> 2;
	/** Насколько далеко от точки могут стоять части постройки */
	private static final int AROUND = 80;

	private final boolean grid;
	private final int min;
	private final int max;
	private final HolderSet<Biome> preferred;
	/** Нужна глушь: такой же биом и вокруг точки, а не только под ней */
	private final boolean deep;
	/** Одно место на мир; states живут, пока жив мир */
	private final Map<ChunkGeneratorStructureState, ChunkPos> main = new WeakHashMap<>();
	private volatile long lastSeed;
	private volatile ChunkPos last;

	public Spots(int salt, int spacing, int separation, boolean grid, int min, int max, HolderSet<Biome> preferred, boolean deep) {
		super(spacing, separation, RandomSpreadType.LINEAR, salt);
		this.grid = grid;
		this.min = min;
		this.max = max;
		this.preferred = preferred;
		this.deep = deep;
	}

	private int seed() {
		return salt();
	}

	@Override
	public StructurePlacementType<?> type() {
		return StoryInit.SPOTS;
	}

	@Override
	protected boolean isPlacementChunk(ChunkGeneratorStructureState state, int x, int z) {
		ChunkPos own = main(state);
		if (own.x == x && own.z == z) {
			return true;
		}
		if (!grid || !super.getPotentialStructureChunk(state.getLevelSeed(), x, z).equals(new ChunkPos(x, z)) || near(own, x, z, spacing() / 2) || onMap(x, z)) {
			return false;
		}
		// чужие сюжетные места не задеваем: два здания друг в друге хуже, чем одно пропущенное
		for (var set : state.possibleStructureSets()) {
			if (set.value().placement() instanceof Spots other && other != this && near(other.main(state), x, z, 14)) {
				return false;
			}
		}
		BlockPos middle = new ChunkPos(x, z).getMiddleBlockPosition(0);
		if (!preferred.contains(biome(state, middle, 0, 0))) {
			return false;
		}
		return !deep || preferred.contains(biome(state, middle, AROUND, 0)) && preferred.contains(biome(state, middle, -AROUND, 0))
				&& preferred.contains(biome(state, middle, 0, AROUND)) && preferred.contains(biome(state, middle, 0, -AROUND));
	}

	private static boolean near(ChunkPos chunk, int x, int z, int distance) {
		return Math.max(Math.abs(chunk.x - x), Math.abs(chunk.z - z)) < distance;
	}

	/** Для /locate единственной постройки: её клетка всегда одна и та же */
	@Override
	public ChunkPos getPotentialStructureChunk(long seed, int x, int z) {
		return !grid && last != null && lastSeed == seed ? last : super.getPotentialStructureChunk(seed, x, z);
	}

	private static Holder<Biome> biome(ChunkGeneratorStructureState state, BlockPos pos, int dx, int dz) {
		return ru.slaviki.horror.park.Biomes.natural(() -> ((StructureStateAccessor) state).slaviki$biomes().getNoiseBiome((pos.getX() + dx) >> 2, SKY, (pos.getZ() + dz) >> 2, state.randomState().sampler()));
	}

	/** Обязательное место этого мира */
	public ChunkPos main(ChunkGeneratorStructureState state) {
		synchronized (main) {
			ChunkPos found = main.get(state);
			if (found == null) {
				found = search(state);
				main.put(state, found);
				lastSeed = state.getLevelSeed();
				last = found;
			}
			return found;
		}
	}

	private ChunkPos search(ChunkGeneratorStructureState state) {
		// та же точка, вокруг которой игра ищет спавн
		BlockPos spawn = state.randomState().sampler().findSpawnPosition();
		RandomSource random = RandomSource.create(state.getLevelSeed() * 31 + salt());
		ChunkPos best = null;
		int score = -1;
		for (int i = 0; i < (deep ? 600 : 96) && score < 5 + 8; i++) {
			double angle = random.nextDouble() * Math.PI * 2;
			double distance = min + random.nextDouble() * (max - min);
			BlockPos at = spawn.offset((int) (Math.cos(angle) * distance), 0, (int) (Math.sin(angle) * distance));
			int now = preferred.contains(biome(state, at, 0, 0)) ? 5 : 0;
			for (int turn = 0; turn < 8; turn++) {
				Holder<Biome> side = biome(state, at, (int) (Math.cos(turn * Math.PI / 4) * AROUND), (int) (Math.sin(turn * Math.PI / 4) * AROUND));
				now += (deep ? preferred.contains(side) : dry(side)) ? 1 : 0;
			}
			if (!dry(biome(state, at, 0, 0)) || crowded(state, new ChunkPos(at)) || onMap(at.getX() >> 4, at.getZ() >> 4)) {
				now = 0;
			}
			if (now > score) {
				score = now;
				best = new ChunkPos(at);
			}
		}
		return best;
	}

	/** Дорога, посёлок или вода из карты второй главы: сюжетные места первой обходят их */
	private static boolean onMap(int x, int z) {
		return ru.slaviki.horror.park.Atlas.on() && ru.slaviki.horror.park.Atlas.taken((x << 4) + 8, (z << 4) + 8, 56);
	}

	/** Рядом уже есть место, которое выбирали раньше (меньше salt) */
	private boolean crowded(ChunkGeneratorStructureState state, ChunkPos at) {
		return state.possibleStructureSets().stream().anyMatch(set -> set.value().placement() instanceof Spots other && other.salt() < salt()
				&& near(other.main(state), at.x, at.z, 9));
	}

	private static boolean dry(Holder<Biome> biome) {
		return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && !biome.is(BiomeTags.IS_BEACH);
	}
}
