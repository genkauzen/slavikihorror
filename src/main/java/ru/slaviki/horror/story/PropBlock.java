package ru.slaviki.horror.story;

import com.mojang.serialization.MapCodec;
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

/** Обстановка вышки: стол радиста или, если hung, карта на стене. Лицом к тому, кто ставит. */
public class PropBlock extends HorizontalDirectionalBlock {
	private static final VoxelShape[] HUNG = {Block.box(0, 1, 0, 16, 15, 1), Block.box(15, 1, 0, 16, 15, 16), Block.box(0, 1, 15, 16, 15, 16), Block.box(0, 1, 0, 1, 15, 16)};
	private final boolean hung;

	public PropBlock(Properties properties, boolean hung) {
		super(properties);
		this.hung = hung;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return simpleCodec(p -> new PropBlock(p, hung));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	/** Не полный куб, но и не проход: без этого дорога Intruder шла сквозь него */
	@Override
	protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) {
		return state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(Direction.Axis.Y) < .3;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return hung ? HUNG[state.getValue(FACING).get2DDataValue()] : super.getShape(state, level, pos, context);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		if (!hung) {
			return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		}
		BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace().getAxis().isHorizontal() ? context.getClickedFace() : context.getHorizontalDirection().getOpposite());
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		Direction out = state.getValue(FACING);
		return !hung || level.getBlockState(pos.relative(out.getOpposite())).isFaceSturdy(level, pos.relative(out.getOpposite()), out);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return hung && from == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
	}
}
