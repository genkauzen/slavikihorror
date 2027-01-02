package ru.slaviki.horror.park;

import java.util.List;
import java.util.Optional;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import ru.slaviki.horror.story.build.PlacePiece;

/** Дворы посёлков и места у дорог, по одному началу на кусок мира */
public final class AtlasStructure extends Structure {
	public static final MapCodec<AtlasStructure> CODEC = simpleCodec(AtlasStructure::new);

	public AtlasStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		List<Stops.Stop> stops = Atlas.on() ? Stops.get().in(context.chunkPos()) : List.of();
		return stops.isEmpty() ? Optional.empty() : Optional.of(new GenerationStub(stops.getFirst().at(), builder ->
				stops.forEach(stop -> builder.addPiece(new PlacePiece(stop.kind(), 0, 0, stop.at(), stop.turn(), stop.seed(), stop::height)))));
	}

	@Override
	public StructureType<?> type() {
		return ParkInit.STRUCTURE;
	}
}
