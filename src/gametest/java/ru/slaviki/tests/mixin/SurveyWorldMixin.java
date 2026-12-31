package ru.slaviki.tests.mixin;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.objectweb.asm.Opcodes;

/** Обзор и прогон (./gradlew runSurvey, runSoak): тот же сервер без окна, но мир обычный, с рельефом и постройками. В тестах ничего не меняет. */
@Mixin(GameTestServer.class)
abstract class SurveyWorldMixin {
	private static final String SEED = System.getProperty("slaviki.survey", System.getProperty("slaviki.soak"));

	@Redirect(method = "*", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, target = "Lnet/minecraft/world/level/levelgen/presets/WorldPresets;FLAT:Lnet/minecraft/resources/ResourceKey;"))
	private static ResourceKey<WorldPreset> slaviki$preset() {
		return SEED == null ? WorldPresets.FLAT : WorldPresets.NORMAL;
	}

	@Redirect(method = "*", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, target = "Lnet/minecraft/gametest/framework/GameTestServer;WORLD_OPTIONS:Lnet/minecraft/world/level/levelgen/WorldOptions;"))
	private static WorldOptions slaviki$options() {
		return new WorldOptions(SEED == null ? 0 : Long.parseLong(SEED), SEED != null, false);
	}

	/** В прогоне автотесты не начинаются, сервер просто тикает без пауз */
	@Inject(method = "tickServer", at = @At(value = "INVOKE", target = "Lnet/minecraft/gametest/framework/GameTestServer;haveTestsStarted()Z"), cancellable = true)
	private void slaviki$soak(java.util.function.BooleanSupplier time, CallbackInfo info) {
		if (System.getProperty("slaviki.soak") != null) {
			info.cancel();
		}
	}
}
