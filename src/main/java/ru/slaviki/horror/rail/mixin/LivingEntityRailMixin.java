package ru.slaviki.horror.rail.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.rail.HullBlock;
import ru.slaviki.horror.rail.HullShape;
import ru.slaviki.horror.rail.RailInit;

/** Позволяет лазать по лестнице цистерны (HullShape.LADDER) без правки ванильного тега minecraft:climbable. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityRailMixin {
	@Inject(method = "onClimbable", at = @At("HEAD"), cancellable = true)
	private void slavikiRail$ladder(CallbackInfoReturnable<Boolean> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self.isSpectator()) {
			return;
		}
		BlockPos pos = self.blockPosition();
		BlockState state = self.level().getBlockState(pos);
		if (state.is(RailInit.HULL) && state.getValue(HullBlock.SHAPE) == HullShape.LADDER) {
			cir.setReturnValue(true);
		}
	}
}
