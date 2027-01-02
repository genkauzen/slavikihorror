package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Человеческая фигура под снегом, два блока: голова и ноги. Разгребли рукой, лопатой или отвалом - под снегом тулуп */
public final class DriftBlock extends Block {
	/** Куда лежит головой */
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<BedPart> PART = BlockStateProperties.BED_PART;
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 6, 15);

	DriftBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, BedPart.HEAD));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PART);
	}

	/** Может ли здесь лечь: обе клетки свободны и на одной высоте */
	static boolean room(ServerLevel level, BlockPos head, Direction facing) {
		for (BlockPos pos : new BlockPos[]{head, head.relative(facing.getOpposite())}) {
			BlockState now = level.getBlockState(pos);
			if (!now.isAir() && !now.is(Blocks.SNOW) || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
				return false;
			}
		}
		return true;
	}

	static void lay(ServerLevel level, BlockPos head, Direction facing) {
		BlockState state = Props.SNOW_FIGURE.defaultBlockState().setValue(FACING, facing);
		level.setBlock(head, state, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
		level.setBlock(head.relative(facing.getOpposite()), state.setValue(PART, BedPart.FOOT), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
	}

	private static BlockPos head(BlockState state, BlockPos pos) {
		return state.getValue(PART) == BedPart.HEAD ? pos : pos.relative(state.getValue(FACING));
	}

	private static void remove(ServerLevel level, BlockPos head, Direction facing) {
		for (BlockPos pos : new BlockPos[]{head, head.relative(facing.getOpposite())}) {
			if (level.getBlockState(pos).is(Props.SNOW_FIGURE)) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
			}
		}
	}

	/** Убрать без следа, пока никто не видел */
	static void melt(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.is(Props.SNOW_FIGURE)) {
			BlockPos head = head(state, pos), foot = head.relative(state.getValue(FACING).getOpposite());
			remove(level, head, state.getValue(FACING));
			for (BlockPos one : new BlockPos[]{head, foot}) {
				if (level.getBlockState(one).isAir() && Blocks.SNOW.defaultBlockState().canSurvive(level, one)) {
					level.setBlock(one, Blocks.SNOW.defaultBlockState(), UPDATE_CLIENTS);
				}
			}
		}
	}

	/** Разгребли. who - кто, null - отвал */
	static void dig(ServerLevel level, BlockPos pos, Player who) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(Props.SNOW_FIGURE)) {
			return;
		}
		BlockPos head = head(state, pos);
		Vec3 middle = Vec3.atBottomCenterOf(head).add(Vec3.atBottomCenterOf(head.relative(state.getValue(FACING).getOpposite()))).scale(.5);
		remove(level, head, state.getValue(FACING));
		level.sendParticles(ParticleTypes.ITEM_SNOWBALL, middle.x, middle.y + .3, middle.z, 40, .6, .2, .6, .05);
		level.playSound(null, pos, SoundEvents.SNOW_BREAK, SoundSource.BLOCKS, 1, .7f);
		popResource(level, head, new ItemStack(Props.SHEEPSKIN));
		Roadbook book = Roadbook.of(level);
		if (head.equals(book.drift)) {
			book.drift = null;
			book.setDirty();
		}
		DriftAct.dug(level, head);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel server) {
			dig(server, pos, player);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (level instanceof ServerLevel server) {
			dig(server, pos, player);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
		Direction pair = state.getValue(PART) == BedPart.HEAD ? state.getValue(FACING).getOpposite() : state.getValue(FACING);
		return direction == pair && !other.is(this) || !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
	}
}
