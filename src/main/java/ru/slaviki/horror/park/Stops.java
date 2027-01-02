package ru.slaviki.horror.park;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import ru.slaviki.horror.park.Atlas.Way;
import ru.slaviki.horror.park.build.Kit;
import ru.slaviki.horror.park.build.Kits;
import ru.slaviki.horror.park.build.Lot;
import ru.slaviki.horror.story.build.Builds;
import ru.slaviki.horror.story.build.Plan;

/** Все постройки парка: дворы посёлков и малые места у дорог. Список считается один раз и всегда одинаков. */
public final class Stops {
	/** Одна постройка: чертёж, середина на земле, поворот. place - посёлок или null, если стоит у дороги */
	public record Stop(String kind, BlockPos at, Rotation turn, Place place, long seed, BoundingBox box) {
		public Plan plan() {
			return Builds.make(kind, 0, 0, seed, (x, z) -> {
				BlockPos pos = new BlockPos(x, 0, z).rotate(turn).offset(at);
				return height(pos.getX(), pos.getZ()) - at.getY();
			}).turn(turn);
		}

		/** Первый свободный блок над землёй в колонке: земля под постройками выровнена и известна заранее */
		public int height(int x, int z) {
			return place != null && Land.flat(place) ? Land.pad(place, x, z) + 1 : place != null ? Math.max(Land.SEA, (int) Math.round(Roads.get().height(x, z)) + 1) : at.getY();
		}
	}

	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("slavikihorror/park");
	/** Через сколько блоков дороги стоит следующее малое место и сколько дороги у посёлков оставить пустой */
	private static final int GAP = 290, NEAR = 130;

	private static volatile Stops made;
	private final List<Stop> all = new ArrayList<>();
	private final Map<Long, List<Stop>> chunks = new HashMap<>();
	private final Map<Long, List<Stop>> around = new HashMap<>();

	public static Stops get() {
		Stops stops = made;
		if (stops == null) {
			synchronized (Stops.class) {
				stops = made;
				if (stops == null) {
					made = stops = new Stops();
				}
			}
		}
		return stops;
	}

	/** Список уже посчитан: пока он считается, земля спрашивается без дворов у дорог */
	static boolean ready() {
		return made != null;
	}

	static void forget() {
		made = null;
	}

	public List<Stop> all() {
		return all;
	}

	/** Постройки, чья середина в этом куске мира */
	public List<Stop> in(ChunkPos chunk) {
		return chunks.getOrDefault(chunk.toLong(), List.of());
	}

	/** Постройка, которая стоит на точке или ближе pad блоков от неё (до 16); null - свободно */
	public Stop at(int x, int z, int pad) {
		for (Stop stop : around.getOrDefault(ChunkPos.asLong(x >> 4, z >> 4), List.of())) {
			if (x >= stop.box.minX() - pad && x <= stop.box.maxX() + pad && z >= stop.box.minZ() - pad && z <= stop.box.maxZ() + pad) {
				return stop;
			}
		}
		return null;
	}

	private Stops() {
		Map<String, BoundingBox> sizes = new HashMap<>();
		for (Kit kit : Kits.all()) {
			kit.lots().forEach((place, lots) -> {
				int i = 0;
				for (Lot lot : lots) {
					int x = place.x + lot.dx(), z = place.z + lot.dz();
					int y = Land.flat(place) ? Land.pad(place, x, z) + 1 : (int) Math.round(Land.level(place)) + 1;
					// домики на льду стоят на льду
					if (place == Place.ZAOZERYE && Land.lake(x, z) < 1) {
						y = Land.SEA;
					}
					put(lot.kind(), new BlockPos(x, y, z), lot.turn(), place, place.ordinal() * 1000L + i++, sizes);
				}
			});
		}
		List<String> kinds = Kits.all().stream().flatMap(kit -> kit.roadside().stream()).toList();
		if (kinds.isEmpty()) {
			return;
		}
		int next = 0;
		for (Roads.Road road : Roads.get().all()) {
			if (road.way() == Way.PATH || road.way() == Way.ICE) {
				continue;
			}
			double from = NEAR + Math.floorMod(next * 97, 120);
			for (int i = 1; i < road.dots().size(); i++) {
				Roads.Dot dot = road.dots().get(i), was = road.dots().get(i - 1);
				if (dot.along() < from || dot.along() > road.length() - NEAR) {
					continue;
				}
				double ux = (dot.x() - was.x()), uz = (dot.z() - was.z()), len = Math.hypot(ux, uz);
				for (int side = next % 2 == 0 ? 1 : -1, t = 0; t < 2; t++, side = -side) {
					if (beside(kinds.get(next % kinds.size()), dot, -uz / len * side, ux / len * side, road.way(), sizes, next)) {
						next++;
						from = dot.along() + GAP + Math.floorMod(next * 61, 140);
						break;
					}
				}
			}
		}
	}

	/** Поставить у дороги, если там ровно, сухо и свободно. nx, nz - в сторону от дороги */
	private boolean beside(String kind, Roads.Dot dot, double nx, double nz, Way way, Map<String, BoundingBox> sizes, int number) {
		// вход на юг (+z) должен смотреть на дорогу, то есть против nx, nz
		Rotation turn = Math.abs(nx) > Math.abs(nz) ? nx > 0 ? Rotation.CLOCKWISE_90 : Rotation.COUNTERCLOCKWISE_90 : nz > 0 ? Rotation.CLOCKWISE_180 : Rotation.NONE;
		BoundingBox size = size(kind, sizes);
		if (size.maxX() < size.minX()) {
			return false;
		}
		double off = Roads.half(way) + 5 + Math.max(Math.abs(size.maxZ()), 3);
		int x = (int) Math.round(dot.x() + nx * off), z = (int) Math.round(dot.z() + nz * off), half = Math.max(size.getXSpan(), size.getZSpan()) / 2 + 2;
		int y = (int) Math.round(dot.y());
		if (Land.weight(x, z) < .99 || Land.river(x, z) < 50 + half || Land.lake(x, z) < 1.3) {
			return false;
		}
		for (int dx = -half; dx <= half; dx += half) {
			for (int dz = -half; dz <= half; dz += half) {
				Roads.Spot spot = Roads.get().near(x + dx, z + dz, 2);
				if (Math.abs(Land.ground(x + dx, z + dz) - y) > 5 || spot != null && spot.off() < Roads.half(spot.road().way()) + 1 || Atlas.place(x + dx, z + dz) != null || at(x + dx, z + dz, 12) != null) {
					return false;
				}
			}
		}
		put(kind, new BlockPos(x, y + 1, z), turn, null, 900_000L + number, sizes);
		return true;
	}

	private static BoundingBox size(String kind, Map<String, BoundingBox> sizes) {
		return sizes.computeIfAbsent(kind, k -> {
			try {
				return Builds.make(k, 0, 0, 1, (x, z) -> 0).box(BlockPos.ZERO);
			} catch (RuntimeException e) {
				// один плохой чертёж не должен закрыть весь мир
				LOG.error("Чертёж {} не строится, место останется пустым", k, e);
				return new BoundingBox(0, 0, 0, -1, -1, -1);
			}
		});
	}

	private void put(String kind, BlockPos at, Rotation turn, Place place, long seed, Map<String, BoundingBox> sizes) {
		BoundingBox size = size(kind, sizes);
		if (size.maxX() < size.minX()) {
			return;
		}
		BoundingBox box = BoundingBox.fromCorners(new BlockPos(size.minX(), 0, size.minZ()).rotate(turn).offset(at), new BlockPos(size.maxX(), size.maxY(), size.maxZ()).rotate(turn).offset(at));
		Stop stop = new Stop(kind, at, turn, place, seed, box);
		all.add(stop);
		chunks.computeIfAbsent(new ChunkPos(at).toLong(), k -> new ArrayList<>()).add(stop);
		for (int cx = box.minX() - 16 >> 4; cx <= box.maxX() + 16 >> 4; cx++) {
			for (int cz = box.minZ() - 16 >> 4; cz <= box.maxZ() + 16 >> 4; cz++) {
				around.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> new ArrayList<>()).add(stop);
			}
		}
	}
}
