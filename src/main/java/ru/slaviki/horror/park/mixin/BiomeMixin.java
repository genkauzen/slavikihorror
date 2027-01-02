package ru.slaviki.horror.park.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Biomes;

@Mixin(MultiNoiseBiomeSource.class)
abstract class BiomeMixin {
	@Inject(method = "getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;", at = @At("HEAD"), cancellable = true)
	private void slaviki$park(int x, int y, int z, Climate.Sampler sampler, CallbackInfoReturnable<Holder<Biome>> info) {
		if (Atlas.on()) {
			Holder<Biome> own = Biomes.pick((MultiNoiseBiomeSource) (Object) this, x << 2, y << 2, z << 2);
			if (own != null) {
				info.setReturnValue(own);
			}
		}
	}
}
