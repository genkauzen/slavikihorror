package ru.slaviki.horror.rail.mixin;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.rail.RailSeat;

/** Поза лёжа на полке поезда: работает на сервере и клиенте через синхронизированный RailSeat. */
@Mixin(Player.class)
public abstract class PlayerRailMixin extends LivingEntity {
	protected PlayerRailMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	/** Зажатый при посадке Shift не поднимает с полки в тот же тик */
	@Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
	private void slavikiRail$keepLying(CallbackInfoReturnable<Boolean> cir) {
		if (getVehicle() instanceof RailSeat seat && !seat.shiftFree()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
	private void slavikiRail$liePose(CallbackInfo ci) {
		if (getVehicle() instanceof RailSeat seat && seat.lying()) {
			setPose(Pose.SWIMMING);
			ci.cancel();
		}
	}
}
