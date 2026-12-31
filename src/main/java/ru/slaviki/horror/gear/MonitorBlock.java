package ru.slaviki.horror.gear;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Настенный монитор наблюдения: показывает живую картинку с камер привязанного планшета и передаёт звук. */
public class MonitorBlock extends BaseEntityBlock {
	private static final MapCodec<MonitorBlock> CODEC = simpleCodec(MonitorBlock::new);
	/** Куда смотрит экран, от стены в комнату */
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty ON = BooleanProperty.create("on");
	public static final BooleanProperty SOUND = BooleanProperty.create("sound");

	private static final VoxelShape NORTH = Block.box(0.5, 3, 12.8, 15.5, 13, 16);
	private static final VoxelShape SOUTH = Block.box(0.5, 3, 0, 15.5, 13, 3.2);
	private static final VoxelShape WEST = Block.box(12.8, 3, 0.5, 16, 13, 15.5);
	private static final VoxelShape EAST = Block.box(0, 3, 0.5, 3.2, 13, 15.5);

	public MonitorBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(ON, false).setValue(SOUND, true));
	}

	@Override
	protected MapCodec<MonitorBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, ON, SOUND);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new MonitorEntity(pos, state);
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
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (stack.is(Things.TAPE_ITEM)) {
			if (player instanceof ServerPlayer server) {
				Tape.Label label = stack.get(Things.TAPE);
				if (label != null) {
					Watch.openMonitorTape(server, pos, label);
				} else {
					player.displayClientMessage(Component.translatable("screen.slaviki_gear.blank"), true);
				}
			}
			return ItemInteractionResult.sidedSuccess(level.isClientSide);
		}
		if (!stack.is(Things.TABLET) || !(level.getBlockEntity(pos) instanceof MonitorEntity monitor)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (player instanceof ServerPlayer server) {
			Component reply = monitor.bind(server, stack);
			player.displayClientMessage(reply, true);
			Watch.syncMonitor(server.serverLevel(), pos);
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof MonitorEntity monitor)) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide && level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
			if (player.isShiftKeyDown()) {
				boolean on = monitor.toggleSound();
				serverLevel.playSound(null, pos, on ? Things.TABLET_ON : Things.TABLET_OFF, SoundSource.BLOCKS, .4f, 1f);
				player.displayClientMessage(Component.translatable(on ? "message.slaviki_gear.monitor.sound_on" : "message.slaviki_gear.monitor.sound_off"), true);
				Watch.syncMonitor(serverLevel, pos);
			} else {
				Watch.openMonitor(serverPlayer, pos);
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
		if (!state.is(next.getBlock()) && level instanceof ServerLevel serverLevel) {
			if (level.getBlockEntity(pos) instanceof MonitorEntity monitor) {
				MonitorEntity.LOADED.remove(monitor);
			}
			Watch.monitorRemoved(serverLevel, pos);
		}
		super.onRemove(state, level, pos, next, moved);
	}

	static void updateState(Level level, BlockPos pos, boolean on, boolean sound) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof MonitorBlock) {
			BlockState updated = state.setValue(ON, on).setValue(SOUND, sound);
			if (updated != state) {
				level.setBlock(pos, updated, Block.UPDATE_ALL);
			}
		}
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
