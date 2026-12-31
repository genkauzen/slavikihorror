package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.home.client.HomeClient;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingRendererHomeMixin {
	/** Имя над головой выдало бы спрятавшегося */
	@Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$noName(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof Player && HomeClient.hidden(entity.getUUID())) {
			cir.setReturnValue(false);
		}
	}
}
