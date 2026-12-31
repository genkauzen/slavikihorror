package ru.slaviki.horror.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.world.Sealed;

/** Ни команда, ни чужой мод туда не перенесут */
@Mixin({Entity.class, ServerPlayer.class})
public class SealedTravelMixin {
	@Inject(method = "changeDimension", at = @At("HEAD"), cancellable = true)
	private void slaviki$stay(DimensionTransition way, CallbackInfoReturnable<Entity> result) {
		if (Sealed.closed(way.newLevel().dimension())) {
			Sealed.tell((Entity) (Object) this);
			result.setReturnValue(null);
		}
	}
}
