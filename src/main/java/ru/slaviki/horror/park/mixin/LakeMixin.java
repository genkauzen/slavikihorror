package ru.slaviki.horror.park.mixin;

import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Land;

/** Лавовые озёра наверху в зимнем парке не появляются: одно вышло прямо на станционных путях. Под землёй как обычно */
@Mixin(LakeFeature.class)
abstract class LakeMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void slaviki$dry(FeaturePlaceContext<LakeFeature.Configuration> context, CallbackInfoReturnable<Boolean> info) {
		var at = context.origin();
		if (Atlas.on() && at.getY() > Land.SEA - 14 && Land.weight(at.getX(), at.getZ()) > .3) {
			info.setReturnValue(false);
		}
	}
}
