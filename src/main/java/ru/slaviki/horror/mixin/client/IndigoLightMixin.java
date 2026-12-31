package ru.slaviki.horror.mixin.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.client.HeldLight;

/** Без Sodium блоки рисует Indigo из fabric-api, а он считает свет сам, мимо ванильного метода: факел в руке стен не освещал */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.indigo.renderer.aocalc.AoCalculator", remap = false)
public abstract class IndigoLightMixin {
	@Inject(method = "getLightmapCoordinates", at = @At("RETURN"), cancellable = true, require = 0)
	private static void slaviki$held(BlockAndTintGetter world, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
		int before = cir.getReturnValue();
		int after = HeldLight.brighten(before, world, pos);
		if (after != before) {
			cir.setReturnValue(after);
		}
	}
}
