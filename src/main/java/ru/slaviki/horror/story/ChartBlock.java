package ru.slaviki.horror.story;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Карта участка на стене: ПКМ - рассмотреть поближе */
public class ChartBlock extends PropBlock {
	public ChartBlock(Properties properties) {
		super(properties, true);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return simpleCodec(ChartBlock::new);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer reader) {
			ParkMap.open(reader, pos);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
