package ru.slaviki.horror.fest;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/** Надувной снеговик: светится изнутри, ПКМ - пожамкать. */
public class BlowupBlock extends FigureBlock {
	public BlowupBlock(Properties properties) {
		super(properties, Block.box(1, 0, 1, 15, 24, 15));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return simpleCodec(BlowupBlock::new);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide) {
			level.playSound(null, pos, SoundEvents.WOOL_HIT, SoundSource.BLOCKS, 1, .6f + level.random.nextFloat() * .3f);
			((ServerLevel) level).sendParticles(ParticleTypes.SNOWFLAKE, pos.getX() + .5, pos.getY() + 1.2, pos.getZ() + .5, 12, .3, .4, .3, .02);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
