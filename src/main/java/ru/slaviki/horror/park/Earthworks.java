package ru.slaviki.horror.park;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import ru.slaviki.horror.park.Atlas.Way;
import ru.slaviki.horror.park.build.Street;

/**
 * Земляные работы до построек и деревьев: площадки посёлков точно на своей высоте, полотно дорог, насыпи и выемки, мосты,
 * лёд на озере и реке. Каждая колонка считается сама по себе, поэтому швов между кусками мира нет.
 */
public final class Earthworks extends Feature<NoneFeatureConfiguration> {
	public Earthworks() {
		super(NoneFeatureConfiguration.CODEC);
	}

	@Override
	public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
		if (!Atlas.on()) {
			return false;
		}
		WorldGenLevel level = context.level();
		int x0 = context.origin().getX() & ~15, z0 = context.origin().getZ() & ~15;
		if (!Land.inside(x0 + 8, z0 + 8)) {
			return false;
		}
		for (int x = x0; x < x0 + 16; x++) {
			for (int z = z0; z < z0 + 16; z++) {
				column(level, x, z);
			}
		}
		return true;
	}

	private static Place near(int x, int z) {
		Place best = Place.KEDROVKA;
		for (Place place : Place.values()) {
			if (Math.hypot(place.x - x, place.z - z) - place.radius < Math.hypot(best.x - x, best.z - z) - best.radius) {
				best = place;
			}
		}
		return best;
	}

	private static int top(WorldGenLevel level, int x, int z) {
		return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
	}

	private static void column(WorldGenLevel level, int x, int z) {
		if (Land.base(x, z) <= 0) {
			return;
		}
		double weight = Land.weight(x, z);
		int top = top(level, x, z);
		Stops.Stop stop = Stops.get().at(x, z, 2);
		Place place = Atlas.place(x, z);
		boolean water = Land.lake(x, z) < 1.02;
		if (stop != null && stop.place() == null) {
			level(level, x, z, top, stop.at().getY() - 1, Blocks.GRASS_BLOCK.defaultBlockState());
		} else if (place != null && Land.flat(place) && !(place == Place.ZAOZERYE && water)) {
			Street street = Atlas.street(place, x, z);
			BlockState cover = street == null ? Blocks.GRASS_BLOCK.defaultBlockState() : street.paved() ? asphalt(x, z) : packed(x, z);
			level(level, x, z, top, Land.pad(place, x, z), cover);
		}
		Roads.Spot spot = Roads.get().near(x + .5, z + .5, 5);
		// внутри посёлка главнее площадка: дорога на её высоте просто продолжает улицу
		if (spot != null && (place == null || !Land.flat(place))) {
			road(level, x, z, top, spot, weight);
		} else if (spot != null && spot.off() <= Roads.half(spot.road().way()) + .5 && (stop == null)) {
			level.setBlock(new BlockPos(x, Land.pad(place, x, z), z), cover(spot, x, z), 2);
		}
		// у дорог и посёлков провалы в пещеры засыпаны: на скорости их не видно
		int now = top(level, x, z);
		if (weight > .6 && !water && Land.river(x, z) > 30 && (Roads.get().near(x + .5, z + .5, 34) != null || Land.flat(near(x, z)) && Math.hypot(near(x, z).x - x, near(x, z).z - z) < near(x, z).radius + 40)) {
			int want = (int) Math.round(Roads.get().height(x, z));
			if (now < want - 3 && want > Land.SEA && (stop == null || stop.place() != null) && (spot == null || spot.y() - want < 4)) {
				level(level, x, z, now, want, Blocks.GRASS_BLOCK.defaultBlockState());
			}
		}
		if (top < Land.SEA && Land.frozen(x, z)) {
			ice(level, x, z, spot);
		}
	}

	/** Ровно на высоту to: лишнее срыть, яму засыпать, под ногами десять блоков настоящей земли, пещера не провалит */
	private static void level(WorldGenLevel level, int x, int z, int top, int to, BlockState cover) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, to, z);
		for (int y = Math.max(top, to) + 1; y > to; y--) {
			if (!level.getBlockState(at.setY(y)).isAir()) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
			}
		}
		level.setBlock(at.setY(to), cover, 2);
		for (int y = to - 1, deep = 0; y > level.getMinBuildHeight() && (deep < 9 || y > top); y--, deep++) {
			BlockState state = level.getBlockState(at.setY(y));
			if (deep > 60) {
				break;
			}
			if (!state.blocksMotion() || deep < 3) {
				level.setBlock(at, (deep < 3 ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), 2);
			}
		}
	}

	private static void road(WorldGenLevel level, int x, int z, int top, Roads.Spot spot, double weight) {
		Way way = spot.road().way();
		int half = Roads.half(way);
		if (way == Way.ICE) {
			return;
		}
		double y = spot.y();
		if (weight < .98) {
			// у базы земля старая: дорога ложится на неё как есть
			int ax = (int) Math.floor(x - spot.side() * -spot.uz()), az = (int) Math.floor(z - spot.side() * spot.ux());
			y = Land.lerp(weight, top(level, ax, az), y);
		}
		int to = (int) Math.round(y);
		double ground = Land.lerp(weight, top, Land.ground(x, z));
		boolean bridge = y - ground > 5 || y - ground > 2 && top < Land.SEA;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, to, z);
		if (bridge) {
			if (near(Place.MOST, x, z, 24)) {
				return;     // там стоит готовый мост
			}
			if (spot.off() <= half + 1.5) {
				bridge(level, x, z, to, spot, way, half);
			}
			return;
		}
		if (spot.off() <= half + .5) {
			level(level, x, z, top, to, cover(spot, x, z));
		} else if (spot.off() <= half + 4.5) {
			// обочина выходит к земле ступенями по блоку
			int step = (int) Math.ceil((spot.off() - half - .5) * (way == Way.PATH ? 1.4 : .9)), edge = Math.clamp(top, to - step, to + step);
			if (edge != top) {
				level(level, x, z, top, edge, Blocks.GRASS_BLOCK.defaultBlockState());
			} else if (spot.off() <= half + 1.5 && way.ordinal() <= 1 && mix(x, z) < 6) {
				level.setBlock(at.setY(top), Blocks.GRAVEL.defaultBlockState(), 2);
			}
		}
	}

	/** Там, где дорога идёт сквозь стену города, в стене проезд */
	public static void gateway(WorldGenLevel level, net.minecraft.world.level.levelgen.structure.BoundingBox chunk, net.minecraft.world.level.levelgen.structure.BoundingBox piece, int floor) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = Math.max(chunk.minX(), piece.minX()); x <= Math.min(chunk.maxX(), piece.maxX()); x++) {
			for (int z = Math.max(chunk.minZ(), piece.minZ()); z <= Math.min(chunk.maxZ(), piece.maxZ()); z++) {
				Roads.Spot spot = Roads.get().near(x + .5, z + .5, 2);
				for (int y = floor; spot != null && y <= piece.maxY(); y++) {
					level.setBlock(at.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
	}

	static boolean near(Place place, int x, int z, int reach) {
		return Math.abs(x - place.x) <= reach && Math.abs(z - place.z) <= 12;
	}

	/** Простой мост: балки, настил, перила, опоры через десять блоков */
	private static void bridge(WorldGenLevel level, int x, int z, int to, Roads.Spot spot, Way way, int half) {
		boolean stone = way == Way.HIGHWAY;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, to, z);
		for (int up = 1; up < 5; up++) {
			if (!level.getBlockState(at.setY(to + up)).isAir()) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
			}
		}
		boolean edge = spot.off() > half + .5;
		level.setBlock(at.setY(to), stone ? edge ? Blocks.SMOOTH_STONE.defaultBlockState() : asphalt(x, z) : (edge ? Blocks.STRIPPED_SPRUCE_WOOD : mix(x, z) < 8 ? Blocks.SPRUCE_PLANKS : Blocks.DARK_OAK_PLANKS).defaultBlockState(), 2);
		level.setBlock(at.setY(to - 1), (stone ? Blocks.ANDESITE : Blocks.SPRUCE_WOOD).defaultBlockState(), 2);
		if (edge) {
			level.setBlock(at.setY(to + 1), (stone ? Blocks.STONE_BRICK_WALL : Blocks.SPRUCE_FENCE).defaultBlockState(), 2);
			level.getChunk(at).markPosForPostprocessing(at.immutable());
			if (Math.floorMod((int) spot.along(), 10) < (stone ? 2 : 1)) {
				for (int y = to - 2; y > level.getMinBuildHeight() && y > to - 46; y--) {
					BlockState state = level.getBlockState(at.setY(y));
					if (state.blocksMotion() && !state.is(Blocks.ICE) && state.getFluidState().isEmpty()) {
						break;
					}
					level.setBlock(at, (stone ? Blocks.STONE_BRICKS : Blocks.SPRUCE_LOG).defaultBlockState(), 2);
				}
			}
		}
	}

	private static void ice(WorldGenLevel level, int x, int z, Roads.Spot spot) {
		BlockPos at = new BlockPos(x, Land.SEA - 1, z);
		if (!level.getBlockState(at).is(Blocks.WATER)) {
			return;
		}
		boolean track = spot != null && spot.road().way() == Way.ICE && spot.off() <= 2.5;
		double flow = Land.noise(x, z, 18, 51) + .5 * Land.noise(x, z, 7, 52);
		// зимник держит всё, на реке местами тонкий лёд
		level.setBlock(at, (track || flow > -.1 ? Blocks.PACKED_ICE : Blocks.ICE).defaultBlockState(), 2);
		if (track) {
			level.setBlock(at.below(), Blocks.PACKED_ICE.defaultBlockState(), 2);
		}
	}

	// ---------- чем покрыто ----------

	static int mix(int x, int z) {
		long h = x * 734287L + z * 912931L;
		return (int) Math.floorMod((h ^ h >> 7) * 31 + (h >> 3), 10L);
	}

	static BlockState asphalt(int x, int z) {
		int roll = mix(x, z);
		double worn = Land.noise(x, z, 24, 53);
		return (worn > .5 && roll < 4 ? Blocks.GRAVEL : roll < 7 ? Blocks.GRAY_CONCRETE : roll < 9 ? Blocks.GRAY_CONCRETE_POWDER : Blocks.DEEPSLATE_TILES).defaultBlockState();
	}

	private static BlockState packed(int x, int z) {
		int roll = mix(x, z);
		return (roll < 5 ? Blocks.SNOW_BLOCK : roll < 7 ? Blocks.COARSE_DIRT : roll < 9 ? Blocks.PACKED_MUD : Blocks.GRAVEL).defaultBlockState();
	}

	private static BlockState cover(Roads.Spot spot, int x, int z) {
		double side = Math.abs(spot.side());
		int roll = mix(x, z), along = (int) spot.along();
		return switch (spot.road().way()) {
			case HIGHWAY -> {
				if (side < .55 && Math.floorMod(along, 9) < 4) {
					yield (roll < 8 ? Blocks.WHITE_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState();
				}
				yield side > 2.55 && side < 3.5 && roll < 7 ? Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState() : asphalt(x, z);
			}
			case DIRT -> rut(side) ? (roll < 7 ? Blocks.PACKED_MUD : Blocks.COARSE_DIRT).defaultBlockState()
					: (roll < 4 ? Blocks.COARSE_DIRT : roll < 6 ? Blocks.GRAVEL : roll < 8 ? Blocks.DIRT : Blocks.ROOTED_DIRT).defaultBlockState();
			case FOREST -> side > .5 ? (roll < 6 ? Blocks.COARSE_DIRT : roll < 8 ? Blocks.PACKED_MUD : Blocks.PODZOL).defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
			default -> (roll < 5 ? Blocks.DIRT_PATH : roll < 8 ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK).defaultBlockState();
		};
	}

	/** Колея от колёс */
	static boolean rut(double side) {
		return side > .6 && side < 1.7;
	}

	/**
	 * Сколько снега на колонке дороги: колеи чище, посередине и по краям больше, местами занос, который расчищает снегоуборщик,
	 * вдоль обочины вал от плуга. -1 - решает обычный снег.
	 */
	public static int snow(int x, int z) {
		if (!Atlas.on() || !Land.inside(x, z)) {
			return -1;
		}
		Roads.Spot spot = Roads.get().near(x + .5, z + .5, 3);
		Place place = Atlas.place(x, z);
		Street street = place == null || !Land.flat(place) ? null : Atlas.street(place, x, z);
		if (street != null && (spot == null || spot.off() > Roads.half(spot.road().way()) + .5)) {
			double middle = Land.segment(x - place.x, z - place.z, street.x1(), street.z1(), street.x2(), street.z2());
			return middle > .8 && middle < 2.3 ? mix(x, z) < 2 ? 1 : 0 : 1 + mix(x, z) % 2;
		}
		if (spot == null) {
			return -1;
		}
		Way way = spot.road().way();
		int half = Roads.half(way);
		double side = spot.off(), drift = Land.noise(x, z, 74, 54);
		int roll = mix(x, z);
		if (way == Way.ICE) {
			return side < 2.5 ? roll < 2 ? 1 : 0 : 3;
		}
		if (side > half + .5) {
			return way.ordinal() > 1 ? -1 : side < half + 1.5 ? 4 + roll % 3 : side < half + 2.5 ? 6 + roll % 2 : 3;
		}
		int deep = drift > .6 ? 3 + (int) ((drift - .6) * 10) : 0;
		if (way == Way.HIGHWAY) {
			boolean wheel = side > .8 && side < 2.3;
			return deep > 0 ? Math.min(6, deep) : wheel ? roll < 1 ? 1 : 0 : roll < 5 ? 1 : 0;
		}
		return deep > 0 ? Math.min(5, deep) : rut(side) ? roll < 3 ? 1 : 0 : 1 + roll % 2;
	}

	/** Смотрит ли верх блока вверх целиком: на таком лежит снег */
	static boolean solid(WorldGenLevel level, BlockPos at) {
		return Block.isFaceFull(level.getBlockState(at).getCollisionShape(level, at), Direction.UP);
	}
}
