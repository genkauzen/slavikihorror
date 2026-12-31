package ru.drist.cam.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.drist.cam.api.CameraPose;
import ru.drist.cam.impl.CameraMixer;

@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	private float xRot;
	@Shadow
	private float yRot;
	@Shadow
	@Final
	private Quaternionf rotation;

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Shadow
	protected abstract void move(float forward, float up, float left);

	@Inject(method = "setup", at = @At("TAIL"))
	private void dristcam$setup(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo ci) {
		var player = Minecraft.getInstance().player;
		if (entity != player || player == null || player.isSleeping()) {
			CameraMixer.current().clear();
			return;
		}
		CameraPose pose = CameraMixer.update(player, partialTick, !detached);
		setRotation(yRot + pose.yaw, xRot + pose.pitch);
		move(pose.forward, pose.up, pose.left);
		rotation.rotateZ((float) Math.toRadians(-pose.roll));
	}
}
