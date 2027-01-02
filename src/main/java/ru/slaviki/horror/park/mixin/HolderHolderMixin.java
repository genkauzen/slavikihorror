package ru.slaviki.horror.park.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.park.Steer;

@Mixin(targets = "net.minecraft.world.level.levelgen.DensityFunctions$HolderHolder")
abstract class HolderHolderMixin {
	@Shadow
	@Final
	private Holder<DensityFunction> function;

	@Inject(method = "mapAll", at = @At("HEAD"), cancellable = true)
	private void slaviki$steer(DensityFunction.Visitor visitor, CallbackInfoReturnable<DensityFunction> info) {
		if (!Steer.OVERWORLD.get()) {
			return;
		}
		var key = function.unwrapKey().map(k -> k.location()).orElse(null);
		for (Steer.Kind kind : Steer.Kind.values()) {
			if (key != null && key.getNamespace().equals("minecraft") && key.getPath().equals(kind.key)) {
				info.setReturnValue(visitor.apply(Steer.of(kind, function.value().mapAll(visitor))));
				return;
			}
		}
	}
}
