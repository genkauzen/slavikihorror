package ru.slaviki.horror.fest;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Ёлка-набор: саженец растёт тремя щелчками, потом наряжается шарами. Крону рисует клиент. */
public class FirBlock extends BaseEntityBlock {
	public static final MapCodec<FirBlock> CODEC = simpleCodec(FirBlock::new);
	public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 3);
	private static final VoxelShape[] SHAPE = {Block.box(5, 0, 5, 11, 12, 11), Block.box(3, 0, 3, 13, 16, 13),
			Block.box(2, 0, 2, 14, 24, 14), Block.box(1, 0, 1, 15, 24, 15)};

	public FirBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(STAGE, 0));
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(STAGE);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new FirEntity(pos, state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE[state.getValue(STAGE)];
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		int color = java.util.Arrays.asList(FestInit.BAUBLE_ITEMS).indexOf(stack.getItem());
		if (color < 0) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (state.getValue(STAGE) == 0) {
			return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
		}
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof FirEntity fir && fir.hang(color, state.getValue(STAGE))) {
			stack.consume(1, player);
			level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .8f, .9f + color * .05f);
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.isClientSide) {
			return InteractionResult.SUCCESS;
		}
		int stage = state.getValue(STAGE);
		if (player.isShiftKeyDown()) {
			if (level.getBlockEntity(pos) instanceof FirEntity fir) {
				int color = fir.takeLast();
				if (color >= 0) {
					popResource(level, pos, new ItemStack(FestInit.BAUBLE_ITEMS[color]));
				}
			}
		} else if (stage < 3) {
			level.setBlockAndUpdate(pos, state.setValue(STAGE, stage + 1));
			level.playSound(null, pos, SoundEvents.AZALEA_LEAVES_PLACE, SoundSource.BLOCKS, 1, .7f + stage * .2f);
			((ServerLevel) level).sendParticles(ParticleTypes.SNOWFLAKE, pos.getX() + .5, pos.getY() + .6 + stage * .6, pos.getZ() + .5, 30, .5, .6, .5, .01);
		}
		return InteractionResult.CONSUME;
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
		if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof FirEntity fir) {
			popResource(level, pos, new ItemStack(FestInit.SAPLING));
			for (int color : fir.balls()) {
				popResource(level, pos, new ItemStack(FestInit.BAUBLE_ITEMS[color]));
			}
		}
		super.onRemove(state, level, pos, next, moved);
	}
}
