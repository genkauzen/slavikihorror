package ru.slaviki.horror.story.yule;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.story.StoryInit;

/**
 * Гирлянда: висит на стене или под свесом. Для сети вышки это лампа, поэтому горит от генератора, гаснет и дрожит вместе со всеми.
 * Вдали от генератора её включают рукой.
 */
public class GarlandBlock extends CopperBulbBlock {
	public static final MapCodec<GarlandBlock> CODEC = simpleCodec(GarlandBlock::new);
	/** От стены */
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	private static final VoxelShape[] SHAPE = {Block.box(0, 7, 0, 16, 15, 2), Block.box(14, 7, 0, 16, 15, 16), Block.box(0, 7, 14, 16, 15, 16), Block.box(0, 7, 0, 2, 15, 16)};

	public GarlandBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
	}

	@Override
	public MapCodec<? extends CopperBulbBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(FACING);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE[state.getValue(FACING).get2DDataValue()];
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction face = context.getClickedFace();
		BlockState state = defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite());
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		Direction out = state.getValue(FACING);
		BlockPos wall = pos.relative(out.getOpposite()), over = pos.above();
		return level.getBlockState(wall).isFaceSturdy(level, wall, out) || level.getBlockState(over).isFaceSturdy(level, over, Direction.DOWN, SupportType.CENTER);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide) {
			boolean on = !state.getValue(LIT);
			ru.slaviki.horror.story.Towers.of((net.minecraft.server.level.ServerLevel) level).string(string(level, pos, on, 64), on);
			level.playSound(null, pos, StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, .4f, 1.5f);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	/** Вся нитка переключается сразу, а не по блоку */
	private static java.util.List<BlockPos> string(Level level, BlockPos from, boolean on, int left) {
		var done = new java.util.ArrayList<BlockPos>();
		var queue = new java.util.ArrayDeque<BlockPos>();
		queue.add(from);
		while (!queue.isEmpty() && left > 0) {
			BlockPos pos = queue.poll();
			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof GarlandBlock) || state.getValue(LIT) == on) {
				continue;
			}
			left--;
			done.add(pos);
			level.setBlock(pos, state.setValue(LIT, on), 3);
			for (BlockPos next : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
				queue.add(next.immutable());
			}
		}
		return done;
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
