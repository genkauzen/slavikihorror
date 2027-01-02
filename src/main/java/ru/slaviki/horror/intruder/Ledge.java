package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Край, за который можно ухватиться и подтянуться: карниз, уступ, следующая ступень крутой крыши.
 * Ищется по настоящим блокам, поэтому залезает и на плоскую крышу, и под свес, и на скат.
 */
public record Ledge(Vec3 foot, Vec3 grip, Vec3 top, Direction in) {
	/** Достаёт руками с земли */
	static final double REACH = 5.2;
	private static final int HIGHEST = 12;
	/** Ось тела висит на столько снаружи края */
	static final double OUT = .55;

	/** Идёт от точки внутрь и ищет первый край выше роста. null - не за что взяться. */
	public static Ledge find(ServerLevel level, BlockPos from, Direction in, int distance) {
		BlockPos ground = null;
		for (int i = 0; i <= distance; i++) {
			BlockPos column = from.relative(in, i);
			if (!ru.slaviki.horror.park.Atlas.live(level, column)) {
				return null;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (ground != null && top.getY() - ground.getY() >= 2) {
				return make(level, ground, top, in);
			}
			ground = Sight.standable(level, top) ? top : null;
		}
		return null;
	}

	/** Край ямы прямо над стоящим в ней, и под землёй тоже. Ближний по высоте. null - стены до потолка */
	public static Ledge above(ServerLevel level, BlockPos feet) {
		for (int up = 2; up <= HIGHEST; up++) {
			for (Direction in : Direction.Plane.HORIZONTAL) {
				Ledge ledge = make(level, feet, feet.relative(in).above(up), in);
				if (ledge != null) {
					return ledge;
				}
			}
		}
		return null;
	}

	private static Ledge make(ServerLevel level, BlockPos ground, BlockPos top, Direction in) {
		int high = top.getY() - ground.getY();
		if (high > HIGHEST || !Sight.standable(level, top)) {
			return null;
		}
		Vec3 inward = Vec3.atLowerCornerOf(in.getNormal());
		Vec3 grip = Vec3.atBottomCenterOf(top).subtract(inward.scale(.5));
		Vec3 foot = new Vec3(grip.x, ground.getY(), grip.z).subtract(inward.scale(OUT));
		// выше рук лезет по стене, значит стена должна быть; низкий край может быть и свесом
		for (int y = 0; high > REACH && y < high; y++) {
			BlockPos wall = top.below(high - y);
			if (!level.getBlockState(wall).isFaceSturdy(level, wall, in.getOpposite())) {
				return null;
			}
		}
		AABB shaft = new AABB(foot.x - .3, foot.y + .1, foot.z - .3, foot.x + .3, grip.y + 1.9, foot.z + .3);
		return level.noCollision(shaft) ? new Ledge(foot, grip, Vec3.atBottomCenterOf(top), in) : null;
	}
}
