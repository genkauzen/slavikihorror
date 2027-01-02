package ru.slaviki.horror.home;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Шкаф 2 в ширину, 1 в глубину, 2 в высоту, внутрь заходят ногами. FACING - куда смотрят дверцы, X - вдоль фасада в сторону
 * facing.getClockWise(), Y - вверх. Управляющий блок - x=0, y=0, только у него блок-сущность.
 * SHUT - прикрыта ли дверца этой колонки, от неё зависят стенка и взгляд.
 */
public class WardrobeBlock extends HorizontalDirectionalBlock implements EntityBlock {
	public static final IntegerProperty X = IntegerProperty.create("x", 0, 1);
	public static final IntegerProperty Y = IntegerProperty.create("y", 0, 1);
	public static final BooleanProperty SHUT = BooleanProperty.create("shut");
	public static final MapCodec<WardrobeBlock> CODEC = simpleCodec(WardrobeBlock::new);

	public WardrobeBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(X, 0).setValue(Y, 0)
				.setValue(SHUT, true));
	}

	@Override
	protected MapCodec<WardrobeBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, X, Y, SHUT);
	}

	/** Блок шкафа по его месту относительно управляющего */
	public static BlockPos part(BlockPos controller, Direction facing, int x, int y) {
		return controller.relative(facing.getClockWise(), x).above(y);
	}

	/** Управляющий блок шкафа, которому принадлежит этот */
	public static BlockPos controller(BlockPos pos, BlockState state) {
		return pos.relative(state.getValue(FACING).getClockWise(), -state.getValue(X)).below(state.getValue(Y));
	}

	public BlockState partState(Direction facing, int x, int y) {
		return defaultBlockState().setValue(FACING, facing).setValue(X, x).setValue(Y, y);
	}

	/** Куб шкафа в пикселях (32x32x16, фасад на z=0), обрезанный этой клеткой */
	private static VoxelShape cut(BlockState state, double x1, double y1, double z1, double x2, double y2, double z2) {
		int ox = state.getValue(X) * 16;
		int oy = state.getValue(Y) * 16;
		double ax = Math.max(0, x1 - ox);
		double ay = Math.max(0, y1 - oy);
		double bx = Math.min(16, x2 - ox);
		double by = Math.min(16, y2 - oy);
		return ax < bx && ay < by ? Shapes3.box(state.getValue(FACING), ax, ay, z1, bx, by, z2) : Shapes.empty();
	}

	/** Не полный куб, но и не проход: без этого дорога Intruder шла сквозь него */
	@Override
	protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) {
		return false;
	}

	/** Форма зависит только от состояния: 4 стороны x 2 колонки x 2 этажа x прикрыта, считается один раз */
	private static final VoxelShape[] SHAPES = new VoxelShape[32];
	private static final VoxelShape[] OUTLINES = new VoxelShape[32];

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		// Полка и штанга доступны прицелу, но не мешают встать внутри.
		int key = key(state);
		if (OUTLINES[key] == null) {
			OUTLINES[key] = Shapes.or(getCollisionShape(state, level, pos, context),
					cut(state, 2, 26, 2, 30, 27, 15), cut(state, 2, 23, 9, 30, 24, 10));
		}
		return OUTLINES[key];
	}

	private static int key(BlockState state) {
		return state.getValue(FACING).get2DDataValue() << 3 | state.getValue(X) << 2 | state.getValue(Y) << 1 | (state.getValue(SHUT) ? 1 : 0);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		int key = key(state);
		VoxelShape shape = SHAPES[key];
		if (shape == null) {
			shape = build(state);
			SHAPES[key] = shape;
		}
		return shape;
	}

	private static VoxelShape build(BlockState state) {
		VoxelShape shape = Shapes.or(
				cut(state, 0, 0, 0, 32, WardrobeSpace.FLOOR, 16),
				cut(state, 0, 0, 0, 2, 32, 16),
				cut(state, 30, 0, 0, 32, 32, 16),
				cut(state, 2, 0, 15, 30, 32, 16),
				cut(state, 0, WardrobeSpace.CEILING, 0, 32, 32, 16));
		if (state.getValue(SHUT)) {
			shape = Shapes.or(shape, cut(state, 2, WardrobeSpace.FLOOR, 0, 30, WardrobeSpace.CEILING, 1));
		}
		return shape;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Level level = context.getLevel();
		Direction facing = context.getHorizontalDirection().getOpposite();
		BlockPos clicked = context.getClickedPos();
		// нажатая клетка - левая, а если там тесно - правая
		for (int x = 0; x < 2; x++) {
			BlockPos base = part(clicked, facing, -x, 0);
			if (fits(context, base, facing)) {
				return partState(facing, x, 0);
			}
		}
		return null;
	}

	private boolean fits(BlockPlaceContext context, BlockPos base, Direction facing) {
		Level level = context.getLevel();
		if (base.getY() + 1 >= level.getMaxBuildHeight()) {
			return false;
		}
		for (int x = 0; x < 2; x++) {
			for (int y = 0; y < 2; y++) {
				BlockPos pos = part(base, facing, x, y);
				if (!level.getBlockState(pos).canBeReplaced(context) || !level.getWorldBorder().isWithinBounds(pos)) {
					return false;
				}
			}
		}
		return true;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		Direction facing = state.getValue(FACING);
		BlockPos base = controller(pos, state);
		for (int x = 0; x < 2; x++) {
			for (int y = 0; y < 2; y++) {
				BlockPos at = part(base, facing, x, y);
				if (!at.equals(pos)) {
					level.setBlock(at, partState(facing, x, y), 3);
				}
			}
		}
		if (level.getBlockEntity(base) instanceof WardrobeEntity wardrobe) wardrobe.placed();
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
		if (!level.isClientSide && !next.is(this) && level.getBlockEntity(pos) instanceof WardrobeEntity wardrobe) wardrobe.drop();
		super.onRemove(state, level, pos, next, moving);
	}

	/** Не хватает соседней части - не живёт и эта */
	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
		Direction facing = state.getValue(FACING);
		int x = state.getValue(X) + (direction == facing.getClockWise() ? 1 : direction == facing.getCounterClockWise() ? -1 : 0);
		int y = state.getValue(Y) + direction.getStepY();
		boolean along = direction.getAxis().isVertical() || direction.getAxis() == facing.getClockWise().getAxis();
		if (!along || x < 0 || x > 1 || y < 0 || y > 1) {
			return state;
		}
		boolean whole = other.is(this) && other.getValue(FACING) == facing && other.getValue(X) == x && other.getValue(Y) == y;
		return whole ? state : Blocks.AIR.defaultBlockState();
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		// в творческом предмет не должен выпасть из управляющего блока, когда ломают любой другой
		BlockPos base = controller(pos, state);
		if (!level.isClientSide && player.isCreative() && !base.equals(pos) && level.getBlockState(base).is(this)) {
			level.setBlock(base, Blocks.AIR.defaultBlockState(), 35);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return state.getValue(X) == 0 && state.getValue(Y) == 0 ? new WardrobeEntity(pos, state) : null;
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (type != HomeInit.WARDROBE_ENTITY) {
			return null;
		}
		return (world, pos, s, entity) -> ((WardrobeEntity) entity).tick();
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		if (mirror == Mirror.NONE) {
			return state;
		}
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(X, 1 - state.getValue(X));
	}
}
