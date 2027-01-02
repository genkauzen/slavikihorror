package ru.slaviki.horror.story.build;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.mixin.StructureStateAccessor;

/**
 * Места, добавленные после первых миров. Нарочно не Spots: те при выборе оглядываются на все наборы Spots, и новый набор
 * сдвинул бы старые места. Здесь наоборот: новое смотрит на старое и отходит в сторону, старое о новом не знает.
 */
public final class Nooks extends RandomSpreadStructurePlacement {
	public static final MapCodec<Nooks> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
			Codec.INT.fieldOf("salt").forGetter(Nooks::seed),
			Codec.INT.fieldOf("spacing").forGetter(Nooks::spacing),
			Codec.INT.fieldOf("separation").forGetter(Nooks::separation),
			Codec.INT.fieldOf("min").forGetter(s -> s.min),
			Codec.INT.fieldOf("reach").forGetter(s -> s.reach),
			RegistryCodecs.homogeneousList(Registries.BIOME).fieldOf("preferred").forGetter(s -> s.preferred)).apply(in, Nooks::new));
	/** Высоко над землёй: иначе вместо поверхности спросили бы биом пещеры под холмом */
	private static final int SKY = 200 >> 2;
	private static final int AROUND = 72, TRIES = 10;

	/** Ближе к спавну не ставить, блоков */
	private final int min;
	/** Насколько место раскинулось от своей середины, кусков мира */
	private final int reach;
	private final HolderSet<Biome> preferred;
	/** Выбор на клетку сетки делается один раз; states живут, пока жив мир */
	private final Map<ChunkGeneratorStructureState, Known> known = new WeakHashMap<>();
	private volatile WeakReference<ChunkGeneratorStructureState> last = new WeakReference<>(null);

	private record Known(BlockPos spawn, Long2ObjectMap<Optional<ChunkPos>> cells) {
	}

	public Nooks(int salt, int spacing, int separation, int min, int reach, HolderSet<Biome> preferred) {
		super(spacing, separation, RandomSpreadType.LINEAR, salt);
		this.min = min;
		this.reach = reach;
		this.preferred = preferred;
	}

	private int seed() {
		return salt();
	}

	@Override
	public StructurePlacementType<?> type() {
		return StoryInit.NOOKS;
	}

	@Override
	protected boolean isPlacementChunk(ChunkGeneratorStructureState state, int x, int z) {
		return chosen(state, x, z).filter(chunk -> chunk.x == x && chunk.z == z).isPresent();
	}

	/** Мир открылся. Без этого первый поиск после входа шёл бы по обычной сетке и пропускал ближние места */
	static void opened(ChunkGeneratorStructureState state) {
		for (Holder<StructureSet> set : state.possibleStructureSets()) {
			if (set.value().placement() instanceof Nooks nooks) {
				nooks.last = new WeakReference<>(state);
			}
		}
	}

	/** Посчитать места вокруг точки заранее, в стороне от тика: иначе первая доска поручений ждала бы их секундами */
	public static void warm(ChunkGeneratorStructureState state, BlockPos middle, int reach) {
		for (Holder<StructureSet> set : state.possibleStructureSets()) {
			if (set.value().placement() instanceof Nooks nooks) {
				int cells = reach / (nooks.spacing() * 16) + 1;
				for (int i = -cells; i <= cells; i++) {
					for (int j = -cells; j <= cells; j++) {
						nooks.chosen(state, (middle.getX() >> 4) + i * nooks.spacing(), (middle.getZ() >> 4) + j * nooks.spacing());
					}
				}
			}
		}
	}

	/** Для /locate: клетка отдаёт то место, которое в ней выбрано на самом деле */
	@Override
	public ChunkPos getPotentialStructureChunk(long seed, int x, int z) {
		ChunkGeneratorStructureState state = last.get();
		ChunkPos plain = super.getPotentialStructureChunk(seed, x, z);
		return state == null || state.getLevelSeed() != seed ? plain : chosen(state, x, z).orElse(plain);
	}

	/** Место в той клетке сетки, где лежит этот кусок мира; пусто - в клетке ставить негде */
	public Optional<ChunkPos> chosen(ChunkGeneratorStructureState state, int x, int z) {
		int cx = Math.floorDiv(x, spacing()), cz = Math.floorDiv(z, spacing());
		synchronized (known) {
			last = last.get() == state ? last : new WeakReference<>(state);
			// та же точка, вокруг которой игра ищет спавн
			Known own = known.computeIfAbsent(state, s -> new Known(s.randomState().sampler().findSpawnPosition(), new Long2ObjectOpenHashMap<>()));
			Optional<ChunkPos> found = own.cells.get(ChunkPos.asLong(cx, cz));
			if (found == null) {
				found = search(state, own.spawn, cx, cz);
				own.cells.put(ChunkPos.asLong(cx, cz), found);
			}
			return found;
		}
	}

	private Optional<ChunkPos> search(ChunkGeneratorStructureState state, BlockPos spawn, int cx, int cz) {
		RandomSource random = RandomSource.create(state.getLevelSeed() ^ cx * 341873128712L + cz * 132897987541L + salt());
		for (int i = 0; i < TRIES; i++) {
			ChunkPos at = new ChunkPos(cx * spacing() + random.nextInt(spacing() - separation()), cz * spacing() + random.nextInt(spacing() - separation()));
			if (Math.hypot(at.getMiddleBlockX() - spawn.getX(), at.getMiddleBlockZ() - spawn.getZ()) >= min && woods(state, at) && !(ru.slaviki.horror.park.Atlas.on() && ru.slaviki.horror.park.Atlas.taken(at.getMiddleBlockX(), at.getMiddleBlockZ(), 20 + reach * 8)) && !crowded(state, at)) {
				return Optional.of(at);
			}
		}
		return Optional.empty();
	}

	private boolean woods(ChunkGeneratorStructureState state, ChunkPos at) {
		return preferred.contains(biome(state, at, 0, 0)) && dry(biome(state, at, AROUND, 0)) && dry(biome(state, at, -AROUND, 0))
				&& dry(biome(state, at, 0, AROUND)) && dry(biome(state, at, 0, -AROUND));
	}

	/** Старые наши места, деревни и те новые, что выбирают раньше (меньше salt) */
	private boolean crowded(ChunkGeneratorStructureState state, ChunkPos at) {
		for (Holder<StructureSet> set : state.possibleStructureSets()) {
			switch (set.value().placement()) {
				case Spots spots -> {
					int gap = reach + size(set);
					if (near(spots.main(state), at, gap) || grid(state, spots, at, gap)) {
						return true;
					}
				}
				case Nooks other -> {
					for (int i = -1; other.salt() < salt() && i <= 1; i++) {
						for (int j = -1; j <= 1; j++) {
							if (other.chosen(state, at.x + i * other.spacing(), at.z + j * other.spacing()).filter(one -> near(one, at, reach + other.reach + 1)).isPresent()) {
								return true;
							}
						}
					}
				}
				case RandomSpreadStructurePlacement spread -> {
					if (set.value().structures().stream().anyMatch(each -> each.structure().is(StructureTags.VILLAGE)) && grid(state, spread, at, reach + 5)) {
						return true;
					}
				}
				default -> {
				}
			}
		}
		return false;
	}

	/** Группа вышек с чащей занимает десять кусков мира в каждую сторону */
	private static int size(Holder<StructureSet> set) {
		return set.is(StoryInit.id("towers")) ? 11 : set.is(StoryInit.id("castle")) || set.is(StoryInit.id("village")) ? 5 : 3;
	}

	private static boolean grid(ChunkGeneratorStructureState state, RandomSpreadStructurePlacement other, ChunkPos at, int gap) {
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				ChunkPos one = other.getPotentialStructureChunk(state.getLevelSeed(), at.x + i * other.spacing(), at.z + j * other.spacing());
				if (near(one, at, gap) && other.isStructureChunk(state, one.x, one.z)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean near(ChunkPos a, ChunkPos b, int distance) {
		return Math.max(Math.abs(a.x - b.x), Math.abs(a.z - b.z)) < distance;
	}

	private static Holder<Biome> biome(ChunkGeneratorStructureState state, ChunkPos at, int dx, int dz) {
		return ru.slaviki.horror.park.Biomes.natural(() -> ((StructureStateAccessor) state).slaviki$biomes().getNoiseBiome(at.getMiddleBlockX() + dx >> 2, SKY, at.getMiddleBlockZ() + dz >> 2, state.randomState().sampler()));
	}

	private static boolean dry(Holder<Biome> biome) {
		return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && !biome.is(BiomeTags.IS_BEACH);
	}
}
