package ru.slaviki.horror.ride.mixin.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.client.atmos.Beam;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.ride.client.RideClient;
import ru.slaviki.horror.ride.client.RideRenderer;

@Mixin(value = Beam.class, remap = false)
abstract class BeamMixin {
	@Shadow @Final private static float[] AT;
	@Shadow @Final private static float[] TO;
	@Shadow private static int count() { throw new AssertionError(); }
	@Unique private static int ride$extra;

	@Inject(method = {"clear", "frame"}, at = @At("HEAD"))
	private static void ride$reset(CallbackInfo ci) {
		ride$extra = 0;
	}

	@Inject(method = "count", at = @At("RETURN"), cancellable = true)
	private static void ride$count(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(cir.getReturnValue() + ride$extra);
	}

	@Inject(method = "frame", at = @At("TAIL"))
	private static void ride$beam(ClientLevel world, Vec3 eye, float partial, CallbackInfo ci) {
		int i = count() * 4;
		for (Vehicle v : RideClient.tracked()) {
			if (i == AT.length) break;
			if (!v.lights() || v.level() != world || v.distanceToSqr(eye) > 90 * 90) continue;
			Vec3 at = RideRenderer.lens(v, partial).subtract(eye);
			Vec3 to = Vec3.directionFromRotation((float)Math.toDegrees(v.pitch) + 2.5f, v.getViewYRot(partial));
			AT[i] = (float)at.x;
			AT[i + 1] = (float)at.y;
			AT[i + 2] = (float)at.z;
			AT[i + 3] = 3.6f;
			TO[i] = (float)to.x;
			TO[i + 1] = (float)to.y;
			TO[i + 2] = (float)to.z;
			TO[i + 3] = -1.7f;
			ride$extra++;
			i += 4;
		}
	}
}
