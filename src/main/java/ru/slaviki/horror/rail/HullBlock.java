package ru.slaviki.horror.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.api.Thin;

/** Невидимый блок корпуса вагона: задаёт столкновения, не даёт прокопать и передаёт ПКМ якорю вагона. */
public final class HullBlock extends Block implements Thin {
	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<HullShape> SHAPE = EnumProperty.create("shape", HullShape.class);

	public HullBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SHAPE, HullShape.SOLID));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, SHAPE);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 1.0f;
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(SHAPE).collision(state.getValue(FACING));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(SHAPE).outline(state.getValue(FACING));
	}

	/** Пол, полки и приборы телу не проход, а сквозь клетку с тонкой стенкой идут: куда из неё выйти, решает {@link Thin} */
	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return hollow(state);
	}

	@Override
	public boolean hollow(BlockState state) {
		return state.getValue(SHAPE).hollow();
	}

	@Override
	public boolean floor(BlockState state) {
		return state.getValue(SHAPE) == HullShape.FLOOR;
	}

	@Override
	public boolean wall(BlockState state, Direction side) {
		return state.getValue(SHAPE).wall(state.getValue(FACING), side);
	}

	@Override
	public boolean door(BlockState state, Direction side) {
		return state.getValue(SHAPE) == HullShape.DOOR_CLOSED && side == state.getValue(FACING);
	}

	@Override
	public void open(ServerLevel level, BlockPos pos, Entity who) {
		CarAnchorEntity anchor = Rail.findAnchor(level, pos);
		if (anchor == null) {
			return;
		}
		int[] at = CarKind.local(anchor.railPos(), anchor.facing(), pos);
		CarKind.Cell cell = anchor.kind().cellAt(at[0], at[1], at[2]);
		if (cell != null && cell.door() >= 0 && anchor.setDoorOpen(cell.door(), true)) {
			level.gameEvent(who, GameEvent.BLOCK_OPEN, pos);
		}
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player.isSpectator()) {
			return InteractionResult.PASS;
		}
		CarAnchorEntity anchor = Rail.findAnchor(level, pos);
		if (anchor == null) {
			return InteractionResult.PASS;
		}
		return anchor.interact(player, pos);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (level instanceof ServerLevel server && player.isCreative()) {
			CarAnchorEntity anchor = Rail.findAnchor(server, pos);
			if (anchor != null) {
				Rail.removeAnchor(server, anchor);
			}
		}
		return super.playerWillDestroy(level, pos, state, player);
	}
}
