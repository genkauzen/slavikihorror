package ru.slaviki.horror.gear;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.api.Noise;

/** Коробочка на стене: мигает и тихо пищит, когда любая камера поблизости заметила движение. Ни привязки, ни тока ей не нужно. */
public class SensorBlock extends BaseEntityBlock {
	private static final MapCodec<SensorBlock> CODEC = simpleCodec(SensorBlock::new);
	/** Куда смотрит, от стены в комнату */
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	/** Сколько вспышек осталось: на нечётных лампа горит и звучит писк */
	public static final IntegerProperty BLINKS = IntegerProperty.create("blinks", 0, 5);
	private static final int HALF = 10;
	private static final VoxelShape NORTH = Block.box(5, 5, 13.5, 11, 12, 16), SOUTH = Block.box(5, 5, 0, 11, 12, 2.5),
			WEST = Block.box(13.5, 5, 5, 16, 12, 11), EAST = Block.box(0, 5, 5, 2.5, 12, 11);

	public SensorBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(BLINKS, 0));
	}

	/** Пискнуть. Пока звенит, повторный сигнал ничего не добавляет. */
	static void ring(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.getValue(BLINKS) == 0) {
			level.setBlock(pos, state.setValue(BLINKS, 5), 3);
			beep(level, pos);
			level.scheduleTick(pos, state.getBlock(), HALF);
		}
	}

	/** Один писк: мимо камеры прошёл свой */
	static void chirp(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.getValue(BLINKS) == 0) {
			level.setBlock(pos, state.setValue(BLINKS, 1), 3);
			level.playSound(null, pos, Things.SENSOR, SoundSource.BLOCKS, .35f, 1.3f);
			level.scheduleTick(pos, state.getBlock(), HALF);
		}
	}

	private static void beep(ServerLevel level, BlockPos pos) {
		level.playSound(null, pos, Things.SENSOR, SoundSource.BLOCKS, .5f, 1);
		Noise.make(level, Vec3.atCenterOf(pos), null, 8);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		int left = state.getValue(BLINKS) - 1;
		if (left < 0) {
			return;
		}
		level.setBlock(pos, state.setValue(BLINKS, left), 3);
		if (left % 2 == 1) {
			beep(level, pos);
		}
		if (left > 0) {
			level.scheduleTick(pos, this, HALF);
		}
	}

	@Override
	protected MapCodec<SensorBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, BLINKS);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new SensorEntity(pos, state);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		for (Direction look : context.getNearestLookingDirections()) {
			BlockState state = look.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, look.getOpposite()) : null;
			if (state != null && state.canSurvive(context.getLevel(), context.getClickedPos())) {
				return state;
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
	protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos from) {
		return side == state.getValue(FACING).getOpposite() && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, side, neighbor, level, pos, from);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return switch (state.getValue(FACING)) {
			case NORTH -> NORTH;
			case WEST -> WEST;
			case EAST -> EAST;
			default -> SOUTH;
		};
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}
}
