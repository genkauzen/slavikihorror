package ru.slaviki.horror.park;

import java.util.Optional;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

/** Постройки стоят ровно там, где их держит карта */
public final class AtlasPlacement extends StructurePlacement {
	public static final MapCodec<AtlasPlacement> CODEC = MapCodec.unit(AtlasPlacement::new);

	public AtlasPlacement() {
		super(Vec3i.ZERO, FrequencyReductionMethod.DEFAULT, 1, 0, Optional.empty());
	}

	@Override
	protected boolean isPlacementChunk(ChunkGeneratorStructureState state, int x, int z) {
		return Atlas.on() && !Stops.get().in(new ChunkPos(x, z)).isEmpty();
	}

	@Override
	public StructurePlacementType<?> type() {
		return ParkInit.PLACEMENT;
	}
}
