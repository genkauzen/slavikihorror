package ru.slaviki.horror.gear.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.client.CameraView;
import ru.slaviki.horror.gear.client.Fx;
import ru.slaviki.horror.gear.client.MonitorCapture;

@Mixin(GameRenderer.class)
public abstract class GearGameRendererMixin {
	@Shadow
	@Final
	private Camera mainCamera;

	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void slaviki$monitor(DeltaTracker delta, CallbackInfo ci) {
		MonitorCapture.beforeRenderLevel(delta);
	}

	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void slaviki$noHand(Camera camera, float partialTick, org.joml.Matrix4f modelView, CallbackInfo ci) {
		if (MonitorCapture.active()) {
			ci.cancel();
		}
	}

	@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V", shift = At.Shift.AFTER))
	private void slaviki$tape(DeltaTracker delta, CallbackInfo ci) {
		Fx.beforeHands(mainCamera, delta.getGameTimeDeltaPartialTick(true));
	}

	/** Мир и руки нарисованы, интерфейса ещё нет: здесь снимаем кадр и портим картинку */
	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V", shift = At.Shift.AFTER))
	private void slaviki$effects(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
		Fx.afterWorld(delta.getGameTimeDeltaTicks());
	}

	/** У камеры свой объектив, ползунок обзора на неё не влияет */
	@ModifyReturnValue(method = "getFov", at = @At("RETURN"))
	private double slaviki$lens(double fov, Camera camera, float partialTick, boolean useSetting) {
		return useSetting ? (CameraView.active() ? CameraView.fov() : MonitorCapture.active() ? TripodEntity.FOV : fov) : fov;
	}
}
