package ru.slaviki.horror.home;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Четыре борозды от когтей на дереве, двери или деревянной стене. Лежат в воздухе перед ней, самой постройки не трогают:
 * ударил - стёр, не тронул - через несколько дней затянутся сами.
 */
public class ClawBlock extends Block {
	public static final int DAY = 24000, CUTS = 3;
	/** Куда смотрит исцарапанная сторона */
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
	public static final IntegerProperty CUT = IntegerProperty.create("cut", 0, CUTS - 1);
	/** Дверь закрыта. На распахнутой борозды повисли бы в воздухе */
	public static final BooleanProperty SHOWN = BooleanProperty.create("shown");

	public ClawBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER).setValue(CUT, 0).setValue(SHOWN, true));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, HALF, CUT, SHOWN);
	}

	/** Процарапать: lower - воздух перед стеной, над ним тоже должен быть воздух. false - здесь не на чем */
	public static boolean carve(ServerLevel level, BlockPos lower, Direction facing, int cut, int life) {
		BlockPos upper = lower.above();
		if (!room(level, lower, facing) || !room(level, upper, facing)) {
			return false;
		}
		BlockState state = HomeInit.CLAWS.defaultBlockState().setValue(FACING, facing).setValue(CUT, cut);
		level.setBlock(lower, state, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
		level.setBlock(upper, state.setValue(HALF, DoubleBlockHalf.UPPER), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
		level.scheduleTick(lower, HomeInit.CLAWS, life);
		return true;
	}

	private static boolean room(BlockGetter level, BlockPos pos, Direction facing) {
		BlockPos wall = pos.relative(facing.getOpposite());
		BlockState state = level.getBlockState(wall);
		return level.getBlockState(pos).isAir() && state.is(BlockTags.MINEABLE_WITH_AXE) && !state.hasBlockEntity() && flush(level, wall, facing);
	}

	private static boolean flush(BlockGetter level, BlockPos wall, Direction facing) {
		return Block.isFaceFull(level.getBlockState(wall).getCollisionShape(level, wall), facing);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return switch (state.getValue(FACING)) {
			case SOUTH -> Block.box(0, 0, 0, 16, 16, .5);
			case EAST -> Block.box(0, 0, 0, .5, 16, 16);
			case WEST -> Block.box(15.5, 0, 0, 16, 16, 16);
			default -> Block.box(0, 0, 15.5, 16, 16, 16);
		};
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.removeBlock(pos, false);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos wall = pos.relative(state.getValue(FACING).getOpposite());
		return flush(level, wall, state.getValue(FACING)) || level.getBlockState(wall).getBlock() instanceof DoorBlock;
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
		Direction pair = state.getValue(HALF) == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
		if (direction == pair && !other.is(this) || !canSurvive(state, level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}
		return state.setValue(SHOWN, flush(level, pos.relative(state.getValue(FACING).getOpposite()), state.getValue(FACING)));
	}
}
