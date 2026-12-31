package ru.slaviki.horror.story;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Ламповый прибор с круглым экраном и бумажной лентой: окно в сеть вышек */
public class TerminalBlock extends DeviceBlock {
	public static final MapCodec<TerminalBlock> CODEC = simpleCodec(TerminalBlock::new);

	public TerminalBlock(Properties properties) {
		super(properties, Block.box(0, 0, 1, 16, 16, 16), Block.box(0, 0, 0, 16, 16, 16));
	}

	@Override
	protected MapCodec<TerminalBlock> codec() {
		return CODEC;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server) {
			Terminal.open(server, pos);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
