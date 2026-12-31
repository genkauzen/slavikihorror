package ru.slaviki.horror.home;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Люк над лестницей, три положения: закрыт, щель (ajar), открыт.
 * Наследник ванильного люка: по открытому над лестницей игра сама даёт лезть, и редстоун уже есть.
 */
public class HatchBlock extends TrapDoorBlock {
	public static final BooleanProperty AJAR = BooleanProperty.create("ajar");

	public HatchBlock(BlockSetType type, BlockBehaviour.Properties properties) {
		super(type, properties);
		registerDefaultState(defaultBlockState().setValue(HALF, Half.TOP).setValue(AJAR, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(AJAR);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(OPEN) ? super.getShape(state, level, pos, context) : Block.box(0, 13, 0, 16, 16, 16);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState below = context.getLevel().getBlockState(context.getClickedPos().below());
		Direction facing = below.getBlock() instanceof LadderBlock ? below.getValue(LadderBlock.FACING) : context.getHorizontalDirection().getOpposite();
		return super.getStateForPlacement(context).setValue(FACING, facing).setValue(HALF, Half.TOP);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide) {
			boolean open = !state.getValue(OPEN);
			// длинный проём закрывают несколько крышек в ряд: они ходят вместе
			for (BlockPos at : row(level, pos, state)) {
				level.setBlock(at, level.getBlockState(at).setValue(OPEN, open).setValue(AJAR, false), 3);
			}
			swing(level, pos, state.setValue(OPEN, open).setValue(AJAR, false), player, open);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	/** Опустить всю открытую крышку: уходя, он закрывает её за собой */
	public static void shut(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof HatchBlock && state.getValue(OPEN)) {
			for (BlockPos at : row(level, pos, state)) {
				level.setBlock(at, level.getBlockState(at).setValue(OPEN, false).setValue(AJAR, false), 3);
			}
			swing(level, pos, state.setValue(OPEN, false).setValue(AJAR, false), null, false);
		}
	}

	/** Остальные крышки того же ряда, вдоль петель */
	private static List<BlockPos> row(Level level, BlockPos pos, BlockState state) {
		List<BlockPos> row = new ArrayList<>();
		for (Direction dir : new Direction[]{state.getValue(FACING).getClockWise(), state.getValue(FACING).getCounterClockWise()}) {
			for (BlockPos at = pos.relative(dir); row.size() < 8; at = at.relative(dir)) {
				BlockState next = level.getBlockState(at);
				if (next.getBlock() != state.getBlock() || next.getValue(FACING) != state.getValue(FACING) || next.getValue(HALF) != state.getValue(HALF)) {
					break;
				}
				row.add(at);
			}
		}
		return row;
	}

	private static void swing(Level level, BlockPos pos, BlockState state, Player player, boolean open) {
		BlockSetType type = HomeInit.woodOf(state.getBlock()).set;
		level.setBlock(pos, state, 3);
		level.playSound(null, pos, open ? type.trapdoorOpen() : type.trapdoorClose(), SoundSource.BLOCKS, state.getValue(AJAR) ? .35f : .9f, .8f);
		level.gameEvent(player, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
	}

	/** Приоткрыть или прикрыть щель: этим же пользуется Intruder. Открытый настежь не трогает. */
	public static void setAjar(Level level, BlockPos pos, boolean ajar) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof HatchBlock && !state.getValue(OPEN) && state.getValue(AJAR) != ajar) {
			swing(level, pos, state.setValue(AJAR, ajar), null, ajar);
		}
	}

	/** Открыли редстоуном - щели больше нет */
	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
		super.neighborChanged(state, level, pos, block, from, moving);
		BlockState now = level.getBlockState(pos);
		if (now.getBlock() == this && now.getValue(OPEN) && now.getValue(AJAR)) {
			level.setBlock(pos, now.setValue(AJAR, false), 2);
		}
	}
}
