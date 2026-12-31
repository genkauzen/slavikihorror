package ru.drist.cam.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.drist.cam.impl.CameraMixer;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void dristcam$fov(Camera camera, float partialTick, boolean useSetting, CallbackInfoReturnable<Double> cir) {
		float fov = CameraMixer.current().fov;
		if (useSetting && fov != 0) {   // руку от первого лица не трогаем
			cir.setReturnValue(Math.clamp(cir.getReturnValue() + fov, 5, 160));
		}
	}
}
