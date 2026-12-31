package ru.slaviki.horror.story.trail;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import ru.slaviki.horror.story.StoryInit;

/**
 * Отрезок натоптанной тропы от столбика до столбика. На утоптанной земле деревья не растут и следов не видно.
 * Через воду - доски. В начале тропы щит с картой.
 */
public final class TrailPiece extends StructurePiece {
	private static final double STEP = 13;
	/** Утоптанное перед вышкой и так есть */
	private static final double YARD = 12;
	private static final int TALL = 40;
	private final BlockPos from, to;
	/** Щит стоит у начала отрезка */
	private final boolean board, post;
	/** На этом отрезке в стороне стоят кормушка и фотоловушка */
	private final boolean trap;

	private TrailPiece(BlockPos from, BlockPos to, boolean board, boolean post, boolean trap) {
		super(StoryInit.TRAIL, 0, BoundingBox.fromCorners(from.offset(0, -TALL, 0), to.offset(0, TALL, 0)).inflatedBy(trap ? 9 : 4));
		this.from = from;
		this.to = to;
		this.board = board;
		this.post = post;
		this.trap = trap;
	}

	public TrailPiece(CompoundTag tag) {
		super(StoryInit.TRAIL, tag);
		from = BlockPos.of(tag.getLong("From"));
		to = BlockPos.of(tag.getLong("To"));
		board = tag.getBoolean("Board");
		post = tag.getBoolean("Post");
		trap = tag.getBoolean("Trap");
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putLong("From", from.asLong());
		tag.putLong("To", to.asLong());
		tag.putBoolean("Board", board);
		tag.putBoolean("Post", post);
		tag.putBoolean("Trap", trap);
	}

	public boolean board() {
		return board;
	}

	public boolean post() {
		return post;
	}

	public BlockPos start() {
		return from;
	}

	public BlockPos end() {
		return to;
	}

	/** Отрезки от вышки до вышки, а если соседей нет - восемь столбиков в самую ровную сторону. Щиты на обоих концах. */
	public static List<TrailPiece> lead(IntBinaryOperator height, int sea, BlockPos a, BlockPos b, RandomSource random) {
		List<BlockPos> way = new ArrayList<>();
		if (b != null) {
			way = walk(height, sea, a, b, 40, 3, random);
		} else {
			double best = Double.MAX_VALUE;
			for (int i = 0; i < 8; i++) {
				double angle = Math.PI * i / 4;
				List<BlockPos> one = walk(height, sea, a, a.offset((int) (Math.cos(angle) * 118), 0, (int) (Math.sin(angle) * 118)), 8, 3, random);
				double rough = 0;
				for (int j = 1; j < one.size(); j++) {
					rough += cost(height, sea, one.get(j - 1), one.get(j).getX(), one.get(j).getZ());
				}
				if (rough < best) {
					best = rough;
					way = one;
				}
			}
		}
		List<TrailPiece> pieces = new ArrayList<>();
		for (int i = 1; i < way.size(); i++) {
			boolean last = i == way.size() - 1;
			pieces.add(new TrailPiece(way.get(i - 1), way.get(i), i == 1, true, i == way.size() / 2));
			if (last) {
				pieces.add(new TrailPiece(way.get(i), way.get(i), true, false, false));
			}
		}
		return pieces;
	}

	/** Кольцо: от каждого места к следующему и от последнего к первому. Щит у выхода с каждого места, кормушка одна на всё кольцо. */
	public static List<TrailPiece> ring(IntBinaryOperator height, int sea, List<BlockPos> places, RandomSource random) {
		List<TrailPiece> pieces = new ArrayList<>();
		for (int i = 0; i < places.size(); i++) {
			List<BlockPos> way = walk(height, sea, places.get(i), places.get((i + 1) % places.size()), 20, 1, random);
			for (int j = 1; j < way.size(); j++) {
				pieces.add(new TrailPiece(way.get(j - 1), way.get(j), j == 1, true, i == 0 && j == way.size() / 2));
			}
		}
		return pieces;
	}

	/** Шаг за шагом к цели, обходя крутое и воду. fan - сколько направлений пробовать в каждую сторону от прямого: рельеф считается долго, а кольцо длинное. По той же причине кольцо прикидывает склоны по редкой сетке */
	private static List<BlockPos> walk(IntBinaryOperator height, int sea, BlockPos a, BlockPos b, int most, int fan, RandomSource random) {
		double far = Math.hypot(b.getX() - a.getX(), b.getZ() - a.getZ());
		double x = a.getX() + (b.getX() - a.getX()) / far * YARD, z = a.getZ() + (b.getZ() - a.getZ()) / far * YARD;
		List<BlockPos> way = new ArrayList<>(List.of(at(height, x, z)));
		while (way.size() < most && Math.hypot(b.getX() - x, b.getZ() - z) > YARD + STEP * .8) {
			double ahead = Math.atan2(b.getZ() - z, b.getX() - x), least = Double.MAX_VALUE, turn = 0;
			for (int i = -fan; i <= fan; i++) {
				double angle = ahead + i * (fan == 3 ? .24 : .4) + (random.nextDouble() - .5) * .12;
				double now = cost(fan == 1 ? (cx, cz) -> height.applyAsInt(cx & ~3, cz & ~3) : height, sea, way.getLast(), Mth.floor(x + Math.cos(angle) * STEP), Mth.floor(z + Math.sin(angle) * STEP)) + Math.abs(i) * .5;
				if (now < least) {
					least = now;
					turn = angle;
				}
			}
			x += Math.cos(turn) * STEP;
			z += Math.sin(turn) * STEP;
			way.add(at(height, x, z));
		}
		return way;
	}

	private static BlockPos at(IntBinaryOperator height, double x, double z) {
		int bx = Mth.floor(x), bz = Mth.floor(z);
		return new BlockPos(bx, height.applyAsInt(bx, bz), bz);
	}

	private static double cost(IntBinaryOperator height, int sea, BlockPos from, int x, int z) {
		int mx = (from.getX() + x) / 2, mz = (from.getZ() + z) / 2;
		int middle = height.applyAsInt(mx, mz), end = height.applyAsInt(x, z);
		return Math.abs(middle - from.getY()) + Math.abs(end - middle) + (end <= sea ? 9 : 0) + (middle <= sea ? 5 : 0);
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pivot) {
		double length = Math.max(1, Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ()));
		// небольшой изгиб: по линейке в лесу никто не ходит
		RandomSource own = RandomSource.create(from.asLong() * 31 + to.asLong());
		double bow = (own.nextDouble() - .5) * 3;
		double ux = (to.getX() - from.getX()) / length, uz = (to.getZ() - from.getZ()) / length;
		if (post) {
			for (int x = Math.max(box.minX(), boundingBox.minX()); x <= Math.min(box.maxX(), boundingBox.maxX()); x++) {
				for (int z = Math.max(box.minZ(), boundingBox.minZ()); z <= Math.min(box.maxZ(), boundingBox.maxZ()); z++) {
					double dx = x - from.getX(), dz = z - from.getZ();
					double along = Mth.clamp(dx * ux + dz * uz, 0, length);
					double aside = dx * -uz + dz * ux - bow * Math.sin(along / length * Math.PI);
					double over = Math.hypot(aside, Math.max(0, Math.abs(dx * ux + dz * uz - length / 2) - length / 2));
					if (over < 1.35 + .45 * Math.sin(x * 1.3 + z * .7)) {
						tread(level, box, x, z);
					}
					// столбики стоят в двух шагах сбоку: ветки между ними обрублены, иначе огонька не видно
					double line = dx * -uz + dz * ux;
					if (over < 2 || line > .6 && line < 3.4 && over < 4) {
						lop(level, box, x, z);
					}
				}
			}
			// столбик на шаг в стороне от середины, лицом вдоль тропы
			BlockPos beside = to.offset((int) Math.round(-uz * 2), 0, (int) Math.round(ux * 2));
			post(level, box, beside, StoryInit.WAYMARK.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.getNearest(ux, 0, uz)));
		}
		if (trap) {
			feeder(level, box, ux, uz);
		}
		if (board) {
			board(level, box, post ? ux : 1, post ? uz : 0);
		}
	}

	/** Верхний блок земли в колонке; деревья и снег не считаются */
	private static BlockPos ground(WorldGenLevel level, int x, int z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
		for (int i = 0; i < 40; i++) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES) && !state.is(Blocks.SNOW) && (state.blocksMotion() || !state.getFluidState().isEmpty())) {
				break;
			}
			pos.move(Direction.DOWN);
		}
		return pos.immutable();
	}

	private static void tread(WorldGenLevel level, BoundingBox box, int x, int z) {
		BlockPos soil = ground(level, x, z);
		if (!box.isInside(soil)) {
			return;
		}
		BlockState state = level.getBlockState(soil);
		if (!state.getFluidState().isEmpty()) {
			level.setBlock(soil, Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
			return;
		}
		if (state.is(BlockTags.DIRT) || state.is(BlockTags.SAND)) {
			int roll = Math.floorMod(x * 734287 + z * 912931, 10);
			// утоптанный блок ниже полного: снег на нём не лежит
			level.setBlock(soil, roll < 7 ? Blocks.DIRT_PATH.defaultBlockState() : roll < 9 ? Blocks.GRAVEL.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState(), 2);
		}
		for (int up = 1; up <= 3; up++) {
			BlockPos over = soil.above(up);
			BlockState grown = level.getBlockState(over);
			if (!grown.isAir() && grown.getFluidState().isEmpty() && (grown.canBeReplaced() || grown.getCollisionShape(level, over).isEmpty())) {
				level.setBlock(over, Blocks.AIR.defaultBlockState(), 2);
			}
		}
	}

	private static void lop(WorldGenLevel level, BoundingBox box, int x, int z) {
		BlockPos soil = ground(level, x, z);
		for (int up = 1; up <= 4; up++) {
			BlockPos over = soil.above(up);
			if (box.isInside(over) && (level.getBlockState(over).is(BlockTags.LEAVES) || level.getBlockState(over).is(BlockTags.SAPLINGS))) {
				level.setBlock(over, Blocks.AIR.defaultBlockState(), 2);
			}
		}
	}

	private static void post(WorldGenLevel level, BoundingBox box, BlockPos at, BlockState what) {
		BlockPos soil = ground(level, at.getX(), at.getZ());
		if (!box.isInside(soil)) {
			return;
		}
		BlockState state = level.getBlockState(soil);
		if (!state.isFaceSturdy(level, soil, Direction.UP)) {
			level.setBlock(soil, (state.getFluidState().isEmpty() ? Blocks.COARSE_DIRT : Blocks.SPRUCE_LOG).defaultBlockState(), 2);
		}
		level.setBlock(soil.above(), what, 2);
	}

	/** Кормушка под навесом в шести шагах от тропы и ловушка напротив неё */
	private void feeder(WorldGenLevel level, BoundingBox box, double ux, double uz) {
		Direction out = Direction.getNearest(uz, 0, -ux);
		BlockPos middle = new BlockPos((from.getX() + to.getX()) / 2, 0, (from.getZ() + to.getZ()) / 2);
		post(level, box, middle.relative(out, 4), StoryInit.TRAP.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, out));
		BlockPos rack = middle.relative(out, 8);
		BlockPos soil = ground(level, rack.getX(), rack.getZ());
		put(level, box, soil.above(), Blocks.HAY_BLOCK.defaultBlockState());
		put(level, box, soil.above(2), Blocks.SPRUCE_FENCE.defaultBlockState());
		put(level, box, soil.above(3), Blocks.SPRUCE_SLAB.defaultBlockState());
		for (int side = -1; side <= 1; side += 2) {
			BlockPos edge = rack.relative(out.getClockWise(), side);
			put(level, box, edge.atY(soil.getY() + 3), Blocks.SPRUCE_SLAB.defaultBlockState());
		}
		// поляна перед объективом: молодые ёлки здесь выедены
		for (int i = 4; i <= 9; i++) {
			for (int side = -2; side <= 2; side++) {
				BlockPos at = middle.relative(out, i).relative(out.getClockWise(), side);
				BlockPos floor = ground(level, at.getX(), at.getZ());
				if (box.isInside(floor) && level.getBlockState(floor).is(BlockTags.DIRT)) {
					level.setBlock(floor, (Math.floorMod(at.getX() * 7 + at.getZ() * 13, 5) < 3 ? Blocks.GRAVEL : Blocks.DIRT_PATH).defaultBlockState(), 2);
				}
			}
		}
	}

	/** Щит: две стойки, доска с картой, козырёк. Стоит сбоку от начала тропы, лицом к ней. */
	private void board(WorldGenLevel level, BoundingBox box, double ux, double uz) {
		Direction out = Direction.getNearest(-uz, 0, ux);
		Direction wide = out.getClockWise();
		BlockPos middle = from.relative(out.getOpposite(), 3);
		int base = ground(level, middle.getX(), middle.getZ()).getY() + 1;
		middle = middle.atY(base);
		List<BlockPos> fences = new ArrayList<>();
		for (int side = -1; side <= 1; side++) {
			BlockPos foot = middle.relative(wide, side);
			if (side != 0) {
				for (int up = 0; up < 2; up++) {
					put(level, box, foot.above(up), Blocks.SPRUCE_FENCE.defaultBlockState());
					fences.add(foot.above(up));
				}
				// на склоне стойка достаёт до земли
				for (int down = 1; down < 5 && level.getBlockState(foot.below(down)).canBeReplaced(); down++) {
					put(level, box, foot.below(down), Blocks.SPRUCE_FENCE.defaultBlockState());
				}
			}
			put(level, box, foot.above(2), Blocks.SPRUCE_SLAB.defaultBlockState());
		}
		put(level, box, middle.above(), Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState());
		put(level, box, middle.above().relative(out), StoryInit.CHART.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, out));
		for (BlockPos fence : fences) {
			if (box.isInside(fence) && level.getBlockState(fence).is(Blocks.SPRUCE_FENCE)) {
				level.setBlock(fence, Block.updateFromNeighbourShapes(level.getBlockState(fence), level, fence), 2);
			}
		}
	}

	private static void put(WorldGenLevel level, BoundingBox box, BlockPos at, BlockState state) {
		// чужую постройку не трогает: крыльцо вышки бывает совсем рядом
		BlockState was = level.getBlockState(at);
		if (box.isInside(at) && (was.canBeReplaced() || was.is(BlockTags.LEAVES) || was.is(BlockTags.DIRT))) {
			level.setBlock(at, state, 2);
		}
	}
}
