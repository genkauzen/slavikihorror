package ru.slaviki.horror.ride.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.intruder.Wheels;
import ru.slaviki.horror.ride.Vehicle;

@Mixin(value = Wheels.class, remap = false)
abstract class WheelsMixin {
	@Inject(method = "drives", at = @At("HEAD"), cancellable = true)
	private static void ride$driver(ServerPlayer player, CallbackInfoReturnable<Boolean> result) {
		if (player.getVehicle() instanceof Vehicle v) result.setReturnValue(v.getControllingPassenger() == player);
	}
}
