package ru.slaviki.tests.mixin;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Прогон: чанки тратят общие случайности мира по-разному, смотря сколько их успело загрузиться. Перед ходом существ счёт начинается заново, от зерна и тика */
@Mixin(ServerLevel.class)
abstract class SoakRandomMixin {
	private static final Long SEED = Long.getLong("slaviki.soak");

	@Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/entity/EntityTickList;forEach(Ljava/util/function/Consumer;)V"))
	private void slaviki$seed(java.util.function.BooleanSupplier time, CallbackInfo info) {
		if (SEED != null) {
			ServerLevel level = (ServerLevel) (Object) this;
			level.random.setSeed(SEED * 1000003L + level.getGameTime());
		}
	}
}
