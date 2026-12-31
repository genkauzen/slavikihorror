package ru.slaviki.tests.story;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Куда дойдёт человек и что в постройке ни на чём не держится */
final class Walk {
	private Walk() {
	}

	private static boolean free(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ru.slaviki.horror.home.HatchBlock && state.getValue(TrapDoorBlock.OPEN)) {
			return true;     // крышка стоит у края проёма, человек проходит рядом
		}
		if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof LadderBlock || climb(level, pos) || state.is(BlockTags.LEAVES)) {
			return true;     // листва для игроков проходима
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		return shape.isEmpty() || shape.max(Direction.Axis.Y) <= .5;
	}

	/** Люк проходим, только если под ним лестница */
	private static boolean climb(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof LadderBlock || state.getBlock() instanceof TrapDoorBlock && level.getBlockState(pos.below()).getBlock() instanceof LadderBlock
				&& level.getBlockState(pos.below()).getValue(LadderBlock.FACING) == state.getValue(TrapDoorBlock.FACING);
	}

	private static boolean stand(Level level, BlockPos pos) {
		if (!free(level, pos) || !free(level, pos.above())) {
			return false;
		}
		if (climb(level, pos) || climb(level, pos.below())) {
			return true;
		}
		VoxelShape own = level.getBlockState(pos).getCollisionShape(level, pos);
		VoxelShape below = level.getBlockState(pos.below()).getCollisionShape(level, pos.below());
		return !own.isEmpty() || !below.isEmpty() && below.max(Direction.Axis.Y) >= .5;
	}

	/** Все клетки, где может оказаться игрок, начиная от start, не выходя из box */
	static Set<BlockPos> from(Level level, BlockPos start, BoundingBox box) {
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		for (int dy = 0; dy < 3 && queue.isEmpty(); dy++) {
			for (int d : dy == 0 ? new int[]{0} : new int[]{-dy, dy}) {
				if (queue.isEmpty() && stand(level, start.above(d))) {
					queue.add(start.above(d));
				}
			}
		}
		seen.addAll(queue);
		while (!queue.isEmpty()) {
			BlockPos at = queue.poll();
			List<BlockPos> next = new ArrayList<>();
			if (climb(level, at) || climb(level, at.below())) {
				next.add(at.below());
			}
			if (climb(level, at)) {
				next.add(at.above());
			}
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				BlockPos side = at.relative(dir);
				if (free(level, side) && free(level, side.above())) {
					for (int down = 0; down <= 3; down++) {
						if (stand(level, side.below(down))) {
							next.add(side.below(down));
							break;
						}
						if (!free(level, side.below(down + 1))) {
							break;
						}
					}
				} else if (free(level, at.above(2)) && !tall(level, side)) {
					next.add(side.above());
				}
			}
			for (BlockPos pos : next) {
				if (box.isInside(pos) && stand(level, pos) && seen.add(pos.immutable())) {
					queue.add(pos.immutable());
				}
			}
		}
		return seen;
	}

	/** Забор и стена: не перепрыгнуть */
	private static boolean tall(Level level, BlockPos pos) {
		VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
		return !shape.isEmpty() && shape.max(Direction.Axis.Y) > 1;
	}

	/** Можно ли дотянуться до блока: кто-то стоит в двух шагах */
	static boolean reach(Set<BlockPos> walked, BlockPos pos) {
		return walked.stream().anyMatch(at -> at.distSqr(pos) <= 6 && Math.abs(at.getY() - pos.getY()) <= 2);
	}

	/** Блоки постройки, не связанные гранями с землёй. land - то, что было до постройки. */
	static List<BlockPos> floating(Level level, Set<BlockPos> built) {
		Set<BlockPos> held = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		for (BlockPos pos : built) {
			for (Direction dir : Direction.values()) {
				BlockPos side = pos.relative(dir);
				BlockState other = level.getBlockState(side);
				if (!built.contains(side) && other.isFaceSturdy(level, side, dir.getOpposite()) && !other.is(BlockTags.LEAVES) && held.add(pos)) {
					queue.add(pos);
				}
			}
		}
		while (!queue.isEmpty()) {
			BlockPos at = queue.poll();
			for (Direction dir : Direction.values()) {
				BlockPos side = at.relative(dir);
				if (built.contains(side) && held.add(side)) {
					queue.add(side);
				}
			}
		}
		return built.stream().filter(pos -> !held.contains(pos)).toList();
	}
}
