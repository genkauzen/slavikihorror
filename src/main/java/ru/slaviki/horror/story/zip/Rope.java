package ru.slaviki.horror.story.zip;

import java.util.function.IntBinaryOperator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Натянутый трос: одна и та же кривая для сервера, для рисунка и для чертежа */
public record Rope(Vec3 top, Vec3 end, double length, double sag) {
	/** Трос крепится выше верхней половины опоры, ноги седока - на столько ниже троса */
	public static final double HOOK = 1.6, HANG = 2.35;
	/** Дальше моток не дотянется */
	public static final double MOST = 96;

	/** from и to - верхние половины опор */
	public static Rope of(BlockPos from, BlockPos to) {
		Vec3 a = Vec3.atBottomCenterOf(from).add(0, HOOK, 0), b = Vec3.atBottomCenterOf(to).add(0, HOOK, 0);
		double length = a.distanceTo(b);
		// провисает, но нигде не идёт вверх: ролик не должен застрять в середине
		return new Rope(a, b, length, Math.max(0, Math.min(length * .03, (a.y - b.y) * .22)));
	}

	/** Точка троса на доле пути 0..1 */
	public Vec3 at(double part) {
		return top.lerp(end, part).add(0, -sag * 4 * part * (1 - part), 0);
	}

	/** Крутизна в этой точке: блоков вниз на блок пути */
	public double slope(double part) {
		return Math.max(0, (top.y - end.y + sag * 4 * (1 - 2 * part)) / length);
	}

	/** Наклона хватает, чтобы ролик катился сам */
	public static boolean steep(BlockPos from, BlockPos to) {
		int drop = from.getY() - to.getY();
		return drop >= 2 && drop >= Math.sqrt(from.distSqr(to)) * .07;
	}

	/**
	 * Самая длинная просека, над которой трос с опоры на foot (нижняя половина) идёт выше земли. height - первый свободный блок колонки,
	 * sea - ниже этого земли нет. 0 - в эту сторону не съехать.
	 */
	public static int fit(IntBinaryOperator height, int sea, BlockPos foot, Direction way, int... lengths) {
		for (int length : lengths) {
			BlockPos far = foot.relative(way, length);
			far = far.atY(height.applyAsInt(far.getX(), far.getZ()));
			int drop = foot.getY() - far.getY();
			if (far.getY() <= sea || drop < 5 || drop > length) {
				continue;
			}
			Rope rope = of(foot.above(), far.above());
			boolean clear = true;
			for (int step = 4; step < length - 2 && clear; step += 3) {
				clear = rope.at(step / (double) length).y - HANG - .4 > height.applyAsInt(foot.getX() + way.getStepX() * step, foot.getZ() + way.getStepZ() * step);
			}
			if (clear) {
				return length;
			}
		}
		return 0;
	}
}
