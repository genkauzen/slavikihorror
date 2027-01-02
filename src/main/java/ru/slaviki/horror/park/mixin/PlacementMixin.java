package ru.slaviki.horror.park.mixin;

import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.AtlasPlacement;
import ru.slaviki.horror.story.build.Nooks;
import ru.slaviki.horror.story.build.Spots;

/** Чужие постройки не встают на дороги и посёлки. Свои прежние места (Spots, Nooks) обходят карту сами */
@Mixin(StructurePlacement.class)
abstract class PlacementMixin {
	@Inject(method = "isStructureChunk", at = @At("HEAD"), cancellable = true)
	private void slaviki$roads(ChunkGeneratorStructureState state, int x, int z, CallbackInfoReturnable<Boolean> info) {
		Object self = this;
		if (Atlas.on() && !(self instanceof AtlasPlacement || self instanceof Spots || self instanceof Nooks || self instanceof ConcentricRingsStructurePlacement) && Atlas.taken((x << 4) + 8, (z << 4) + 8, 34)) {
			info.setReturnValue(false);
		}
	}
}
