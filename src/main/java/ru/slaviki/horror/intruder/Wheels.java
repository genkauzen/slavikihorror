package ru.slaviki.horror.intruder;

import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Всё, что Intruder знает о технике и смертельном морозе. Сами машины и погода живут в других частях: они отвечают через {@link Source}.
 * Пока источник не подключён, машин для него нет и сцены с ними не выпадают.
 */
public final class Wheels {
	/** Машина его глазами. key - ключ вставлен, fuel - литры */
	public record Car(Entity body, String kind, int seats, boolean cab, boolean key, boolean engine, boolean lights, double fuel) {
		public boolean empty() {
			return body.getPassengers().isEmpty();
		}

		public Vec3 at() {
			return body.position();
		}

		/** Куда смотрит капот */
		public Vec3 forward() {
			return Vec3.directionFromRotation(0, body.getYRot());
		}

		/** Вправо от капота: там пассажирская дверь */
		public Vec3 right() {
			Vec3 on = forward();
			return new Vec3(-on.z, 0, on.x);
		}

		/** Заднее место: вправо, вверх, вперёд от середины. Он садится, сложившись, и не торчит сквозь крышу */
		Vec3 seat() {
			if (kind.equals("plow")) {
				return new Vec3(.71, .62, .55);      // там все три места в ряд
			}
			double back = body.getBbWidth() * .23;
			return cab ? new Vec3(back, Math.max(.1, body.getBbHeight() - 2), -back) : new Vec3(0, .6, -.83);
		}

		/** Куда смотреть, чтобы увидеть сидящего */
		Vec3 inside() {
			Vec3 seat = seat();
			return at().add(forward().scale(seat.z)).add(right().scale(seat.x)).add(0, seat.y + 1.3, 0);
		}
	}

	/** Чем отвечает другая часть. read - null, если это не машина (сани без места для него тоже) */
	public interface Source {
		default Car read(Entity entity) {
			return null;
		}

		/** Вынуть ключ. Пусто - ключа нет */
		default ItemStack takeKey(Entity car) {
			return ItemStack.EMPTY;
		}

		default void fuel(Entity car, double litres) {
		}

		/** Стоит ли смертельный мороз прямо сейчас */
		default boolean deadly(ServerLevel level) {
			return false;
		}
	}

	private static final Source NONE = new Source() {
	};
	private static Source source = NONE;

	private Wheels() {
	}

	/** null - отключить */
	public static void set(Source now) {
		source = now == null ? NONE : now;
	}

	/** Для тестов: вернуть, как было */
	static Source source() {
		return source;
	}

	/**
	 * Для снегоуборщика: зовёт отвал, пока опущен, каждый тик или реже. Сдвигает дерево, которое уронил Intruder, и поднимает тулуп из заноса.
	 * true - что-то убрал
	 */
	public static boolean plow(ServerLevel level, AABB blade) {
		return Props.plow(level, blade);
	}

	public static boolean deadly(ServerLevel level) {
		return source.deadly(level);
	}

	static Car read(Entity entity) {
		return entity == null || entity.isRemoved() ? null : source.read(entity);
	}

	/** В чём едет этот человек; null - идёт пешком */
	static Car ridden(ServerPlayer player) {
		return read(player.getVehicle());
	}

	static boolean drives(ServerPlayer player) {
		return ridden(player) != null && player.getVehicle().getFirstPassenger() == player;
	}

	static ItemStack takeKey(Car car) {
		return source.takeKey(car.body);
	}

	static void fuel(Car car, double litres) {
		source.fuel(car.body, litres);
	}

	/** Машины рядом, ближние первыми */
	static List<Car> near(ServerLevel level, Vec3 at, double radius) {
		if (source == NONE) {
			return List.of();
		}
		return level.getEntities((Entity) null, new AABB(at, at).inflate(radius), entity -> !(entity instanceof ServerPlayer) && entity.distanceToSqr(at) < radius * radius).stream()
				.map(Wheels::read).filter(java.util.Objects::nonNull).sorted(Comparator.comparingDouble(car -> car.at().distanceToSqr(at))).toList();
	}

	/** Земля у двери: side 1 - пассажирская, -1 - водительская. null - там не встать */
	static Vec3 door(ServerLevel level, Car car, int side) {
		for (double out : new double[]{.9, 1.3, .6}) {
			for (double along : new double[]{0, -.7, .7}) {
				Vec3 at = car.at().add(car.right().scale(side * (car.body.getBbWidth() / 2 + out))).add(car.forward().scale(along));
				for (int up = 1; up >= -2; up--) {
					BlockPos feet = BlockPos.containing(at.x, car.at().y + up, at.z);
					if (Sight.standable(level, feet)) {
						return Vec3.atBottomCenterOf(feet);
					}
				}
			}
		}
		return null;
	}

	/** Скорость по настоящим сдвигам: у машины, которую ведёт игрок, своей на сервере нет */
	static final class Meter {
		private Vec3 last;
		private double speed;
		private Vec3 way = Vec3.ZERO;
		private int still;

		void tick(Vec3 at) {
			if (last != null) {
				Vec3 step = at.subtract(last).multiply(1, 0, 1);
				speed += (step.length() - speed) * .25;
				still = step.lengthSqr() < .0009 ? still + 1 : 0;
				if (step.lengthSqr() > .0025) {
					way = step.normalize();
				}
			}
			last = at;
		}

		double speed() {
			return speed;
		}

		/** Сколько тиков стоит */
		int still() {
			return still;
		}

		Vec3 way() {
			return way;
		}
	}
}
