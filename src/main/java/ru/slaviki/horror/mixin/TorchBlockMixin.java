package ru.slaviki.horror.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import ru.slaviki.horror.torch.UnlitTorch;

/** Факелы гаснут под дождём: стоявшие - в случайный момент, поставленные в дождь - через несколько секунд */
@Mixin(TorchBlock.class)
public abstract class TorchBlockMixin extends BaseTorchBlock {
	protected TorchBlockMixin(Properties properties) {
		super(properties);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		UnlitTorch.douse(state, level, pos);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		UnlitTorch.douse(state, level, pos);
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
		super.onPlace(state, level, pos, old, moved);
		if (!level.isClientSide && level.isRaining()) {
			level.scheduleTick(pos, this, 60 + level.random.nextInt(100));
		}
	}
}
