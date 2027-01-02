package ru.slaviki.horror.gear;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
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
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import ru.slaviki.horror.frost.Climate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Настенный барометр: стрелка показывает, что будет вечером. Ток не нужен. */
public class WeatherStationBlock extends BaseEntityBlock {
	private static final MapCodec<WeatherStationBlock> CODEC = simpleCodec(WeatherStationBlock::new);
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	/** Стрелка: ясно, снег, сильный снег, шторм */
	public static final IntegerProperty SKY = IntegerProperty.create("sky", 0, 3);
	private static final VoxelShape NORTH = Block.box(1, 1, 13.5, 15, 15, 16), SOUTH = Block.box(1, 1, 0, 15, 15, 2.5),
			WEST = Block.box(13.5, 1, 1, 16, 15, 15), EAST = Block.box(0, 1, 1, 2.5, 15, 15);

	public WeatherStationBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(SKY, 0));
	}

	/** Свериться с прогнозом: переставить стрелку и вернуть код терминала (4 - оттепель, на шкале это снег) */
	public static int refresh(ServerLevel level, BlockPos pos) {
		Climate.Kind forecast = Climate.next(level);
		int code = switch (forecast) {
			case THAW -> 4;
			case NORMAL -> 1;
			case COLD -> 0;
			case DEADLY, STORM -> 2;
		};
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof WeatherStationBlock) {
			int sky = switch (forecast) {
				case COLD -> 0;
				case NORMAL, THAW -> 1;
				case DEADLY -> 2;
				case STORM -> 3;
			};
			if (state.getValue(SKY) != sky) {
				level.setBlock(pos, state.setValue(SKY, sky), Block.UPDATE_ALL);
			}
		}
		return code;
	}

	@Override
	protected MapCodec<WeatherStationBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, SKY);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new WeatherStationEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? null : createTickerHelper(type, Things.WEATHER_STATION_ENTITY, (world, pos, now, station) -> station.tick());
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel server) {
			refresh(server, pos);
			player.displayClientMessage(Component.translatable("message.slaviki_gear.weather_station.reading", Math.round(Climate.now(server)),
					Component.translatable("frost.kind." + Climate.next(server).name().toLowerCase(java.util.Locale.ROOT)), Math.round(Climate.nextNight(server))), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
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
