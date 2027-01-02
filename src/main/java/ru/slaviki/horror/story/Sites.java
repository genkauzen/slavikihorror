package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.story.build.Spots;

/** Где в этом мире стоят наши места. Сюжетные места известны заранее: они считаются из зерна мира. */
public final class Sites {
	public static final String TOWERS = "towers";
	public static final String CASTLE = "castle";
	public static final String CAMP = "camp";
	public static final String CRYPT = "crypt";
	public static final String HUT = "hut";
	public static final String WELL = "well";
	public static final String VILLAGE = "village";
	public static final List<String> ALL = List.of(TOWERS, CASTLE, CAMP, CRYPT, HUT, WELL, VILLAGE);

	/** Кольцевой маршрут: одна постройка мира, в ней четыре места, связанных тропой */
	public static final String ROUTE = "route";
	public static final String PERCH = "perch";
	public static final String GATE = "gate";
	public static final String PIER = "pier";
	public static final String HALT = "halt";
	/** Его вышка */
	public static final String HIS = "his";
	/** Лесной отрог с канатным спуском и началом тропы */
	public static final String RIDGE = "ridge";
	/** Зимние места 1.4.0, см. WinterPlaces */
	public static final String RINK = "rink";
	public static final String BUS = "bus";
	public static final String RELAY = "relay";
	public static final String POST = "post";
	public static final List<String> WINTER = List.of(RINK, BUS, RELAY, POST);
	/** Эти четыре входят в одну постройку кольцевого маршрута */
	private static final List<String> RING = List.of(PERCH, GATE, PIER, HALT);
	/** Места, добавленные позже: их ставит Nooks, обязательного места в мире у них нет */
	public static final List<String> NOOKS = List.of(PERCH, GATE, PIER, HALT, HIS, RIDGE, RINK, BUS, RELAY, POST);

	private Sites() {
	}

	/** Как зовётся набор, в котором живёт это место */
	public static String set(String kind) {
		return RING.contains(kind) ? ROUTE : kind;
	}

	private static ResourceLocation id(String kind) {
		return ResourceLocation.fromNamespaceAndPath(StoryInit.ID, kind);
	}

	/** Сюжетное место этого вида: одно на мир, у вышек - ближняя к точке спавна группа. null - в этом мире их нет (плоский мир). */
	public static BlockPos find(ServerLevel level, String kind) {
		Holder<StructureSet> set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET)
				.getHolder(ResourceKey.create(Registries.STRUCTURE_SET, id(kind))).orElse(null);
		var state = level.getChunkSource().getGeneratorState();
		if (set == null || !(set.value().placement() instanceof Spots spots) || state.possibleStructureSets().stream().noneMatch(each -> each.is(id(kind)))) {
			return null;
		}
		ChunkPos chunk = spots.main(state);
		return chunk == null ? null : chunk.getMiddleBlockPosition(level.getSeaLevel());
	}

	/** Ближайшая постройка: сюжетная или с общей сетки. Поиск долгий, только для команды. */
	static PlacePiece nearest(ServerLevel level, BlockPos from, String kind) {
		var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
		Holder<Structure> structure = registry.getHolder(ResourceKey.create(Registries.STRUCTURE, id(set(kind)))).orElse(null);
		BlockPos main = find(level, kind);
		if (structure == null || main == null && !NOOKS.contains(kind)) {
			return null;
		}
		List<BlockPos> places = main == null ? new ArrayList<>() : new ArrayList<>(List.of(main));
		var grid = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), from, 6, false);
		if (grid != null) {
			places.add(grid.getFirst());
		}
		PlacePiece best = null;
		for (BlockPos place : places) {
			StructureStart start = level.getChunk(place.getX() >> 4, place.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure.value());
			for (StructurePiece piece : start == null ? List.<StructurePiece>of() : start.getPieces()) {
				if (piece instanceof PlacePiece own && own.kind.equals(kind) && (best == null || own.origin.distSqr(from) < best.origin.distSqr(from))) {
					best = own;
				}
			}
		}
		return best;
	}

	/** Постройка, в которой стоит точка */
	static PlacePiece piece(ServerLevel level, BlockPos pos, String kind) {
		return group(level, pos, kind).stream().filter(piece -> piece.getBoundingBox().isInside(pos)).findFirst().orElse(null);
	}

	/** Все постройки той же группы, если точка стоит в одной из них или на тропе между ними */
	static List<PlacePiece> group(ServerLevel level, BlockPos pos, String kind) {
		return places(start(level, pos, kind));
	}

	/** Постройки сюжетной группы по её куску, даже если рядом никого не было */
	public static List<PlacePiece> main(ServerLevel level, String kind) {
		BlockPos at = find(level, kind);
		Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id(kind));
		return at == null || structure == null ? List.of() : places(level.getChunk(at.getX() >> 4, at.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure));
	}

	private static List<PlacePiece> places(StructureStart start) {
		return start == null ? List.of() : start.getPieces().stream().filter(PlacePiece.class::isInstance).map(PlacePiece.class::cast).toList();
	}

	/** Чаща вокруг - это ещё не само место */
	private static StructureStart start(ServerLevel level, BlockPos pos, String kind) {
		Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id(set(kind)));
		if (structure == null) {
			return StructureStart.INVALID_START;
		}
		return level.structureManager().startsForStructure(net.minecraft.core.SectionPos.of(pos), structure).stream()
				.filter(start -> start.getPieces().stream().anyMatch(piece -> !(piece instanceof ru.slaviki.horror.story.build.ThicketPiece) && piece.getBoundingBox().isInside(pos)))
				.findFirst().orElse(StructureStart.INVALID_START);
	}

	/** Стоит ли точка внутри постройки этого вида */
	public static boolean inside(ServerLevel level, BlockPos pos, String kind) {
		return ru.slaviki.horror.park.Atlas.live(level, pos) && start(level, pos, kind).isValid();
	}

	/** Сторона света: 0 - север, дальше по часовой через 45 градусов */
	public static int way(BlockPos from, BlockPos to) {
		double angle = Math.toDegrees(Math.atan2(to.getX() - from.getX(), from.getZ() - to.getZ()));
		return Math.floorMod(Math.round((float) angle / 45), 8);
	}
}
