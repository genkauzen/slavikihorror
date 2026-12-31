package ru.slaviki.horror.gear.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.gear.client.CameraView;
import ru.slaviki.horror.gear.client.MonitorCapture;

/**
 * Камеру вырвали из штатива и несут: место, поворот и завал горизонта берутся на каждый кадр из той же сцены, что и рука, а не из маркера, который
 * двигается раз в тик. drist-cam-api здесь не помощник: чужую камеру-сущность он пропускает. Приоритет ниже обычного: съёмочная камера студии главнее.
 */
@Mixin(value = Camera.class, priority = 900)
public abstract class GearCameraMixin {
	@Shadow
	@Final
	private Quaternionf rotation;

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Shadow
	protected abstract void setPosition(Vec3 pos);

	@Inject(method = "setup", at = @At("TAIL"))
	private void slaviki$carried(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo ci) {
		if (MonitorCapture.active()) {
			CameraView.Shot shot = MonitorCapture.shot();
			if (shot != null) {
				setRotation(shot.yaw(), shot.pitch());
				setPosition(shot.at());
			}
			return;
		}
		CameraView.Shot shot = CameraView.shot(entity, partialTick);
		if (shot != null) {
			setRotation(shot.yaw(), shot.pitch());
			rotation.rotateZ((float) Math.toRadians(-shot.roll()));
			setPosition(shot.at());
		}
	}
}
