package ru.slaviki.studio.mixin;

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
import ru.slaviki.studio.Studio;

@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	@Final
	private Quaternionf rotation;

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Shadow
	protected abstract void setPosition(Vec3 pos);

	@Inject(method = "setup", at = @At("TAIL"))
	private void studio$setup(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo ci) {
		Studio.Cam cam = Studio.current(partialTick);
		if (cam == null) {
			return;
		}
		Vec3 look = cam.target().subtract(cam.eye());
		setRotation((float) Math.toDegrees(Math.atan2(-look.x, look.z)),
				(float) Math.toDegrees(-Math.atan2(look.y, look.horizontalDistance())));
		rotation.rotateZ((float) Math.toRadians(cam.roll()));
		setPosition(cam.eye());
	}
}
