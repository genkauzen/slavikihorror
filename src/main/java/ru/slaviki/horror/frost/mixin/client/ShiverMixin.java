package ru.slaviki.horror.frost.mixin.client;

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
import ru.slaviki.horror.frost.client.FrostClient;

@Mixin(Camera.class)
abstract class ShiverMixin {
	@Shadow @Final private Quaternionf rotation;

	@Inject(method = "setup", at = @At("TAIL"))
	private void frost$shiver(BlockGetter world, Entity entity, boolean detached, boolean mirrored, float partial, CallbackInfo ci) {
		if (detached || entity != Minecraft.getInstance().player || FrostClient.shiver() <= 0) return;
		float t = entity.tickCount + partial;
		float amount = .0035f * FrostClient.shiver() * (float) Math.pow(Math.cos(t * .13), 4);
		rotation.rotateX(amount * (float) Math.sin(t * 2)).rotateZ(amount * (float) Math.cos(t * 2.7));
	}
}
