package ru.slaviki.horror.gear.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.gear.Snowshoes;

/** В снегоступах рыхлый снег держит */
@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowMixin {
	@Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
	private static void slaviki$snowshoes(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof LivingEntity who && Snowshoes.on(who)) {
			cir.setReturnValue(true);
		}
	}
}
