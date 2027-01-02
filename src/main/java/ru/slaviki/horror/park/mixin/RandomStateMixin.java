package ru.slaviki.horror.park.mixin;

import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.park.Steer;

@Mixin(RandomState.class)
abstract class RandomStateMixin {
	@Inject(method = "create(Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;Lnet/minecraft/core/HolderGetter;J)Lnet/minecraft/world/level/levelgen/RandomState;", at = @At("HEAD"))
	private static void slaviki$begin(NoiseGeneratorSettings settings, HolderGetter<NormalNoise.NoiseParameters> noises, long seed, CallbackInfoReturnable<RandomState> info) {
		// обычный мир узнаётся по глубине: в Аду и Крае она другая
		Steer.OVERWORLD.set(settings.noiseSettings().minY() == -64 && settings.seaLevel() == 63);
	}

	@Inject(method = "create(Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;Lnet/minecraft/core/HolderGetter;J)Lnet/minecraft/world/level/levelgen/RandomState;", at = @At("RETURN"))
	private static void slaviki$end(NoiseGeneratorSettings settings, HolderGetter<NormalNoise.NoiseParameters> noises, long seed, CallbackInfoReturnable<RandomState> info) {
		Steer.OVERWORLD.set(false);
	}
}
