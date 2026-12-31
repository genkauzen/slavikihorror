package ru.slaviki.horror.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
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
import ru.slaviki.horror.client.fall.DownView;

/** После Drist Cam: у него крен ограничен, чтобы не мешать играть, а упавший человек лежит на боку. Поэтому приоритет выше обычного. */
@Mixin(value = Camera.class, priority = 1500)
public abstract class DownCameraMixin {
	@Shadow
	private Vec3 position;
	@Shadow
	@Final
	private Quaternionf rotation;

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "setup", at = @At("TAIL"))
	private void slaviki$down(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partial, CallbackInfo ci) {
		if (detached || entity != Minecraft.getInstance().player) {
			return;
		}
		DownView.View view = DownView.view(partial);
		if (view.low() != 0) {
			setPosition(position.x, DownView.eye(position.y, Mth.lerp(partial, entity.yo, entity.getY()), view.low()), position.z);
		}
		if (view.pitch() != 0 || view.roll() != 0) {
			rotation.rotateX((float) Math.toRadians(-view.pitch())).rotateZ((float) Math.toRadians(-view.roll()));
		}
	}
}
