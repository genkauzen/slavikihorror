package ru.slaviki.horror.home;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Геометрия шкафа для обеих сторон. Свои координаты: в блоках от угла управляющего, фасад на z=0, x вдоль фасада 0..2,
 * z вглубь 0..1. Левая дверца (side 0) у x=0, правая (side 1) у x=2. Дверцы выступают перед корпусом (z меньше нуля).
 */
public final class WardrobeSpace {
	/** Верх пола и низ верхней доски, в пикселях: внутри 30/16 = 1.875 блока */
	public static final double FLOOR = .5;
	public static final double CEILING = 30.5;
	/** Распахнутая дверца, градусов */
	public static final float WIDE = 88;
	/** Прикрыта настолько, что в щель не видно */
	public static final float HIDES = .3f;
	/** Меньше этого - твёрдая стенка */
	public static final float SOLID = .25f;
	/** Ширина створки, ось петли и середина толщины, в блоках */
	public static final double LEAF = 13.97 / 16;
	public static final double HINGE = 2.02 / 16;
	public static final double PLANE = -.25 / 16;

	private WardrobeSpace() {
	}

	public static Vec3 local(BlockPos base, Direction facing, Vec3 world) {
		double x = world.x - base.getX();
		double y = world.y - base.getY();
		double z = world.z - base.getZ();
		return switch (facing) {
			case SOUTH -> new Vec3(1 - x, y, 1 - z);
			case EAST -> new Vec3(z, y, 1 - x);
			case WEST -> new Vec3(1 - z, y, x);
			default -> new Vec3(x, y, z);
		};
	}

	public static Vec3 world(BlockPos base, Direction facing, Vec3 local) {
		double x = local.x;
		double z = local.z;
		Vec3 turned = switch (facing) {
			case SOUTH -> new Vec3(1 - x, local.y, 1 - z);
			case EAST -> new Vec3(1 - z, local.y, x);
			case WEST -> new Vec3(z, local.y, 1 - x);
			default -> local;
		};
		return turned.add(base.getX(), base.getY(), base.getZ());
	}

	/** Точка внутри проёма, за дверцами */
	public static boolean inside(BlockPos base, Direction facing, Vec3 world) {
		Vec3 p = local(base, facing, world);
		return p.x > HINGE && p.x < 2 - HINGE && p.z > 3 / 16.0 && p.z < 15 / 16.0 && p.y > -.05 && p.y < CEILING / 16;
	}

	/** Внутри проёма или на пороге перед ним: для щелчка по дверце изнутри */
	public static boolean nearInside(BlockPos base, Direction facing, Vec3 world) {
		Vec3 p = local(base, facing, world);
		return p.x > HINGE && p.x < 2 - HINGE && p.z > -.2 && p.z < 15 / 16.0 && p.y > -.05 && p.y < CEILING / 16;
	}

	/** Внутри вещью пользуются напрямую; двери берутся пустой рукой или с Shift. */
	public static boolean doorInput(boolean inside, boolean emptyHands, boolean shift) {
		return !inside || emptyHands || shift;
	}

	/** Куда смотрит свободный край от петли, в своих координатах (x, z) */
	private static Vec3 along(int side, float open) {
		double a = Math.toRadians(open * WIDE);
		return new Vec3((side == 0 ? 1 : -1) * Math.cos(a), 0, -Math.sin(a));
	}

	private static Vec3 hinge(int side) {
		return new Vec3(side == 0 ? HINGE : 2 - HINGE, 0, PLANE);
	}

	/** Середина створки в мире */
	public static Vec3 door(BlockPos base, Direction facing, int side, float open) {
		return world(base, facing, hinge(side).add(along(side, open).scale(LEAF / 2)).add(0, 1, 0));
	}

	/** Куда в мире движется свободный край, когда дверцу открывают */
	public static Vec3 opening(BlockPos base, Direction facing, int side, float open) {
		double a = Math.toRadians(open * WIDE);
		Vec3 tangent = new Vec3((side == 0 ? -1 : 1) * Math.sin(a), 0, -Math.cos(a));
		return world(base, facing, tangent).subtract(world(base, facing, Vec3.ZERO));
	}

	/** В какую половину проёма смотрят изнутри: 0 левая, 1 правая, -1 - вглубь шкафа */
	public static int half(BlockPos base, Direction facing, Vec3 eye, Vec3 look) {
		Vec3 from = local(base, facing, eye);
		Vec3 ray = local(base, facing, eye.add(look)).subtract(from);
		if (ray.z > -.1) {
			return -1;
		}
		return from.x - ray.x * from.z / ray.z < 1 ? 0 : 1;
	}

	/** Расстояние по лучу до створки, бесконечность - мимо */
	public static double hit(BlockPos base, Direction facing, int side, float open, Vec3 eye, Vec3 look, double reach) {
		Vec3 from = local(base, facing, eye);
		Vec3 ray = local(base, facing, eye.add(look)).subtract(from);
		Vec3 hinge = hinge(side);
		Vec3 along = along(side, open);
		double cross = ray.x * along.z - ray.z * along.x;
		if (Math.abs(cross) < 1e-6) {
			return Double.POSITIVE_INFINITY;
		}
		double dx = hinge.x - from.x;
		double dz = hinge.z - from.z;
		double t = (dx * along.z - dz * along.x) / cross;
		double s = (dx * ray.z - dz * ray.x) / cross;
		double y = from.y + ray.y * t;
		return t > 0 && t <= reach && s >= -.06 && s <= LEAF + .06 && y >= FLOOR / 16 - .05 && y <= CEILING / 16 + .05 ? t : Double.POSITIVE_INFINITY;
	}
}
