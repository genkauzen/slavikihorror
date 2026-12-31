package ru.slaviki.horror.story;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Тонкий прибор на стене: висит, пока есть на чём; лицом от стены */
public abstract class WallDeviceBlock extends DeviceBlock {
	private final VoxelShape[] shapes = new VoxelShape[4];

	/** north - форма прибора, смотрящего на север (висит на южной стене) */
	protected WallDeviceBlock(Properties properties, VoxelShape north) {
		super(properties, north, north);
		var box = north.bounds();
		double x1 = box.minX * 16, x2 = box.maxX * 16, y1 = box.minY * 16, y2 = box.maxY * 16, depth = (1 - box.minZ) * 16;
		shapes[Direction.NORTH.get2DDataValue()] = north;
		shapes[Direction.SOUTH.get2DDataValue()] = Block.box(16 - x2, y1, 0, 16 - x1, y2, depth);
		shapes[Direction.WEST.get2DDataValue()] = Block.box(16 - depth, y1, 16 - x2, 16, y2, 16 - x1);
		shapes[Direction.EAST.get2DDataValue()] = Block.box(0, y1, x1, depth, y2, x2);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return shapes[state.getValue(FACING).get2DDataValue()];
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		for (Direction look : context.getNearestLookingDirections()) {
			if (look.getAxis().isHorizontal()) {
				BlockState state = defaultBlockState().setValue(FACING, look.getOpposite());
				if (state.canSurvive(context.getLevel(), context.getClickedPos())) {
					return state;
				}
			}
		}
		return null;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		Direction facing = state.getValue(FACING);
		BlockPos wall = pos.relative(facing.getOpposite());
		return level.getBlockState(wall).isFaceSturdy(level, wall, facing);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
		return from == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, from, neighbor, level, pos, neighborPos);
	}
}
