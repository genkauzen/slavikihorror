package ru.slaviki.horror.park.mixin;

import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.park.Atlas;

/** В парке лес редкий, а на дорогах и во дворах деревья не растут */
@Mixin(TreeFeature.class)
abstract class TreeMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void slaviki$thin(FeaturePlaceContext<TreeConfiguration> context, CallbackInfoReturnable<Boolean> info) {
		// посаженное игроком растёт всегда
		if (Atlas.on() && !(context.level() instanceof net.minecraft.server.level.ServerLevel) && !Atlas.grows(context.origin().getX(), context.origin().getZ(), context.random())) {
			info.setReturnValue(false);
		}
	}
}
