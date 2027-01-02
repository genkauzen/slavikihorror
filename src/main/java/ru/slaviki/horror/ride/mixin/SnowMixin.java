package ru.slaviki.horror.ride.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.ride.Vehicle;

@Mixin(PowderSnowBlock.class)
abstract class SnowMixin {
	@Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
	private static void ride$skis(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof Vehicle) cir.setReturnValue(true);
	}
}
