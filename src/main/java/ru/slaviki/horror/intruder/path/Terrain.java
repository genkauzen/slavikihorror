package ru.slaviki.horror.intruder.path;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import ru.slaviki.horror.api.Thin;

/**
 * Что за место в этой клетке для тела в два блока высотой: пол, пустота, вода, стена. Читает живые блоки и помнит их,
 * пока идёт один поиск. Клетка - это блок, где стоят ступни.
 */
public final class Terrain {
	/** Сюда телу не поместиться */
	static final int BLOCKED = 0;
	/** Пусто, но опоры нет: отсюда падают */
	static final int AIR = 1;
	static final int FLOOR = 2;
	static final int WATER = 3;
	static final int KIND = 3;
	static final int DOOR = 8, GATE = 16, LEAVES = 32, LADDER = 64, HATCH = 128;
	/** Старшие биты: высота пола внутри клетки в шестнадцатых */
	private static final int HEIGHT = 8;

	/** Полширины тела */
	private static final double HALF = .29;
	/** Ниже этого - ступенька под ногами, а не препятствие */
	private static final double LOW = .57;

	/** Чем занят один блок */
	private static final int B_FREE = 0, B_LOW = 1, B_SOLID = 2, B_WATER = 3, B_BAD = 4;

	private final ServerLevel level;
	private final Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
	private final Long2IntOpenHashMap blocks = new Long2IntOpenHashMap();
	private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
	private LevelChunk chunk;
	private long chunkAt = ChunkPos.INVALID_CHUNK_POS;

	/** Встретился ли хоть один блок с тонкими стенками */
	private boolean fences;
	/** Открывает ли закрытые двери: кому по сцене нельзя, тот ищет дорогу в обход комнаты, а не упирается в створку */
	private final boolean doors;
	private final Bulk bulk;

	public Terrain(ServerLevel level) {
		this(level, true);
	}

	Terrain(ServerLevel level, boolean doors) {
		this(level, doors, Bulk.NONE);
	}

	Terrain(ServerLevel level, boolean doors, Bulk bulk) {
		this.level = level;
		this.bulk = bulk;
		this.doors = doors;
		cells.defaultReturnValue(-1);
		blocks.defaultReturnValue(-1);
	}

	static int kind(int cell) {
		return cell & KIND;
	}

	/** Высота пола над низом клетки */
	static double height(int cell) {
		return (cell >> HEIGHT) / 16.;
	}

	/** Можно ли здесь находиться и что под ногами */
	int cell(int x, int y, int z) {
		long key = BlockPos.asLong(x, y, z);
		int known = cells.get(key);
		if (known < 0) {
			known = work(x, y, z);
			cells.put(key, known);
		}
		return known;
	}

	boolean stands(int x, int y, int z) {
		return kind(cell(x, y, z)) >= FLOOR;
	}

	private int work(int x, int y, int z) {
		if (bulk.fills(x, y, z)) {
			return BLOCKED;
		}
		int feet = block(x, y, z), head = block(x, y + 1, z);
		int feetWhat = feet & 7, headWhat = head & 7;
		if (feetWhat == B_SOLID || feetWhat == B_BAD || headWhat != B_FREE && headWhat != B_WATER) {
			return BLOCKED;
		}
		int flags = feet & 248 | head & 248 & ~LADDER;
		if (headWhat == B_WATER) {
			return BLOCKED;      // под водой не ходит, только бредёт с головой наружу
		}
		if (feetWhat == B_WATER) {
			return WATER | flags | 12 << HEIGHT;
		}
		double high = feetWhat == B_LOW ? (feet >> HEIGHT) / 16. : 0;
		if (high > .1 && (block(x, y + 2, z) & 7) != B_FREE) {
			return BLOCKED;      // со ступеньки головой в потолок
		}
		if (high == 0) {
			int below = block(x, y - 1, z);
			// тропа, пашня и грязь чуть ниже целого блока, но это пол
			if ((below & 7) != B_SOLID || below >> HEIGHT < 14 || below >> HEIGHT > 16) {
				return AIR | flags;
			}
		}
		return FLOOR | flags | (int) Math.round(high * 16) << HEIGHT;
	}

	/** Чем занят блок для тела посередине клетки. Старшие биты - высота верха в шестнадцатых */
	private int block(int x, int y, int z) {
		long key = BlockPos.asLong(x, y, z);
		int known = blocks.get(key);
		if (known < 0) {
			known = look(x, y, z);
			blocks.put(key, known);
		}
		return known;
	}

	BlockState state(int x, int y, int z) {
		long where = ChunkPos.asLong(x >> 4, z >> 4);
		if (where != chunkAt) {
			chunkAt = where;
			chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		}
		return chunk == null ? null : chunk.getBlockState(at.set(x, y, z));
	}

	private int look(int x, int y, int z) {
		BlockState state = state(x, y, z);
		if (state == null) {
			return B_BAD;       // не загружено
		}
		if (state.isAir()) {
			return B_FREE;
		}
		var block = state.getBlock();
		if (block instanceof LeavesBlock) {
			return B_FREE | LEAVES;
		}
		if (block instanceof DoorBlock) {
			return doors && DoorBlock.isWoodenDoor(state) || state.getValue(DoorBlock.OPEN) ? B_FREE | DOOR : B_SOLID | 16 << HEIGHT;
		}
		if (block instanceof FenceGateBlock) {
			return B_FREE | GATE;
		}
		if (!state.getFluidState().isEmpty()) {
			if (!state.getFluidState().is(FluidTags.WATER)) {
				return B_BAD;
			}
			return state.getCollisionShape(level, at).isEmpty() ? B_WATER : B_SOLID;
		}
		if (state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state) || state.is(Blocks.COBWEB) || state.is(Blocks.POWDER_SNOW)
				|| state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.CACTUS) || state.is(Blocks.WITHER_ROSE)) {
			return B_BAD;
		}
		if (block instanceof Thin thin) {
			fences = true;
			// вагон: между клетками стоят тонкие стенки, их проверяет wall(), а не форма в середине клетки
			if (thin.hollow(state)) {
				return B_FREE | (door(state, thin) ? DOOR : 0);
			}
			return B_SOLID | (thin.floor(state) ? (int) Math.round(state.getCollisionShape(level, at).max(Direction.Axis.Y) * 16) : 16) << HEIGHT;
		}
		int flags = state.is(BlockTags.CLIMBABLE) ? LADDER : 0;
		var shape = state.getCollisionShape(level, at);
		if (shape.isEmpty()) {
			return B_FREE | flags;
		}
		if (block instanceof TrapDoorBlock && !state.getValue(TrapDoorBlock.OPEN)) {
			// закрытая крышка: сверху по ней ходят, а снизу по лестнице её можно поднять
			return state.is(BlockTags.WOODEN_TRAPDOORS) || block instanceof ru.slaviki.horror.home.HatchBlock
					? (state.getValue(TrapDoorBlock.HALF) == Half.TOP ? B_SOLID | HATCH | 16 << HEIGHT : B_LOW | HATCH | 3 << HEIGHT) : B_SOLID | 16 << HEIGHT;
		}
		double top = 0;
		for (AABB box : shape.toAabbs()) {
			if (box.maxX > .5 - HALF && box.minX < .5 + HALF && box.maxZ > .5 - HALF && box.minZ < .5 + HALF) {
				top = Math.max(top, box.maxY);
			}
		}
		if (top == 0) {
			return B_FREE | flags;
		}
		if (top <= LOW) {
			// кровать, саркофаг, приборы: по мебели дороги нет
			return state.isPathfindable(PathComputationType.LAND) || top < .3 || state.is(BlockTags.SLABS) || state.is(BlockTags.STAIRS) || state.is(Blocks.SNOW)
					? B_LOW | flags | (int) Math.ceil(top * 16) << HEIGHT : B_SOLID | (int) Math.ceil(top * 16) << HEIGHT;
		}
		if (state.hasBlockEntity()) {
			return B_SOLID;      // по сундукам и приборам не ходит
		}
		// забор высотой полтора блока ступенькой не считается
		return B_SOLID | flags | (int) Math.round(Math.min(top, 1.5) * 16) << HEIGHT;
	}

	/** Крышка люка в этом блоке, которую надо поднять, поднимаясь по лестнице */
	boolean hatch(int x, int y, int z) {
		return (block(x, y, z) & HATCH) != 0;
	}

	boolean ladder(int x, int y, int z) {
		return (block(x, y, z) & LADDER) != 0;
	}

	/** Тело пройдёт сквозь этот блок */
	boolean free(int x, int y, int z) {
		int what = block(x, y, z) & 7;
		return what == B_FREE || what == B_WATER;
	}

	private static boolean door(BlockState state, Thin thin) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (thin.door(state, side)) {
				return true;
			}
		}
		return false;
	}

	/** Не пускает ли тонкая стенка из клетки на сторону side; закрытую дверь он откроет, если ему по сцене можно */
	boolean fenced(int x, int y, int z, Direction side) {
		cell(x, y, z);
		cell(x + side.getStepX(), y, z + side.getStepZ());
		if (!fences) {
			return false;      // рядом нет ни одного вагона: в обычном лесу проверка ничего не стоит
		}
		for (int up = 0; up < 2; up++) {
			BlockState here = state(x, y + up, z), there = state(x + side.getStepX(), y + up, z + side.getStepZ());
			if (here != null && Thin.shut(here, side, doors) || there != null && Thin.shut(there, side.getOpposite(), doors)) {
				return true;
			}
		}
		return false;
	}

	/** Гладкая ли стена перед лицом: иначе искать край незачем */
	boolean wall(int x, int y, int z, Direction in) {
		return (block(x + in.getStepX(), y, z + in.getStepZ()) & 7) == B_SOLID;
	}
}
