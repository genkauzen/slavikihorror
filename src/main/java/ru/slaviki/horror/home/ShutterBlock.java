package ru.slaviki.horror.home;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.api.Noise;

/**
 * Ставни: тонкий щит у дальней стороны клетки. FACING - куда смотрит лицо, окно за спиной.
 * Соседние по высоте и в ряд - одно окно: открываются вместе, открытые створки уходят только наружу от окна (LEAF).
 */
public class ShutterBlock extends HorizontalDirectionalBlock {
	public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	public static final EnumProperty<Leaf> LEAF = EnumProperty.create("leaf", Leaf.class);
	public static final MapCodec<ShutterBlock> CODEC = simpleCodec(ShutterBlock::new);

	/** Куда уходит открытая створка: LOW - против часовой стрелки от FACING, HIGH - по часовой, NONE - середина широкого окна */
	public enum Leaf implements StringRepresentable {
		BOTH, LOW, HIGH, NONE;

		/** low, high - есть ли с этой стороны ставня того же окна */
		public static Leaf of(boolean low, boolean high) {
			return low ? high ? NONE : HIGH : high ? LOW : BOTH;
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public ShutterBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false).setValue(POWERED, false).setValue(LEAF, Leaf.BOTH));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, OPEN, POWERED, LEAF);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		Direction facing = state.getValue(FACING);
		if (!state.getValue(OPEN)) {
			return Shapes3.box(facing, 0, 0, 14, 16, 16, 16);
		}
		// открытые: узкие полоски там, где петли, за них и закрывают
		VoxelShape low = Shapes3.box(facing, 0, 0, 14, 2, 16, 16);
		VoxelShape high = Shapes3.box(facing, 14, 0, 14, 16, 16, 16);
		return switch (state.getValue(LEAF)) {
			case BOTH -> Shapes.or(low, high);
			case LOW -> low;
			case HIGH -> high;
			case NONE -> Shapes3.box(facing, 0, 0, 14, 16, 1, 16);
		};
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(OPEN) ? Shapes.empty() : getShape(state, level, pos, context);
	}

	/** Опоры у ставни нет: иначе стекло и заборы тянутся к закрытой створке, как к стене, и окно становится буквой Т */
	@Override
	protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		boolean powered = context.getLevel().hasNeighborSignal(context.getClickedPos());
		Direction facing = context.getHorizontalDirection().getOpposite();
		return joined(defaultBlockState().setValue(FACING, facing).setValue(OPEN, powered).setValue(POWERED, powered),
				context.getLevel(), context.getClickedPos());
	}

	private static BlockState joined(BlockState state, LevelReader level, BlockPos pos) {
		Direction facing = state.getValue(FACING);
		return state.setValue(LEAF, Leaf.of(part(level.getBlockState(pos.relative(facing.getCounterClockWise())), facing),
				part(level.getBlockState(pos.relative(facing.getClockWise())), facing)));
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos from) {
		return joined(state, level, pos);
	}

	/** Всё окно: ставни с той же стороной выше, ниже и в ряд */
	public static List<BlockPos> window(Level level, BlockPos pos) {
		Direction facing = level.getBlockState(pos).getValue(FACING);
		List<BlockPos> all = new ArrayList<>();
		all.add(pos.immutable());
		for (int i = 0; i < all.size() && all.size() < 32; i++) {
			for (Direction dir : new Direction[]{Direction.UP, Direction.DOWN, facing.getClockWise(), facing.getCounterClockWise()}) {
				BlockPos next = all.get(i).relative(dir);
				if (!all.contains(next) && part(level.getBlockState(next), facing)) {
					all.add(next);
				}
			}
		}
		return all;
	}

	private static boolean part(BlockState state, Direction facing) {
		return state.getBlock() instanceof ShutterBlock && state.getValue(FACING) == facing;
	}

	private static void set(Level level, List<BlockPos> window, boolean open, boolean powered, Player player) {
		for (BlockPos at : window) {
			level.setBlock(at, level.getBlockState(at).setValue(OPEN, open).setValue(POWERED, powered), 2);
		}
		BlockPos pos = window.getFirst();
		Wood wood = HomeInit.woodOf(level.getBlockState(pos).getBlock());
		level.playSound(null, pos, open ? wood.set.trapdoorOpen() : wood.set.trapdoorClose(), SoundSource.BLOCKS, .8f, .85f);
		level.gameEvent(player, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
	}

	/** Захлопнуть окно снаружи: этим пользуется Intruder. pos - любая створка. false - ставень нет или уже закрыты */
	public static boolean slam(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof ShutterBlock) || !state.getValue(OPEN)) {
			return false;
		}
		set(level, window(level, pos), false, state.getValue(POWERED), null);
		return true;
	}

	/** Открыть или закрыть окно рукой: скрип, который слышно */
	private static void swing(Level level, BlockPos pos, Player player) {
		set(level, window(level, pos), !level.getBlockState(pos).getValue(OPEN), level.getBlockState(pos).getValue(POWERED), player);
		level.playSound(null, pos, HomeInit.CREAK, SoundSource.BLOCKS, .35f, 1.1f + level.random.nextFloat() * .2f);
		Noise.make((ServerLevel) level, Vec3.atCenterOf(pos), player, 8);
	}

	/**
	 * ПКМ по стеклу изнутри: ставни снаружи рукой не достать. С Shift не мешает ставить блоки.
	 * Клиент отвечает SUCCESS, чтобы нажатие ушло на сервер.
	 */
	static InteractionResult throughGlass(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		BlockPos glass = hit.getBlockPos();
		Block block = level.getBlockState(glass).getBlock();
		if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || player.isSecondaryUseActive()
				|| !(block == Blocks.GLASS_PANE || block instanceof StainedGlassPaneBlock)) {
			return InteractionResult.PASS;
		}
		for (Direction out : Direction.Plane.HORIZONTAL) {
			// человек по эту сторону стекла, ставня по ту
			Vec3 to = player.position().subtract(Vec3.atCenterOf(glass));
			if (to.x * out.getStepX() + to.z * out.getStepZ() < 0 && part(level.getBlockState(glass.relative(out)), out)) {
				if (!level.isClientSide) {
					swing(level, glass.relative(out), player);
				}
				return InteractionResult.sidedSuccess(level.isClientSide);
			}
		}
		return InteractionResult.PASS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide) {
			swing(level, pos, player);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
		if (level.isClientSide) {
			return;
		}
		List<BlockPos> window = window(level, pos);
		boolean powered = window.stream().anyMatch(level::hasNeighborSignal);
		if (powered != state.getValue(POWERED)) {
			set(level, window, powered, powered, null);
		}
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		BlockState turned = state.rotate(mirror.getRotation(state.getValue(FACING)));
		Leaf leaf = state.getValue(LEAF);
		return mirror == Mirror.NONE ? turned : turned.setValue(LEAF, leaf == Leaf.LOW ? Leaf.HIGH : leaf == Leaf.HIGH ? Leaf.LOW : leaf);
	}
}
