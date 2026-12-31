package ru.slaviki.horror.story.build;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;

/** Группа из одной, двух или трёх вышек: стороны 135-167 блоков, из кабины видно соседние кабины */
public final class Constellation {
	public static final int NEAR = 135;
	public static final int FAR = 167;
	public static final int LOW = Lookouts.LOW;
	public static final int HIGH = Lookouts.HIGH;
	/** Столько блоков над землёй должен оставить взгляд, чтобы его не закрывал подлесок */
	private static final int CLEAR = 6;

	public record Stand(BlockPos pos, int variant, int deck, Rotation turn) {
		/** Глаза стоящего в кабине */
		public BlockPos eyes() {
			return pos.above(deck + 2);
		}
	}

	private Constellation() {
	}

	/** Чаще две или три, чтобы друзья могли жить порознь: 20 / 45 / 35 % */
	public static int count(RandomSource random) {
		int roll = random.nextInt(100);
		return roll < 20 ? 1 : roll < 65 ? 2 : 3;
	}

	/** variant у всей группы один: это общий канал раций */
	public static List<Stand> find(IntBinaryOperator height, int sea, int cx, int cz, RandomSource random) {
		int wave = 1 + random.nextInt(4);
		return seek(height, sea, cx, cz, random).stream().map(stand -> new Stand(stand.pos(), wave, stand.deck(), stand.turn())).toList();
	}

	private static List<Stand> seek(IntBinaryOperator height, int sea, int cx, int cz, RandomSource random) {
		int count = count(random);
		List<Stand> best = null;
		double score = Double.MAX_VALUE;
		for (int attempt = 0; attempt < 20 && score > 14 * count; attempt++) {
			List<BlockPos> bases = layout(height, cx, cz, count, random);
			double now = bases.stream().mapToDouble(base -> rough(height, sea, base)).sum();
			List<Stand> stands = raise(height, bases, random);
			if (stands == null) {
				now += 500;
				stands = plain(height, bases, random);
			}
			if (now < score) {
				score = now;
				best = stands;
			}
		}
		// холм между ними так и не обошли: лучше одна вышка, чем две слепые
		if (score >= 500 && count == 3) {
			// третья за холмом: оставить пару, которая видит друг друга
			for (int skip = 0; skip < 3; skip++) {
				Stand a = best.get((skip + 1) % 3), b = best.get((skip + 2) % 3);
				if (sees(height, a, b)) {
					return List.of(a, b);
				}
			}
		}
		return score >= 500 && count > 1 ? List.of(best.getFirst()) : best;
	}

	private static List<BlockPos> layout(IntBinaryOperator height, int cx, int cz, int count, RandomSource random) {
		double angle = random.nextDouble() * Math.PI * 2;
		List<BlockPos> bases = new ArrayList<>();
		if (count == 1) {
			bases.add(base(height, cx + random.nextInt(33) - 16, cz + random.nextInt(33) - 16));
			return bases;
		}
		// стороны с запасом от краёв, потому что углы округляются до блока
		double a = NEAR + 4 + random.nextDouble() * (FAR - NEAR - 8);
		double[] x = {-a / 2, a / 2, 0};
		double[] z = {0, 0, 0};
		if (count == 3) {
			double b = NEAR + 4 + random.nextDouble() * (FAR - NEAR - 8);
			double c = NEAR + 4 + random.nextDouble() * (FAR - NEAR - 8);
			x[2] = (b * b - c * c) / (2 * a);
			z[2] = Math.sqrt(Math.max(1, b * b - Math.pow(x[2] + a / 2, 2)));
			double middle = z[2] / 3;
			for (int i = 0; i < 3; i++) {
				z[i] -= middle;
			}
		}
		for (int i = 0; i < count; i++) {
			bases.add(base(height, cx + (int) Math.round(x[i] * Math.cos(angle) - z[i] * Math.sin(angle)),
					cz + (int) Math.round(x[i] * Math.sin(angle) + z[i] * Math.cos(angle))));
		}
		return bases;
	}

	/** Вышка стоит на самой высокой точке своего пятна, остальные ноги дотягиваются вниз */
	private static BlockPos base(IntBinaryOperator height, int x, int z) {
		int top = Integer.MIN_VALUE;
		for (int dx = -8; dx <= 8; dx += 8) {
			for (int dz = -8; dz <= 8; dz += 8) {
				top = Math.max(top, height.applyAsInt(x + dx, z + dz));
			}
		}
		return new BlockPos(x, top, z);
	}

	private static double rough(IntBinaryOperator height, int sea, BlockPos base) {
		int low = Integer.MAX_VALUE;
		for (int dx = -8; dx <= 8; dx += 8) {
			for (int dz = -8; dz <= 8; dz += 8) {
				low = Math.min(low, height.applyAsInt(base.getX() + dx, base.getZ() + dz));
			}
		}
		return (base.getY() - low) * 2 + (low <= sea ? 60 : 0);
	}

	private static List<Stand> plain(IntBinaryOperator height, List<BlockPos> bases, RandomSource random) {
		List<Stand> stands = new ArrayList<>();
		for (int i = 0; i < bases.size(); i++) {
			stands.add(new Stand(bases.get(i), 0, LOW + random.nextInt(3),
					Parts.door(height, bases.get(i), Direction.WEST, 18, random)));
		}
		return stands;
	}

	/** Поднять настилы так, чтобы все пары видели друг друга. null - гора выше любой вышки. */
	private static List<Stand> raise(IntBinaryOperator height, List<BlockPos> bases, RandomSource random) {
		List<Stand> stands = plain(height, bases, random);
		for (int round = 0; round <= HIGH - LOW; round++) {
			boolean clear = true;
			for (int i = 0; i < stands.size(); i++) {
				for (int j = i + 1; j < stands.size(); j++) {
					if (!sees(height, stands.get(i), stands.get(j))) {
						clear = false;
						// выше поднимается та, что стоит ниже
						int low = stands.get(i).eyes().getY() <= stands.get(j).eyes().getY() && stands.get(i).deck() < HIGH || stands.get(j).deck() >= HIGH ? i : j;
						Stand stand = stands.get(low);
						stands.set(low, new Stand(stand.pos(), stand.variant(), Math.min(HIGH, stand.deck() + 1), stand.turn()));
					}
				}
			}
			if (clear) {
				return stands;
			}
		}
		return null;
	}

	/** Прямая между кабинами идёт над землёй */
	public static boolean sees(IntBinaryOperator height, Stand a, Stand b) {
		BlockPos from = a.eyes();
		BlockPos to = b.eyes();
		int steps = 22;
		for (int i = 2; i < steps - 1; i++) {
			double t = i / (double) steps;
			int x = (int) Math.round(from.getX() + (to.getX() - from.getX()) * t);
			int z = (int) Math.round(from.getZ() + (to.getZ() - from.getZ()) * t);
			if (height.applyAsInt(x, z) + CLEAR > from.getY() + (to.getY() - from.getY()) * t) {
				return false;
			}
		}
		return true;
	}
}
