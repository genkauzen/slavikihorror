package ru.slaviki.horror.story.yule;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Мешок у двери. Кто сколько взял, помнит {@link Knocks}. В руки его не взять, утром его уже нет. */
public class SackBlock extends Block {
	public static final MapCodec<SackBlock> CODEC = simpleCodec(SackBlock::new);
	public static final int MOST = 9;
	public static final IntegerProperty GIFTS = IntegerProperty.create("gifts", 0, MOST);
	private static final VoxelShape FULL = Block.box(2, 0, 2, 14, 15, 14), HALF = Block.box(2, 0, 2, 14, 10, 14), FLAT = Block.box(2, 0, 2, 14, 5, 14);

	public SackBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(GIFTS, 0));
	}

	@Override
	protected MapCodec<SackBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(GIFTS);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		int gifts = state.getValue(GIFTS);
		return gifts > 2 ? FULL : gifts > 0 ? HALF : FLAT;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return Block.canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level any, BlockPos pos, Player player, BlockHitResult hit) {
		if (any instanceof ServerLevel level && player instanceof ServerPlayer who) {
			Feast.of(level.getServer()).knocks.take(level, pos, state, who);
		}
		return InteractionResult.sidedSuccess(any.isClientSide);
	}

	/** Порвать полный мешок - то же, что взять чужое */
	@Override
	public BlockState playerWillDestroy(Level any, BlockPos pos, BlockState state, Player player) {
		if (any instanceof ServerLevel level && player instanceof ServerPlayer who && !who.isCreative() && state.getValue(GIFTS) > 0) {
			Feast.of(level.getServer()).knocks.wrong(level, pos, who);
		}
		return super.playerWillDestroy(any, pos, state, player);
	}
}
