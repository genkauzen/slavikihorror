package ru.slaviki.horror.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Своё тело от первого лица: корпус отстаёт от взгляда не на 50 градусов, как в ванили, а на 25. Другие игроки видят тебя как раньше. */
@Mixin(LivingEntity.class)
public abstract class BodyTurnMixin {
	@ModifyReturnValue(method = "getMaxHeadRotationRelativeToBody", at = @At("RETURN"))
	private float slaviki$bodyFollows(float max) {
		Minecraft mc = Minecraft.getInstance();
		return (Object) this == mc.player && mc.options.getCameraType().isFirstPerson() ? Math.min(max, 25) : max;
	}
}
