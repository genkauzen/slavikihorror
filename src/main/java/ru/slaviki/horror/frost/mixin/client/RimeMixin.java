package ru.slaviki.horror.frost.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.frost.client.FrostClient;
import ru.slaviki.horror.night.Cold;

@Mixin(value = Cold.class, remap = false)
abstract class RimeMixin {
	@ModifyReturnValue(method = "bitter", at = @At("RETURN"))
	private static boolean frost$breath(boolean ordinary, Level level, net.minecraft.core.BlockPos pos) {
		return ordinary || level.isClientSide && (FrostClient.still() || FrostClient.coldAir());
	}

	@ModifyReturnValue(method = "rime", at = @At("RETURN"))
	private static float frost$ice(float ordinary) {
		return FrostClient.peak() ? FrostClient.ice() : Math.max(ordinary, FrostClient.ice());
	}
}
