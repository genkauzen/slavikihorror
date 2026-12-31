package ru.slaviki.studio.mixin;

import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.studio.Studio;

import java.util.function.BooleanSupplier;

@Mixin(IntegratedServer.class)
public abstract class IntegratedServerMixin {
	@Inject(method = "tickServer", at = @At("HEAD"), cancellable = true)
	private void studio$sync(BooleanSupplier hasTime, CallbackInfo ci) {
		if (!Studio.serverMayTick()) {
			ci.cancel();
		}
	}
}
