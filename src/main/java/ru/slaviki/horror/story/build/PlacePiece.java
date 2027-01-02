package ru.slaviki.horror.story.build;

import java.lang.ref.SoftReference;
import java.util.function.IntBinaryOperator;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import ru.slaviki.horror.story.StoryInit;

/** Одна постройка в мире. Чертёж не хранится: он всегда получается одинаковым из зерна и высот земли, которые спросил в первый раз. */
public final class PlacePiece extends StructurePiece {
	public final String kind;
	public final int variant;
	public final int size;
	public final BlockPos origin;
	public final Rotation turn;
	private final long seed;
	private final Long2IntOpenHashMap ground = new Long2IntOpenHashMap();
	private SoftReference<Plan> plan = new SoftReference<>(null);

	/** height - первый свободный блок в колонке мира */
	public PlacePiece(String kind, int variant, int size, BlockPos origin, Rotation turn, long seed, IntBinaryOperator height) {
		super(StoryInit.PIECE, 0, new BoundingBox(origin));
		this.kind = kind;
		this.variant = variant;
		this.size = size;
		this.origin = origin.immutable();
		this.turn = turn;
		this.seed = seed;
		Plan made = Builds.make(kind, variant, size, seed, (x, z) -> ground.computeIfAbsent(BlockPos.asLong(x, 0, z), at -> {
			BlockPos pos = new BlockPos(x, 0, z).rotate(turn).offset(origin);
			return height.applyAsInt(pos.getX(), pos.getZ()) - origin.getY();
		})).turn(turn);
		plan = new SoftReference<>(made);
		boundingBox = made.box(origin);
	}

	public PlacePiece(CompoundTag tag) {
		super(StoryInit.PIECE, tag);
		kind = tag.getString("Kind");
		variant = tag.getInt("Variant");
		size = tag.getInt("Size");
		origin = BlockPos.of(tag.getLong("Origin"));
		turn = Rotation.values()[tag.getInt("Turn") & 3];
		seed = tag.getLong("Seed");
		long[] columns = tag.getLongArray("Columns");
		int[] heights = tag.getIntArray("Heights");
		for (int i = 0; i < columns.length; i++) {
			ground.put(columns[i], heights[i]);
		}
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putString("Kind", kind);
		tag.putInt("Variant", variant);
		tag.putInt("Size", size);
		tag.putLong("Origin", origin.asLong());
		tag.putInt("Turn", turn.ordinal());
		tag.putLong("Seed", seed);
		long[] columns = ground.keySet().toLongArray();
		int[] heights = new int[columns.length];
		for (int i = 0; i < columns.length; i++) {
			heights[i] = ground.get(columns[i]);
		}
		tag.putLongArray("Columns", columns);
		tag.putIntArray("Heights", heights);
	}

	/** Уже повёрнутый чертёж; куски мира строятся в нескольких потоках сразу */
	public synchronized Plan plan() {
		Plan made = plan.get();
		if (made == null) {
			made = Builds.make(kind, variant, size, seed, (x, z) -> ground.getOrDefault(BlockPos.asLong(x, 0, z), 0)).turn(turn);
			plan = new SoftReference<>(made);
		}
		return made;
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pivot) {
		plan().place(level, origin, box, RandomSource.create(seed ^ chunk.toLong()));
		if (kind.equals("city_wall")) {
			ru.slaviki.horror.park.Earthworks.gateway(level, box, boundingBox, origin.getY());
		}
	}

	public BlockPos mark(String name) {
		BlockPos at = plan().marks.get(name);
		return at == null ? null : at.offset(origin);
	}

	/** Листва соседних кусков мира могла прорасти внутрь */
	public void prune(Level level) {
		plan().prune(level, origin);
	}
}
