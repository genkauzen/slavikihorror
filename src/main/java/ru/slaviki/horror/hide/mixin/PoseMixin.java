package ru.slaviki.horror.hide.mixin;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import ru.slaviki.horror.hide.HideInit;
import ru.slaviki.horror.home.HomeHiding;
import ru.slaviki.horror.home.HomeNet;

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

	/** Вещь в руке внутри укрытия срабатывает сама, а кровать, полка и дверца рядом не отзываются: иначе ПКМ с рацией укладывал бы спать */
	@Inject(method = "isSecondaryUseActive", at = @At("HEAD"), cancellable = true)
	private void hide$own(CallbackInfoReturnable<Boolean> ci) {
		Player p = (Player) (Object) this;
		int kind = HideInit.pose(p);
		if (kind != 0 && kind != HideInit.CAB || HomeHiding.kind(p) != HomeNet.NONE) ci.setReturnValue(true);
	}

	@Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
	private void hide$size(Pose pose, CallbackInfoReturnable<EntityDimensions> ci) {
		if (pose != Pose.CROUCHING) return;
		int kind = HideInit.pose((Player) (Object) this);
		if (kind == HideInit.TABLE || kind == HideInit.CRATE || kind == HideInit.CAB)
			ci.setReturnValue(EntityDimensions.scalable(.6f, .84f).withEyeHeight(kind == HideInit.TABLE ? .41f : .76f));
	}
}
