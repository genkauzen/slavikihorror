package ru.slaviki.horror.story.build;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntBinaryOperator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.build.StoryStructure.Stand;
import ru.slaviki.horror.story.zip.Rope;

/** Где на рельефе встают места кольцевого маршрута и его вышка */
public final class Route {
	/** От середины кольца до места: соседние места в 80-95 блоках друг от друга */
	private static final int RADIUS = 58;
	/** Сколько поворотов кольца посмотреть бегло и сколько всерьёз */
	private static final int LOOKS = 6, ATTEMPTS = 2;
	/** Хуже этого место не ставим вовсе */
	private static final double BAD = 60;
	/** Настил смотровой площадки над землёй и длины её просек; у вышки просека длиннее */
	static final int PERCH_DECK = 9;
	static final int[] SHORT = {46, 40, 34, 28, 23}, LONG = {62, 56, 50, 44, 38, 32};

	private Route() {
	}

	/** Как повёрнуто кольцо и насколько неровно там на первый взгляд */
	private record Ring(double angle, double rough) {
	}

	/**
	 * Четыре места по кругу; пусто - ровной сухой земли тут нет. Колонка рельефа стоит около миллисекунды, а рядом ждут остальные куски
	 * мира, поэтому сначала беглый взгляд на все повороты кольца, а всерьёз примеряемся только к лучшим.
	 */
	static List<Stand> find(IntBinaryOperator height, int sea, int cx, int cz, List<ChunkPos> strangers, RandomSource random) {
		List<Ring> rings = new ArrayList<>();
		double from = random.nextDouble();
		for (int i = 0; i < LOOKS; i++) {
			double angle = (i + from) / LOOKS * Math.PI / 2, rough = 0;
			for (int side = 0; side < 4; side++) {
				double at = angle + side * Math.PI / 2;
				int x = cx + (int) Math.round(Math.cos(at) * (RADIUS + 4)), z = cz + (int) Math.round(Math.sin(at) * (RADIUS + 4));
				int[] all = {height.applyAsInt(x, z), height.applyAsInt(x - 9, z + 5), height.applyAsInt(x + 9, z - 5)};
				Arrays.sort(all);
				rough += Math.min(BAD, all[2] - all[0] + (all[1] <= sea ? BAD : 0));
			}
			rings.add(new Ring(angle, rough));
		}
		rings.sort(Comparator.comparingDouble(Ring::rough));
		List<Stand> best = List.of();
		double score = BAD * 4;
		for (int attempt = 0; attempt < ATTEMPTS && score > 26; attempt++) {
			List<String> kinds = new ArrayList<>(List.of(Sites.PERCH, Sites.GATE, Sites.PIER, Sites.HALT));
			Collections.shuffle(kinds, new java.util.Random(random.nextLong()));
			double now = 0;
			List<Stand> stands = new ArrayList<>();
			// одному из четырёх встать негде - дальше можно не щупать
			for (int i = 0; i < 4 && now < score && stands.size() == i; i++) {
				double at = rings.get(attempt).angle + i * Math.PI / 2, far = RADIUS + random.nextInt(9);
				now += seat(height, sea, kinds.get(i), cx + (int) Math.round(Math.cos(at) * far), cz + (int) Math.round(Math.sin(at) * far), strangers, random, stands);
			}
			if (now < score && stands.size() == 4) {
				score = now;
				best = List.copyOf(stands);
			}
		}
		return best;
	}

	/** Лучшее из нескольких пятен рядом с точкой. Возвращает, насколько оно неровное. Каждая колонка рельефа стоит около миллисекунды, поэтому щупаем редко */
	private static double seat(IntBinaryOperator height, int sea, String kind, int cx, int cz, List<ChunkPos> strangers, RandomSource random, List<Stand> into) {
		int half = switch (kind) {
			case Sites.PIER -> 9;
			case Sites.PERCH -> 4;
			default -> 7;
		};
		Stand best = null;
		double score = BAD;
		for (int i = 0, felt = 0; i < 12 && felt < 4 && score > 5; i++) {
			int x = cx + (i == 0 ? 0 : random.nextInt(25) - 12), z = cz + (i == 0 ? 0 : random.nextInt(25) - 12);
			if (taken(strangers, x, z)) {
				continue;
			}
			felt++;
			int[] all = corners(height, x, z, half);
			// пруд не любит склона вдвое больше остальных
			double now = (all[4] - all[0]) * (kind.equals(Sites.PIER) ? 2.5 : 1.2) + (all[0] <= sea ? BAD : 0);
			if (now >= score) {
				continue;
			}
			BlockPos pos = new BlockPos(x, kind.equals(Sites.PIER) ? all[2] : kind.equals(Sites.PERCH) ? all[4] : height.applyAsInt(x, z), z);
			Rotation turn = kind.equals(Sites.PERCH) ? slide(height, sea, pos, PERCH_DECK, 3, Direction.NORTH, Direction.SOUTH, SHORT, random)
					: Parts.door(height, pos, kind.equals(Sites.GATE) ? Direction.EAST : Direction.SOUTH, 14, random);
			if (turn != null) {
				score = now;
				best = new Stand(kind, 0, pos, turn);
			}
		}
		if (best != null) {
			into.add(best);
		}
		return score;
	}

	/** Его вышка: одна, на самом ровном пятне, с которого есть куда съехать */
	static List<Stand> his(IntBinaryOperator height, int sea, int cx, int cz, List<ChunkPos> strangers, RandomSource random) {
		Stand best = null;
		double score = BAD / 4;
		for (int i = 0; i < 14 && score > 3; i++) {
			int x = cx + (i == 0 ? 0 : random.nextInt(61) - 30), z = cz + (i == 0 ? 0 : random.nextInt(61) - 30);
			if (taken(strangers, x, z)) {
				continue;
			}
			int[] all = heights(height, x, z, 8);
			double now = all[8] - all[0] + (all[0] <= sea ? BAD : 0);
			if (now >= score) {
				continue;
			}
			int deck = Constellation.LOW + 1 + random.nextInt(3);
			Rotation turn = slide(height, sea, new BlockPos(x, all[8], z), deck, Lookouts.RAIL, Direction.EAST, Direction.WEST, LONG, random);
			if (turn != null) {
				score = now;
				best = new Stand(Sites.HIS, deck, new BlockPos(x, all[8], z), turn);
			}
		}
		return best == null ? List.of() : List.of(best);
	}

	/** Чужая постройка (Structory, ваниль) ближе сорока блоков: иначе стоянка оказывается у неё внутри */
	private static boolean taken(List<ChunkPos> strangers, int x, int z) {
		return strangers.stream().anyMatch(one -> Math.hypot(one.getMiddleBlockX() - x, one.getMiddleBlockZ() - z) < 40);
	}

	/** Где рядом могут стоять чужие наземные постройки: сетка их набора и подходящий биом. Самих построек на этом шаге ещё нет */
	static List<ChunkPos> strangers(Structure.GenerationContext context) {
		List<ChunkPos> found = new ArrayList<>();
		ChunkPos at = context.chunkPos();
		for (StructureSet set : context.registryAccess().registryOrThrow(Registries.STRUCTURE_SET)) {
			if (!(set.placement() instanceof RandomSpreadStructurePlacement spread) || spread instanceof Spots || spread instanceof Nooks) {
				continue;
			}
			Set<ChunkPos> near = new HashSet<>();
			for (int x = at.x - 8; x < at.x + 8 + spread.spacing(); x += spread.spacing()) {
				for (int z = at.z - 8; z < at.z + 8 + spread.spacing(); z += spread.spacing()) {
					near.add(spread.getPotentialStructureChunk(context.seed(), Math.min(x, at.x + 8), Math.min(z, at.z + 8)));
				}
			}
			for (ChunkPos one : near) {
				if (one.getChessboardDistance(at) <= 8 && spread.applyAdditionalChunkRestrictions(one.x, one.z, context.seed())) {
					var biome = context.biomeSource().getNoiseBiome(one.getMiddleBlockX() >> 2, 200 >> 2, one.getMiddleBlockZ() >> 2, context.randomState().sampler());
					if (set.structures().stream().map(each -> each.structure().value()).anyMatch(each -> each.step() == GenerationStep.Decoration.SURFACE_STRUCTURES && each.biomes().contains(biome))) {
						found.add(one);
					}
				}
			}
		}
		return found;
	}

	/** Середина и четыре угла, по росту */
	private static int[] corners(IntBinaryOperator height, int x, int z, int half) {
		int[] all = {height.applyAsInt(x, z), height.applyAsInt(x - half, z - half), height.applyAsInt(x + half, z - half),
				height.applyAsInt(x - half, z + half), height.applyAsInt(x + half, z + half)};
		Arrays.sort(all);
		return all;
	}

	private static int[] heights(IntBinaryOperator height, int x, int z, int half) {
		int[] all = new int[9];
		for (int a = 0; a < 9; a++) {
			all[a] = height.applyAsInt(x + (a % 3 - 1) * half, z + (a / 3 - 1) * half);
		}
		Arrays.sort(all);
		return all;
	}

	/** Поворот, при котором с настила есть чистая просека, а у входа ровно. null - съехать некуда */
	private static Rotation slide(IntBinaryOperator height, int sea, BlockPos base, int deck, int edge, Direction lane, Direction door, int[] lengths, RandomSource random) {
		Rotation best = null;
		double score = Double.MAX_VALUE;
		for (Rotation turn : Rotation.getShuffled(random)) {
			Direction way = turn.rotate(lane), in = turn.rotate(door);
			int length = Rope.fit(height, sea, base.above(deck + 1).relative(way, edge), way, lengths);
			if (length == 0) {
				continue;
			}
			double now = lengths[0] - length;
			for (int step = 6; step <= 14; step += 4) {
				now = Math.max(now, Math.abs(height.applyAsInt(base.getX() + in.getStepX() * step, base.getZ() + in.getStepZ() * step) - base.getY()) * 4);
			}
			if (now < score) {
				score = now;
				best = turn;
			}
		}
		return best;
	}
}
