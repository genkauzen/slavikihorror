package ru.slaviki.horror.mixin.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.client.DarkNight;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
	@Inject(method = {"getSkyColor", "getCloudColor"}, at = @At("RETURN"), cancellable = true)
	private void slaviki$night(CallbackInfoReturnable<Vec3> cir) {
		cir.setReturnValue(DarkNight.dim((ClientLevel) (Object) this, cir.getReturnValue()));
	}
}
