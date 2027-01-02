package ru.slaviki.horror.hide.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.hide.HideInit;

@Mixin(value = Camera.class, priority = 1500)
abstract class CameraMixin {
	@Shadow @Final private Quaternionf rotation;
	@Shadow protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "setup", at = @At("TAIL"))
	private void hide$eye(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float delta, CallbackInfo ci) {
		if (!(entity instanceof Player p) || detached) return;
		int kind = HideInit.pose(p);
		if (kind == 0 || kind == HideInit.CAB) return;
		var at = p.getPosition(delta);
		double eye = p.getEyeHeight();
		if (kind == HideInit.BUNK || kind == HideInit.BAG) {
			float sway = (float) Math.sin((p.tickCount + delta) * .085);
			rotation.rotateZ(sway * .025f);
			eye += .025 * sway;
		}
		setPosition(at.x, at.y + eye, at.z);
	}
}
