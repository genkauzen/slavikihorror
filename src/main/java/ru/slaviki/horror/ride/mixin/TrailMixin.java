package ru.slaviki.horror.ride.mixin;

import java.util.ArrayDeque;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.ride.FuelTrail;
import ru.slaviki.horror.track.Tracks;

@Mixin(value = Tracks.class, remap = false)
abstract class TrailMixin implements FuelTrail {
	@Unique private final ArrayDeque<Spot> ride$fuel = new ArrayDeque<>();
	@Override public ArrayDeque<Spot> ride$spots() { return ride$fuel; }

	@Inject(method = "trail", at = @At("HEAD"), cancellable = true)
	private void ride$follow(Vec3 near, double radius, UUID who, long since, CallbackInfoReturnable<Vec3> result) {
		var it = ride$fuel.descendingIterator();
		while (it.hasNext()) {
			var spot = it.next();
			if (spot.time() <= since) break;
			if (spot.driver().equals(who) && spot.at().distanceToSqr(near) < radius * radius) {
				if (spot.at().distanceToSqr(near) > 1) result.setReturnValue(spot.at());
				break;
			}
		}
	}
}
