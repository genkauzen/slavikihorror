package ru.slaviki.horror.story.build;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntBinaryOperator;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.trail.TrailPiece;

/** Наша постройка в мире. Вид места - поле kind; место выбирает Spots, здесь - точная посадка на рельеф. */
public final class StoryStructure extends Structure {
	public static final MapCodec<StoryStructure> CODEC = RecordCodecBuilder.mapCodec(in -> in.group(
			settingsCodec(in), Codec.STRING.fieldOf("kind").forGetter(s -> s.kind)).apply(in, StoryStructure::new));

	private final String kind;

	public StoryStructure(StructureSettings settings, String kind) {
		super(settings);
		this.kind = kind;
	}

	@Override
	public StructureType<?> type() {
		return StoryInit.PLACE;
	}

	/** Одно место: что, где, какой высоты и куда повёрнуто */
	record Stand(String kind, int deck, BlockPos pos, Rotation turn) {
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		boolean route = kind.equals(Sites.ROUTE);
		boolean winter = Sites.WINTER.contains(kind);
		if (route || winter || kind.equals(Sites.HIS) || kind.equals(Sites.RIDGE)) {
			return OldLand.near(context.chunkPos(), winter ? 5 : kind.equals(Sites.RIDGE) ? 8 : 9) ? Optional.empty() : later(context, kind);
		}
		Long2IntOpenHashMap known = new Long2IntOpenHashMap();
		IntBinaryOperator height = (x, z) -> known.computeIfAbsent(ChunkPos.asLong(x, z), at ->
				context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState()));
		RandomSource random = context.random();
		int cx = context.chunkPos().getMiddleBlockX();
		int cz = context.chunkPos().getMiddleBlockZ();
		int sea = context.chunkGenerator().getSeaLevel();
		List<PlacePiece> pieces = new ArrayList<>();
		List<TrailPiece> trails = new ArrayList<>();
		if (kind.equals(Sites.TOWERS)) {
			for (Constellation.Stand stand : Constellation.find(height, sea, cx, cz, random)) {
				pieces.add(new PlacePiece(kind, stand.variant(), stand.deck(), stand.pos(), stand.turn(), random.nextLong(), height));
			}
			// от первой вышки к каждой соседней; одинокой - в лес
			BlockPos first = pieces.getFirst().origin;
			if (pieces.size() == 1) {
				trails.addAll(TrailPiece.lead(height, sea, first, null, random));
			}
			for (int i = 1; i < pieces.size(); i++) {
				trails.addAll(TrailPiece.lead(height, sea, first, pieces.get(i).origin, random));
			}
		} else {
			Seat seat = seat(height, sea, cx, cz, random);
			pieces.add(new PlacePiece(kind, 0, 0, seat.pos, seat.turn, random.nextLong(), height));
		}
		BlockPos at = pieces.getFirst().origin;
		return Optional.of(new GenerationStub(at, builder -> {
			// чаща раньше построек: они сами расчистят себе место
			if (kind.equals(Sites.TOWERS) || kind.equals(Sites.HUT) || kind.equals(Sites.CAMP) || kind.equals(Sites.CRYPT) || kind.equals(Sites.WELL)) {
				pieces.forEach(piece -> builder.addPiece(new ThicketPiece(piece.origin, kind.equals(Sites.TOWERS) ? 10 : 9, kind.equals(Sites.TOWERS) ? 46 : 34)));
			}
			pieces.forEach(builder::addPiece);
			trails.forEach(builder::addPiece);
		}));
	}

	/** Места, добавленные позже. Подходящей земли не нашлось - лучше ничего, чем постройка в воде или спуск сквозь холм. */
	private Optional<GenerationStub> later(GenerationContext context, String kind) {
		boolean route = kind.equals(Sites.ROUTE);
		Long2IntOpenHashMap known = new Long2IntOpenHashMap();
		IntBinaryOperator height = (x, z) -> known.computeIfAbsent(ChunkPos.asLong(x, z), at ->
				context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState()));
		RandomSource random = context.random();
		int cx = context.chunkPos().getMiddleBlockX(), cz = context.chunkPos().getMiddleBlockZ(), sea = context.chunkGenerator().getSeaLevel();
		List<ChunkPos> strangers = Route.strangers(context);
		List<Stand> stands = route ? Route.find(height, sea, cx, cz, strangers, random)
				: kind.equals(Sites.RIDGE) ? ridge(height, sea, cx, cz, strangers, random)
				: Sites.WINTER.contains(kind) ? winter(height, sea, cx, cz, strangers, random)
				: Route.his(height, sea, cx, cz, strangers, random);
		if (stands.isEmpty()) {
			return Optional.empty();
		}
		List<PlacePiece> pieces = stands.stream().map(stand -> new PlacePiece(stand.kind, 0, stand.deck, stand.pos, stand.turn, random.nextLong(), height)).toList();
		List<TrailPiece> trails = route ? TrailPiece.ring(height, sea, stands.stream().map(Stand::pos).toList(), random) : List.of();
		return Optional.of(new GenerationStub(stands.getFirst().pos, builder -> {
			// каток шире прочих, чаща начинается за его краем; малым местам широкая опушка ни к чему
			int from = kind.equals(Sites.RINK) ? 16 : 10, to = Sites.WINTER.contains(kind) ? 34 : route ? 32 : 46;
			pieces.forEach(piece -> builder.addPiece(new ThicketPiece(piece.origin, from, to)));
			pieces.forEach(builder::addPiece);
			trails.forEach(builder::addPiece);
		}));
	}

	/** Лесной отрог с канатным спуском: сухой склон или ровное пятно, чистая просека под трос и открытый подход к лестнице. */
	private static List<Stand> ridge(IntBinaryOperator height, int sea, int cx, int cz, List<ChunkPos> strangers, RandomSource random) {
		Stand best = null;
		double score = 40;
		for (int i = 0; i < 12 && score > 4; i++) {
			int x = cx + (i == 0 ? 0 : random.nextInt(49) - 24), z = cz + (i == 0 ? 0 : random.nextInt(49) - 24);
			if (strangers.stream().anyMatch(one -> Math.hypot(one.getMiddleBlockX() - x, one.getMiddleBlockZ() - z) < 40)) {
				continue;
			}
			int[] all = new int[9];
			for (int a = 0; a < 9; a++) {
				all[a] = height.applyAsInt(x + (a % 3 - 1) * 5, z + (a / 3 - 1) * 5);
			}
			java.util.Arrays.sort(all);
			double now = all[8] - all[0] + (all[0] <= sea ? 60 : 0);
			if (now >= score) {
				continue;
			}
			BlockPos pos = new BlockPos(x, all[8], z);
			Rotation turn = null;
			double laneScore = Double.MAX_VALUE;
			for (Rotation each : Rotation.getShuffled(random)) {
				Direction way = each.rotate(Direction.NORTH), in = each.rotate(Direction.SOUTH);
				int length = ru.slaviki.horror.story.zip.Rope.fit(height, sea, pos.above(Route.PERCH_DECK + 1).relative(way, 3), way, Route.SHORT);
				if (length == 0) {
					continue;
				}
				double one = Route.SHORT[0] - length;
				for (int step = 8; step <= 18; step += 5) {
					int ground = height.applyAsInt(pos.getX() + in.getStepX() * step, pos.getZ() + in.getStepZ() * step);
					one = Math.max(one, ground <= sea ? 60 : Math.abs(ground - pos.getY()) * 3);
				}
				if (one < laneScore) {
					laneScore = one;
					turn = each;
				}
			}
			if (turn != null) {
				score = now;
				best = new Stand(Sites.RIDGE, 0, pos, turn);
			}
		}
		return best == null ? List.of() : List.of(best);
	}

	/** Зимние места стоят вровень с землёй: самое ровное пятно рядом, высота - по середине разброса. В воду и на кручу не ставим */
	private List<Stand> winter(IntBinaryOperator height, int sea, int cx, int cz, List<ChunkPos> strangers, RandomSource random) {
		int half = kind.equals(Sites.RINK) ? 11 : 7;
		BlockPos best = null;
		int score = kind.equals(Sites.RINK) ? 8 : 10;
		for (int i = 0; i < 14 && score > 1; i++) {
			int x = cx + (i == 0 ? 0 : random.nextInt(49) - 24), z = cz + (i == 0 ? 0 : random.nextInt(49) - 24);
			if (strangers.stream().anyMatch(one -> Math.hypot(one.getMiddleBlockX() - x, one.getMiddleBlockZ() - z) < 40)) {
				continue;
			}
			int[] all = new int[9];
			for (int a = 0; a < 9; a++) {
				all[a] = height.applyAsInt(x + (a % 3 - 1) * half, z + (a / 3 - 1) * half);
			}
			java.util.Arrays.sort(all);
			if (all[0] > sea && all[8] - all[0] < score) {
				score = all[8] - all[0];
				best = new BlockPos(x, all[4], z);
			}
		}
		return best == null ? List.of() : List.of(new Stand(kind, 0, best, Parts.door(height, best, Direction.SOUTH, 16, random)));
	}

	private record Seat(BlockPos pos, Rotation turn) {
	}

	/** Самое ровное место рядом; замку нужно ещё и повыше */
	private Seat seat(IntBinaryOperator height, int sea, int cx, int cz, RandomSource random) {
		boolean castle = kind.equals(Sites.CASTLE);
		boolean village = kind.equals(Sites.VILLAGE);
		int half = castle ? 20 : village ? 17 : 5;
		int reach = castle || village ? 40 : 24;
		BlockPos best = null;
		double score = Double.MAX_VALUE;
		for (int i = 0; i < 14; i++) {
			int x = cx + (i == 0 ? 0 : random.nextInt(reach * 2 + 1) - reach);
			int z = cz + (i == 0 ? 0 : random.nextInt(reach * 2 + 1) - reach);
			int[] all = new int[25];
			for (int a = 0; a < 25; a++) {
				all[a] = height.applyAsInt(x + (a % 5 - 2) * half / 2, z + (a / 5 - 2) * half / 2);
			}
			java.util.Arrays.sort(all);
			double now = all[24] - all[0] + (all[0] <= sea ? 40 : 0) - (castle ? all[12] * .3 : 0);
			if (now < score) {
				score = now;
				// замок врезан в холм, маленькие места стоят на самой высокой точке своего пятна
				best = new BlockPos(x, castle ? all[17] : village ? all[12] : all[24], z);
			}
		}
		if (kind.equals(Sites.CAMP)) {
			best = best.atY(height.applyAsInt(best.getX(), best.getZ()));
		}
		return new Seat(best, Parts.door(height, best, Direction.SOUTH, castle ? 34 : village ? 24 : 16, random));
	}
}
