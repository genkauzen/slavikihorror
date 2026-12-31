package ru.slaviki.horror.story.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import ru.slaviki.horror.story.StoryInit;

/** Чаща вокруг места: даже если биом оказался поляной, вышка стоит в лесу, и опушка начинается у самых опор */
public final class ThicketPiece extends StructurePiece {
	/** Деревья не выше 21 блока, а кабина вышки начинается с 24: соседние окна остаются видны */
	private static final String[] TREES = {"fir_spire", "fir_spire", "fir_broad", "fir_broad", "pine_umbrella", "fir_low", "fir_low", "pine_young", "fir_dead"};
	private static final int TRIES = 34;
	/** У вышек чаща подходит вплотную и сажается гуще: вокруг них не должно быть поляны */
	private static final int TOWER_TRIES = 110;

	private final BlockPos middle;
	private final int from, to;

	ThicketPiece(BlockPos middle, int from, int to) {
		super(StoryInit.THICKET, 0, new BoundingBox(middle.getX() - to, middle.getY() - 24, middle.getZ() - to, middle.getX() + to, middle.getY() + 32, middle.getZ() + to));
		this.middle = middle;
		this.from = from;
		this.to = to;
	}

	public ThicketPiece(CompoundTag tag) {
		super(StoryInit.THICKET, tag);
		middle = BlockPos.of(tag.getLong("Middle"));
		from = tag.getInt("From");
		to = tag.getInt("To");
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putLong("Middle", middle.asLong());
		tag.putInt("From", from);
		tag.putInt("To", to);
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource ignored, BoundingBox box, ChunkPos chunk, BlockPos pivot) {
		RandomSource random = RandomSource.create(middle.asLong() ^ chunk.toLong() * 0x9E3779B97F4A7C15L);
		var trees = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
		for (int i = 0, tries = to > 40 ? TOWER_TRIES : TRIES; i < tries; i++) {
			int x = chunk.getMinBlockX() + random.nextInt(16), z = chunk.getMinBlockZ() + random.nextInt(16);
			String kind = TREES[random.nextInt(TREES.length)];
			int dx = Math.abs(x - middle.getX()), dz = Math.abs(z - middle.getZ());
			double far = Math.hypot(dx, dz);
			// наружу чаща редеет, а не обрывается по линейке
			if (Math.max(dx, dz) < from || far > to || random.nextFloat() < (far - to + 14) / 14) {
				continue;
			}
			BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			if (fits(level, at)) {
				var tree = trees.get(ResourceKey.create(Registries.CONFIGURED_FEATURE, StoryInit.id(kind)));
				if (tree != null) {
					tree.place(level, generator, random, at);
				}
			}
		}
	}

	private static boolean fits(WorldGenLevel level, BlockPos at) {
		BlockState under = level.getBlockState(at.below());
		if (!(under.is(BlockTags.DIRT) || under.is(Blocks.SNOW_BLOCK)) || !level.getFluidState(at).isEmpty() || !level.getBlockState(at).canBeReplaced()) {
			return false;
		}
		for (BlockPos near : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 1, 1))) {
			if (level.getBlockState(near).is(BlockTags.LOGS)) {
				return false;
			}
		}
		return true;
	}
}
