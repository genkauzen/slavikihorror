package ru.slaviki.horror.fest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.mojang.serialization.MapCodec;

/** Тонкое украшение на боку опоры: венок на двери, мишура, фонарь-снежинка на столбе. Держится и под свесом. */
public class HangBlock extends HorizontalDirectionalBlock {
	private final int width, bottom, top, depth;
	private final VoxelShape[] shape = new VoxelShape[4];

	public HangBlock(Properties properties, int width, int bottom, int top, int depth) {
		super(properties.noOcclusion());
		this.width = width;
		this.bottom = bottom;
		this.top = top;
		this.depth = depth;
		double a = (16 - width) / 2.0, b = 16 - a;
		// лицом на север: крепится к южной стороне клетки
		shape[Direction.NORTH.get2DDataValue()] = Block.box(a, bottom, 16 - depth, b, top, 16);
		shape[Direction.SOUTH.get2DDataValue()] = Block.box(a, bottom, 0, b, top, depth);
		shape[Direction.WEST.get2DDataValue()] = Block.box(16 - depth, bottom, a, 16, top, b);
		shape[Direction.EAST.get2DDataValue()] = Block.box(0, bottom, a, depth, top, b);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return simpleCodec(p -> new HangBlock(p, width, bottom, top, depth));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction face = context.getClickedFace();
		BlockState state = defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite());
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return shape[state.getValue(FACING).get2DDataValue()];
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos wall = pos.relative(state.getValue(FACING).getOpposite()), over = pos.above();
		return !level.getBlockState(wall).getCollisionShape(level, wall).isEmpty() || !level.getBlockState(over).getCollisionShape(level, over).isEmpty();
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
	}
}
