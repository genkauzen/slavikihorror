package ru.slaviki.horror.frost.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.frost.Frosts;
import ru.slaviki.horror.night.Frost;

@Mixin(value = Frost.class, remap = false)
abstract class GlassMixin {
	@Inject(method = "on", at = @At("HEAD"), cancellable = true)
	private static void frost$solid(BlockAndTintGetter level, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> result) {
		if (Frost.glass(state) && Frosts.frozen(level)) result.setReturnValue(true);
	}

	@Inject(method = "rim", at = @At("HEAD"), cancellable = true)
	private static void frost$rim(BlockAndTintGetter level, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> result) {
		if (Frosts.frozen(level)) result.setReturnValue(false);
	}
}
