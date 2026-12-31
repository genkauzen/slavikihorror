package ru.slaviki.studio.mixin;

import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import ru.slaviki.studio.Studio;

@Mixin(DeltaTracker.Timer.class)
public abstract class DeltaTimerMixin {
	@ModifyVariable(method = "advanceTime(JZ)I", at = @At("HEAD"), argsOnly = true)
	private long studio$time(long real) {
		return Studio.time(real);
	}
}
