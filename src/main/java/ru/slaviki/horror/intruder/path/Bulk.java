package ru.slaviki.horror.intruder.path;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Машины, что стоят рядом. Сквозь них не пройти, а поиск дороги видит одни блоки и вёл бы его прямо в борт.
 * Та, к которой или в которую он идёт, не считается: иначе дороги к цели не найдётся вовсе.
 */
public record Bulk(List<AABB> boxes, BlockPos from) {
	public static final Bulk NONE = new Bulk(List.of(), BlockPos.ZERO);
	private static final double HALF = .29, TALL = 1.9;

	public static Bulk around(ServerLevel level, Vec3 me, double radius, Vec3 goal) {
		List<AABB> boxes = level.getEntities((Entity) null, AABB.ofSize(me, radius * 2, 32, radius * 2), e -> e.canBeCollidedWith() && !(e instanceof LivingEntity)).stream()
				.map(Entity::getBoundingBox).filter(box -> !box.inflate(.1, .5, .1).contains(goal)).toList();
		return boxes.isEmpty() ? NONE : new Bulk(boxes, BlockPos.containing(me));
	}

	/** Телу посередине этой клетки мешает борт. Клетка, где он уже стоит, свободна всегда */
	public boolean fills(int x, int y, int z) {
		return !boxes.isEmpty() && !(x == from.getX() && z == from.getZ()) && fills(x + .5, y, z + .5);
	}

	public boolean fills(double x, double y, double z) {
		for (AABB box : boxes) {
			if (box.intersects(x - HALF, y + .6, z - HALF, x + HALF, y + TALL, z + HALF)) {
				return true;
			}
		}
		return false;
	}
}
