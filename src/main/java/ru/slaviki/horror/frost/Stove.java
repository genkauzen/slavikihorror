package ru.slaviki.horror.frost;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class Stove extends HorizontalDirectionalBlock {
	static final BooleanProperty LIT = BlockStateProperties.LIT;
	private static final MapCodec<Stove> CODEC = simpleCodec(Stove::new);
	private static final VoxelShape SHAPE = Shapes.or(box(1, 0, 1, 15, 12, 15), box(6, 12, 6, 10, 16, 10));

	Stove(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(LIT, false));
	}

	@Override
	protected MapCodec<Stove> codec() { return CODEC; }

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, LIT);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		int ticks = AbstractFurnaceBlockEntity.getFuel().getOrDefault(stack.getItem(), 0);
		if (ticks <= 0 || state.getValue(LIT)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		if (!level.isClientSide) {
			var left = stack.getItem().getCraftingRemainingItem();
			stack.consume(1, player);
			if (left != null && !player.getAbilities().instabuild) {
				ItemStack rest = new ItemStack(left);
				if (stack.isEmpty()) player.setItemInHand(hand, rest);
				else if (!player.addItem(rest)) player.drop(rest, false);
			}
			level.setBlock(pos, state.setValue(LIT, true), UPDATE_ALL);
			level.scheduleTick(pos, this, ticks * 8);
			level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, .5f, .8f);
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.setBlock(pos, state.setValue(LIT, false), UPDATE_ALL);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (!state.getValue(LIT)) return;
		level.addParticle(ParticleTypes.SMOKE, pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, 0, .035, 0);
		if (random.nextInt(6) == 0) level.playLocalSound(pos, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, .45f, .85f, false);
	}
}
