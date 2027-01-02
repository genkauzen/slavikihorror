package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Land;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.park.Roads;
import ru.slaviki.horror.park.Stops;

/** Дороги и посёлки второй главы: где они и что на них впереди. Спрашивает у карты парка, тесты подставляют свою */
final class Ways {
	/** Ближайшая точка дороги: axis - середина полотна, along - курс, off - сколько от середины до того, кто спросил, half - полуширина */
	record Lane(Atlas.Way way, String name, Vec3 axis, Vec3 along, double off, double half) {
		/** Место сбоку: side 1 - справа по ходу, extra - сколько блоков от края полотна */
		Vec3 beside(int side, double extra) {
			return axis.add(new Vec3(-along.z, 0, along.x).scale(side * (half + extra)));
		}

		private Lane turned(Vec3 way) {
			return along.dot(way) < 0 ? new Lane(this.way, name, axis, along.scale(-1), off, half) : this;
		}

		boolean drives() {
			return way != Atlas.Way.PATH;
		}
	}

	/** Откуда он это знает */
	interface Source {
		/** Парк это или база и обычный мир */
		boolean park(double x, double z);

		/** Дорога не дальше reach блоков от края полотна; null - нет */
		Lane lane(double x, double z, double reach);

		Place place(int x, int z);

		/** Где стоят дома посёлка */
		List<BoundingBox> houses(Place place);

		/** Громкоговорители на столбах */
		List<BlockPos> speakers(ServerLevel level, Place place);
	}

	private static final Source ATLAS = new Source() {
		@Override
		public boolean park(double x, double z) {
			return Atlas.on() && Land.inside(x, z);
		}

		@Override
		public Lane lane(double x, double z, double reach) {
			Roads.Spot spot = Atlas.on() ? Roads.get().near(x, z, reach) : null;
			if (spot == null) {
				return null;
			}
			Vec3 axis = new Vec3(x + spot.side() * spot.uz(), spot.y() + 1, z - spot.side() * spot.ux());
			return new Lane(spot.road().way(), spot.road().from() + "-" + spot.road().to(), axis, new Vec3(spot.ux(), 0, spot.uz()), spot.off(), Roads.half(spot.road().way()) + .5);
		}

		@Override
		public Place place(int x, int z) {
			return Atlas.on() ? Atlas.place(x, z) : null;
		}

		@Override
		public List<BoundingBox> houses(Place place) {
			return Stops.get().all().stream().filter(stop -> stop.place() == place).map(Stops.Stop::box).toList();
		}

		@Override
		public List<BlockPos> speakers(ServerLevel level, Place place) {
			List<BlockPos> marked = Atlas.marks(level, place, "speaker");
			return marked.isEmpty() ? List.of(Atlas.at(level, place).above(7)) : marked;
		}
	};
	static Source source = ATLAS;

	private Ways() {
	}

	/** Для тестов. null - снова настоящая карта */
	static void use(Source now) {
		source = now == null ? ATLAS : now;
	}

	/** Есть ли в этом мире вторая глава */
	static boolean awake() {
		return source != ATLAS || Atlas.on();
	}

	/** Парк вне базы, и рядом дорога или посёлок: только здесь живут сцены второй главы */
	static boolean open(ServerPlayer player) {
		return source.park(player.getX(), player.getZ()) && (place(player.position()) != null || lane(player.position(), 24) != null);
	}

	static boolean park(Vec3 at) {
		return source.park(at.x, at.z);
	}

	static Place place(Vec3 at) {
		return source.place((int) Math.floor(at.x), (int) Math.floor(at.z));
	}

	static Lane lane(Vec3 at, double reach) {
		return source.lane(at.x, at.z, reach);
	}

	/** Та же дорога через far блоков в сторону way. null - кончилась раньше */
	static Lane ahead(Vec3 from, Vec3 way, double far) {
		Lane now = lane(from, 8);
		if (now == null) {
			return null;
		}
		now = now.turned(way);
		for (double gone = 0; gone < far; gone += 5) {
			Vec3 on = now.axis.add(now.along.scale(Math.min(5, far - gone)));
			Lane next = lane(on, 6);
			if (next == null) {
				return null;
			}
			// на перекрёстке ближе оказывается чужая дорога поперёк: её проезжает прямо
			now = Math.abs(next.along.dot(now.along)) < .4 ? new Lane(now.way, now.name, on, now.along, now.off, now.half) : next.turned(now.along);
		}
		return now;
	}

	/** Земля в этой колонке, где он может встать; null - нельзя или участок спит */
	static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos column = BlockPos.containing(at);
		if (!level.isPositionEntityTicking(column)) {
			return null;
		}
		BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
		if (Math.abs(feet.getY() - at.y) >= 14) {
			return null;
		}
		// вдоль дорог лежит вал от плуга: на нём стоят сверху, а не внутри
		double snow = level.getBlockState(feet).is(net.minecraft.world.level.block.Blocks.SNOW) ? level.getBlockState(feet).getCollisionShape(level, feet).max(net.minecraft.core.Direction.Axis.Y) : 0;
		if (snow > 0 && level.getBlockState(feet.above()).isAir() && level.getBlockState(feet.above(2)).isAir()) {
			return new Vec3(at.x, feet.getY() + snow, at.z);
		}
		return Sight.standable(level, feet) ? new Vec3(at.x, feet.getY(), at.z) : null;
	}

	/** Откуда выйти к месту: сначала само место, если его никто не видит, потом из-за деревьев рядом */
	static List<Vec3> edges(ServerLevel level, Vec3 stage, double near) {
		List<Vec3> doors = new ArrayList<>();
		if (!Sight.anyoneSees(level, stage) && Sight.nearest(level, stage) > near) {
			doors.add(stage);
		}
		for (int i = 0; i < 3; i++) {
			Vec3 at = Stage.spot(level, stage, 5, 26, p -> Sight.nearest(level, p) < near * .8 || Sight.anyoneSees(level, p) ? 0 : 30 - p.distanceTo(stage));
			if (at != null) {
				doors.add(at);
			}
		}
		return doors;
	}
}
