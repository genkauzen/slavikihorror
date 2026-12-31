package ru.slaviki.horror.home;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Откидная ставня пожарной вышки: щит на петлях сверху, в один или два блока высотой. Открытый поднят навесом над проходом.
 * TOP - клетка с петлями; под ней может висеть ещё одна, её часть щита в поднятом виде лежит дальше от стены.
 */
public class AwningBlock extends ShutterBlock {
	public static final BooleanProperty TOP = BooleanProperty.create("top");
	public static final MapCodec<ShutterBlock> CODEC = simpleCodec(AwningBlock::new);

	public AwningBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(TOP, true));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(TOP);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return !state.getValue(OPEN) ? Shapes3.box(state.getValue(FACING), 0, 0, 13.5, 16, 16, 16)
				: state.getValue(TOP) ? Block.box(0, 13.5, 0, 16, 16, 16) : Shapes.empty();
	}

	/** Ниже ставни того же окна - нижняя половина */
	private static BlockState placed(BlockState state, BlockGetter level, BlockPos pos) {
		BlockState above = level.getBlockState(pos.above());
		return state.setValue(TOP, !(above.getBlock() instanceof AwningBlock && above.getValue(FACING) == state.getValue(FACING) && above.getValue(TOP)));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return placed(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos from) {
		return placed(state, level, pos);
	}
}
