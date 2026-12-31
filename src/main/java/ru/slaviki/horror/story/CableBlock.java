package ru.slaviki.horror.story;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Провод: лежит на полу, стене или потолке и сам тянется к соседним проводам и приборам, огибая углы.
 * Только украшение: ток от него не зависит. WALL - на чём лежит, четыре луча идут вдоль этой поверхности.
 */
public class CableBlock extends Block {
	/** FLAT - до края клетки, CLIMB - до края и дальше по соседней поверхности внутреннего угла */
	public enum Arm implements StringRepresentable {
		NONE, FLAT, CLIMB;

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public static final MapCodec<CableBlock> CODEC = simpleCodec(CableBlock::new);
	public static final DirectionProperty WALL = DirectionProperty.create("wall");
	private static final List<EnumProperty<Arm>> ARMS = List.of(arm("a"), arm("b"), arm("c"), arm("d"));

	private static EnumProperty<Arm> arm(String name) {
		return EnumProperty.create(name, Arm.class);
	}

	public CableBlock(Properties properties) {
		super(properties);
		BlockState state = stateDefinition.any().setValue(WALL, Direction.DOWN);
		for (EnumProperty<Arm> arm : ARMS) {
			state = state.setValue(arm, Arm.NONE);
		}
		registerDefaultState(state);
	}

	@Override
	protected MapCodec<CableBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(WALL);
		ARMS.forEach(builder::add);
	}

	/** Куда смотрят лучи a, b, c, d. Тот же порядок в blender/story_art.py. */
	private static Direction[] ways(Direction wall) {
		return switch (wall.getAxis()) {
			case Y -> new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
			case X -> new Direction[]{Direction.UP, Direction.NORTH, Direction.DOWN, Direction.SOUTH};
			case Z -> new Direction[]{Direction.UP, Direction.EAST, Direction.DOWN, Direction.WEST};
		};
	}

	/** Провод с лучами по соседям. look отдаёт блок в точке: из мира или из чертежа. */
	public static BlockState shape(BlockState state, BlockPos pos, Function<BlockPos, BlockState> look) {
		Direction wall = state.getValue(WALL);
		Direction[] ways = ways(wall);
		for (int i = 0; i < 4; i++) {
			state = state.setValue(ARMS.get(i), arm(wall, ways[i], pos, look));
		}
		return state;
	}

	private static Arm arm(Direction wall, Direction way, BlockPos pos, Function<BlockPos, BlockState> look) {
		BlockPos next = pos.relative(way), over = pos.relative(wall.getOpposite());
		BlockState side = look.apply(next);
		if (lies(side, wall) || lies(side, way) || device(side) || look.apply(next.relative(wall)).getBlock() instanceof CopperBulbBlock) {
			return Arm.FLAT;
		}
		// насквозь: балка или настил толщиной до двух блоков, а за ними провод идёт дальше
		if (!side.isAir() && (look.apply(next.relative(way)).getBlock() instanceof CableBlock
				|| look.apply(next.relative(way, 2)).getBlock() instanceof CableBlock)) {
			return Arm.FLAT;
		}
		// внешний угол и ступенька вниз
		BlockState corner = look.apply(next.relative(wall));
		if (lies(corner, way.getOpposite()) || lies(corner, wall)) {
			return Arm.FLAT;
		}
		// внутренний угол: провод или прибор над этой клеткой висит на стене впереди; ступенька вверх
		BlockState above = look.apply(over);
		if (lies(above, way) || above.getBlock() instanceof WallDeviceBlock && above.getValue(DeviceBlock.FACING) == way.getOpposite()
				|| lies(look.apply(over.relative(way)), wall)) {
			return Arm.CLIMB;
		}
		return Arm.NONE;
	}

	private static boolean lies(BlockState state, Direction wall) {
		return state.getBlock() instanceof CableBlock && state.getValue(WALL) == wall;
	}

	private static boolean device(BlockState state) {
		return state.getBlock() instanceof DeviceBlock || state.getBlock() instanceof CopperBulbBlock;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return switch (state.getValue(WALL)) {
			case DOWN -> Block.box(4, 0, 4, 12, 2, 12);
			case UP -> Block.box(4, 14, 4, 12, 16, 12);
			case NORTH -> Block.box(4, 4, 0, 12, 12, 2);
			case SOUTH -> Block.box(4, 4, 14, 12, 12, 16);
			case WEST -> Block.box(0, 4, 4, 2, 12, 12);
			case EAST -> Block.box(14, 4, 4, 16, 12, 12);
		};
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(WALL, context.getClickedFace().getOpposite());
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? shape(state, context.getClickedPos(), context.getLevel()::getBlockState) : null;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		Direction wall = state.getValue(WALL);
		BlockPos on = pos.relative(wall);
		return level.getBlockState(on).isFaceSturdy(level, on, wall.getOpposite(), SupportType.CENTER);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return from == state.getValue(WALL) && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : shape(state, pos, level::getBlockState);
	}

	/** Соседи за углом сами об изменении не узнают */
	private static void corners(Level level, BlockPos pos) {
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
			BlockState state = level.getBlockState(at);
			if (at.distManhattan(pos) == 2 && state.getBlock() instanceof CableBlock) {
				level.setBlock(at, shape(state, at, level::getBlockState), 2);
			}
		}
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!level.isClientSide && !old.is(this)) {
			corners(level, pos);
		}
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
		if (!level.isClientSide && !next.is(this)) {
			corners(level, pos);
		}
		super.onRemove(state, level, pos, next, moved);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return turn(state, rotation::rotate);
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return turn(state, mirror::mirror);
	}

	private BlockState turn(BlockState state, Function<Direction, Direction> how) {
		Direction wall = state.getValue(WALL);
		BlockState turned = defaultBlockState().setValue(WALL, how.apply(wall));
		Direction[] from = ways(wall), to = ways(how.apply(wall));
		for (int i = 0; i < 4; i++) {
			for (int k = 0; k < 4; k++) {
				if (to[k] == how.apply(from[i])) {
					turned = turned.setValue(ARMS.get(k), state.getValue(ARMS.get(i)));
				}
			}
		}
		return turned;
	}
}
