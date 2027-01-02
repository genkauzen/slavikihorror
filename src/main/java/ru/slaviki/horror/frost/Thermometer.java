package ru.slaviki.horror.frost;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class Thermometer extends HorizontalDirectionalBlock {
	private static final MapCodec<Thermometer> CODEC = simpleCodec(Thermometer::new);
	private static final IntegerProperty SCALE = IntegerProperty.create("scale", 0, 5);
	private static final VoxelShape NORTH = box(4, 0, 14, 12, 16, 16), SOUTH = box(4, 0, 0, 12, 16, 2),
			WEST = box(14, 0, 4, 16, 16, 12), EAST = box(0, 0, 4, 2, 16, 12);

	Thermometer(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<Thermometer> codec() { return CODEC; }

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, SCALE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction side = context.getClickedFace();
		return side.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, side) : null;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		Direction face = state.getValue(FACING);
		BlockPos wall = pos.relative(face.getOpposite());
		return level.getBlockState(wall).isFaceSturdy(level, wall, face);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos from) {
		return canSurvive(state, level, pos) ? state : Blocks.AIR.defaultBlockState();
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
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, 1);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		boolean warm = HeatSources.warm(level, pos, pos.getCenter());
		float temperature = Climate.now(level);
		int scale = warm ? 5 : temperature <= -25 ? 4 : temperature <= -20 ? 3 : temperature <= -12 ? 2 : temperature <= -5 ? 1 : 0;
		if (state.getValue(SCALE) != scale) level.setBlock(pos, state.setValue(SCALE, scale), UPDATE_CLIENTS);
		level.scheduleTick(pos, this, 100);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel server) {
			player.displayClientMessage(Component.translatable("frost.thermometer.reading", Math.round(Climate.now(server)),
					Component.translatable("frost.kind." + Climate.next(server).name().toLowerCase(java.util.Locale.ROOT)), Math.round(Climate.nextNight(server))), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
