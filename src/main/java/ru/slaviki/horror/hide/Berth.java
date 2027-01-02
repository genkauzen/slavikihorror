package ru.slaviki.horror.hide;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.rail.CarAnchorEntity;
import ru.slaviki.horror.rail.CarKind;
import ru.slaviki.horror.rail.HullBlock;
import ru.slaviki.horror.rail.HullShape;
import ru.slaviki.horror.rail.Rail;
import ru.slaviki.horror.rail.RailInit;

/** Места вагона, где можно спрятаться: сама полка, место под нижней полкой и нижний ярус стеллажа багажного. */
final class Berth {
	/** Толщина нижней полки */
	private static final double BED = 6 / 16.;

	private Berth() {
	}

	private static HullShape shape(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(RailInit.HULL) ? state.getValue(HullBlock.SHAPE) : null;
	}

	static int kind(Level level, BlockPos pos, BlockState hull) {
		return switch (hull.getValue(HullBlock.SHAPE)) {
			case LOW_BUNK, HIGH_BUNK, SIDE_BUNK -> HideInit.BUNK;
			case FLOOR -> shape(level, pos.above()) == HullShape.LOW_BUNK ? HideInit.BAG : 0;
			case SOLID -> shape(level, pos.below()) == HullShape.FLOOR && car(level, pos) instanceof CarAnchorEntity car && car.kind() == CarKind.LUGGAGE ? HideInit.BAG : 0;
			default -> 0;
		};
	}

	/** Смотрит на торец нижней полки, а не на матрас и не на стенку за ним */
	static boolean edge(BlockState hull, BlockHitResult hit) {
		return hull.getValue(HullBlock.SHAPE) == HullShape.LOW_BUNK && hit.getDirection().getAxis() != Direction.Axis.Y
				&& hit.getLocation().y - hit.getBlockPos().getY() <= BED;
	}

	private static CarAnchorEntity car(Level level, BlockPos pos) {
		return Rail.findAnchor(level, pos);
	}

	/** Где человек лежит: на полу вагона под полкой или под нижним ярусом стеллажа */
	static Vec3 under(Level level, BlockPos pos) {
		BlockPos floor = shape(level, pos) == HullShape.FLOOR ? pos : pos.below();
		return Vec3.atBottomCenterOf(floor).add(0, level.getBlockState(floor).getCollisionShape(level, floor).max(Direction.Axis.Y), 0);
	}

	/** Место в проходе перед полкой или стеллажом. null - вагона уже нет */
	static Vec3 front(Level level, BlockPos pos) {
		CarAnchorEntity car = car(level, pos);
		return car == null ? null : car.aisle(pos);
	}
}
