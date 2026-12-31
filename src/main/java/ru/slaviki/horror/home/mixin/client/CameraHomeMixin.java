package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.home.HomeNet;
import ru.slaviki.horror.home.client.HomeClient;

/** Позже drist-cam: крен лёжа в 75 градусов в его пределы не влезает */
@Mixin(value = Camera.class, priority = 1500)
public abstract class CameraHomeMixin {
	@Shadow
	@Final
	private Quaternionf rotation;

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "setup", at = @At("TAIL"))
	private void slavikiHome$camera(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick, CallbackInfo ci) {
		if (entity != Minecraft.getInstance().player) {
			return;
		}
		if (HomeClient.kind() == HomeNet.BED) {
			Vec3 eye = HomeClient.eye(HomeClient.place(entity.getUUID()), entity.getViewYRot(partialTick));
			setPosition(eye.x, eye.y, eye.z);
		} else if (HomeClient.scene()) {
			float lying = HomeClient.lying(HomeClient.progress(partialTick));
			setPosition(entity.getX(), entity.getY() + entity.getEyeHeight() + (.35 - entity.getEyeHeight()) * lying, entity.getZ());
			rotation.rotateZ((float) Math.toRadians(-HomeClient.roll() * lying));
		}
	}
}
