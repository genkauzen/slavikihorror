package ru.slaviki.horror.gear;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Вентилятор: сам не греет, а разносит тепло. Один держит чистым ближнее окно, у печки или обогревателя достаёт до дальних стен.
 * Разгоняется и стихает постепенно, сквозь стены не дует, в бурю слабее. Работает только от вышки.
 */
public class FanBlock extends BaseEntityBlock {
	private static final MapCodec<FanBlock> CODEC = simpleCodec(FanBlock::new);
	/** Куда дует */
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	/** Сила потока сейчас, 0 - стоит */
	public static final IntegerProperty POWER = IntegerProperty.create("power", 0, 4);
	private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 15, 13);
	/** На сколько блоков достаёт при каждой силе */
	private static final double[] REACH = {0, 2.6, 4, 5.6, 7.5};
	private static final int HIGH = 3, NEAR = 4;
	/** Голова поворачивается из стороны в сторону, поэтому поток широкий */
	private static final double WIDE = .5;

	public FanBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(PluggedEntity.ON, false).setValue(PluggedEntity.LIT, false).setValue(POWER, 0));
	}

	/** Достаёт ли до этой точки поток какого-нибудь вентилятора. Можно звать с любой стороны и из сборки чанков */
	public static boolean blows(BlockAndTintGetter level, BlockPos pos) {
		return Things.WIND.any(level, (at, fan) -> fan instanceof FanEntity entity && reaches(level, at, entity.getBlockState(), pos));
	}

	private static boolean reaches(BlockGetter level, BlockPos at, BlockState fan, BlockPos pos) {
		int x = pos.getX() - at.getX(), z = pos.getZ() - at.getZ(), y = pos.getY() - at.getY();
		double far = Math.sqrt(x * x + z * z);
		Direction way = fan.getValue(FACING);
		if (Math.abs(y) > HIGH || far > REACH[fan.getValue(POWER)] || far < .5 || (x * way.getStepX() + z * way.getStepZ()) / far < WIDE) {
			return false;
		}
		// стена между комнатами поток не пускает
		int steps = (int) Math.ceil(far * 2);
		var cell = new BlockPos.MutableBlockPos();
		for (int i = 1; i < steps; i++) {
			double t = i / (double) steps;
			cell.set(Math.floor(at.getX() + .5 + x * t), Math.floor(at.getY() + .5 + y * t), Math.floor(at.getZ() + .5 + z * t));
			if (!cell.equals(pos) && !cell.equals(at) && level.getBlockState(cell).canOcclude() && level.getBlockState(cell).isCollisionShapeFullBlock(level, cell)) {
				return false;
			}
		}
		return true;
	}

	/** Есть ли рядом тепло, которое можно разнести: обогреватель, печь, костёр, плита */
	static boolean heat(Level level, BlockPos pos) {
		if (HeaterBlock.warms(level, pos)) {
			return true;
		}
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-NEAR, -2, -NEAR), pos.offset(NEAR, 2, NEAR))) {
			BlockState state = level.getBlockState(at);
			boolean stove = state.getBlock() instanceof AbstractFurnaceBlock || state.is(BlockTags.CAMPFIRES) || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("stove");
			if (state.is(BlockTags.FIRE) || stove && state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)) {
				return true;
			}
		}
		return false;
	}

	@Override
	protected MapCodec<FanBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PluggedEntity.ON, PluggedEntity.LIT, POWER);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new FanEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return createTickerHelper(type, Things.FAN_ENTITY, level.isClientSide ? (world, pos, now, fan) -> fan.spin() : (world, pos, now, fan) -> fan.tick());
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof FanEntity fan) {
			boolean on = !state.getValue(PluggedEntity.ON);
			level.setBlock(pos, state.setValue(PluggedEntity.ON, on), Block.UPDATE_ALL);
			fan.refresh();
			level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .45f, on ? 1.25f : .9f);
			// сразу говорит, почему дует слабо: угадывать механику не нужно
			player.displayClientMessage(Component.translatable("message.slaviki_gear.fan."
					+ (!on ? "off" : !level.getBlockState(pos).getValue(PluggedEntity.LIT) ? "no_power" : heat(level, pos) ? "warm" : "cold")), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos from) {
		return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, side, neighbor, level, pos, from);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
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
