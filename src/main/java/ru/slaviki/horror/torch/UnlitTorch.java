package ru.slaviki.horror.torch;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

/** Потухший факел на полу и на стене. Горящие остаются ванильными, поэтому миры и чужие моды не ломаются. */
public final class UnlitTorch {
	private UnlitTorch() {
	}

	public static class Standing extends TorchBlock {
		public Standing(Properties properties) {
			super(ParticleTypes.SMOKE, properties);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		}

		@Override
		protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
			return light(stack, state, level, pos, player, hand);
		}
	}

	public static class Wall extends WallTorchBlock {
		public Wall(Properties properties) {
			super(ParticleTypes.SMOKE, properties);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		}

		@Override
		protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
			return light(stack, state, level, pos, player, hand);
		}
	}

	private static ItemInteractionResult light(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
		boolean lighter = stack.is(Items.FLINT_AND_STEEL);
		if ((!lighter && !stack.is(Items.FIRE_CHARGE)) || !player.mayBuild()) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (!level.isClientSide) {
			level.setBlock(pos, Torches.lit(state), Block.UPDATE_ALL);
			level.playSound(null, pos, lighter ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1, .9f + level.random.nextFloat() * .2f);
			level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
			if (lighter) {
				stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
			} else {
				stack.consume(1, player);
			}
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	/** Дождь попал на горящий факел */
	public static void douse(BlockState state, ServerLevel level, BlockPos pos) {
		BlockState out = Torches.unlit(state);
		if (out == null || !level.isRainingAt(pos)) {
			return;
		}
		level.setBlock(pos, out, Block.UPDATE_ALL);
		level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .35f, 1.5f + level.random.nextFloat() * .4f);
		level.sendParticles(ParticleTypes.SMOKE, pos.getX() + .5, pos.getY() + .75, pos.getZ() + .5, 6, .06, .08, .06, .01);
		level.gameEvent(null, GameEvent.BLOCK_CHANGE, pos);
	}
}
