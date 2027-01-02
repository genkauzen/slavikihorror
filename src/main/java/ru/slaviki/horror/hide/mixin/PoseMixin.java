package ru.slaviki.horror.hide.mixin;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import ru.slaviki.horror.hide.HideInit;

@Mixin(value = Player.class, priority = 1100)
abstract class PoseMixin {
	@Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
	private void hide$pose(CallbackInfo ci) {
		Player p = (Player) (Object) this;
		int kind = HideInit.pose(p);
		if (kind == 0) return;
		p.setPose(kind == HideInit.LOCKER ? Pose.STANDING : kind >= HideInit.SNOW && kind != HideInit.CAB ? Pose.SWIMMING : Pose.CROUCHING);
		ci.cancel();
	}

	@Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
	private void hide$size(Pose pose, CallbackInfoReturnable<EntityDimensions> ci) {
		if (pose != Pose.CROUCHING) return;
		int kind = HideInit.pose((Player) (Object) this);
		if (kind == HideInit.TABLE || kind == HideInit.CRATE || kind == HideInit.CAB)
			ci.setReturnValue(EntityDimensions.scalable(.6f, .84f).withEyeHeight(kind == HideInit.TABLE ? .41f : .76f));
	}
}
