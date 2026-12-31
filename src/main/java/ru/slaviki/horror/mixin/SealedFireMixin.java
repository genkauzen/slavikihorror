package ru.slaviki.horror.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.world.Sealed;

/** Огонь в обсидиановой раме - просто огонь */
@Mixin(BaseFireBlock.class)
public class SealedFireMixin {
	@Inject(method = "inPortalDimension", at = @At("HEAD"), cancellable = true)
	private static void slaviki$never(Level level, CallbackInfoReturnable<Boolean> result) {
		result.setReturnValue(false);
	}

	@Inject(method = "onPlace", at = @At("HEAD"))
	private void slaviki$explain(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved, CallbackInfo info) {
		if (level instanceof ServerLevel server && !old.is(state.getBlock()) && PortalShape.findEmptyPortalShape(level, pos, Direction.Axis.X).isPresent()) {
			Sealed.tellNear(server, pos);
		}
	}
}
