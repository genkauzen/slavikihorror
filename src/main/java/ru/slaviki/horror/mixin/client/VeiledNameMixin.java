package ru.slaviki.horror.mixin.client;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.client.intruder.VeilsClient;
import ru.slaviki.horror.intruder.Veils;

/** Личное видение: над этим человеком нет даже значка голоса и он чуть бледен, или он бледен как мертвец. Ники скрыты у всех, поэтому одной пропажи имени мало. Видит только тот, кому показано. */
@Mixin(LivingEntityRenderer.class)
public abstract class VeiledNameMixin {
	@Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private void slaviki$nameless(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof Player && VeilsClient.has(Veils.Kind.NAMELESS, entity.getId())) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "getWhiteOverlayProgress", at = @At("RETURN"), cancellable = true)
	private void slaviki$pale(LivingEntity entity, float partial, CallbackInfoReturnable<Float> cir) {
		if (entity instanceof Player) {
			float pale = VeilsClient.has(Veils.Kind.PALE, entity.getId()) ? .42f : VeilsClient.has(Veils.Kind.NAMELESS, entity.getId()) ? .22f : 0;
			if (pale > cir.getReturnValue()) {
				cir.setReturnValue(pale);
			}
		}
	}
}
