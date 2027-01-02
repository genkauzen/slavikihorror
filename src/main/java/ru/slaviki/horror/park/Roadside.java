package ru.slaviki.horror.park;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import ru.slaviki.horror.park.Atlas.Way;
import ru.slaviki.horror.park.build.Street;
import ru.slaviki.horror.story.StoryInit;

/** Всё, что стоит вдоль дорог: столбики, фонари, столбы линии, вешки троп, указатели у развилок. Ставится после деревьев. */
public final class Roadside extends Feature<NoneFeatureConfiguration> {
	public Roadside() {
		super(NoneFeatureConfiguration.CODEC);
	}

	@Override
	public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
		if (!Atlas.on()) {
			return false;
		}
		WorldGenLevel level = context.level();
		ChunkPos chunk = new ChunkPos(context.origin());
		int mx = chunk.getMiddleBlockX(), mz = chunk.getMiddleBlockZ();
		if (!Land.inside(mx, mz)) {
			return false;
		}
		clear(level, chunk);
		for (Roads.Road road : Roads.get().all()) {
			for (int i = 1; i < road.dots().size() - 1; i++) {
				Roads.Dot dot = road.dots().get(i);
				if (Math.abs(dot.x() - mx) > 24 || Math.abs(dot.z() - mz) > 24) {
					continue;
				}
				Roads.Dot next = road.dots().get(i + 1);
				double len = Math.hypot(next.x() - dot.x(), next.z() - dot.z());
				if (len > .5) {
					beside(level, chunk, road, i, dot, (next.x() - dot.x()) / len, (next.z() - dot.z()) / len);
				}
			}
		}
		for (Place place : Place.values()) {
			if (Math.hypot(place.x - mx, place.z - mz) < place.radius + 24) {
				streets(level, chunk, place);
			}
		}
		for (Crossings.Post post : Crossings.in(chunk)) {
			BlockPos at = ground(level, post.x(), post.z());
			if (free(level, at)) {
				level.setBlock(at, ParkInit.SIGN.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, post.facing()), 2);
				if (level.getBlockEntity(at) instanceof SignEntity sign) {
					sign.set(post.lines());
				}
			}
		}
		return true;
	}

	private static BlockPos ground(WorldGenLevel level, int x, int z) {
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	private static boolean free(WorldGenLevel level, BlockPos at) {
		return level.getBlockState(at).canBeReplaced() && level.getFluidState(at).isEmpty() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)
				&& !level.getBlockState(at.below()).is(BlockTags.LOGS);
	}

	/** Ветки над полотном: кроны соседних кусков мира могли нависнуть */
	private static void clear(WorldGenLevel level, ChunkPos chunk) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
			for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
				Roads.Spot spot = Roads.get().near(x + .5, z + .5, 1.5);
				if (spot == null || spot.road().way() == Way.ICE) {
					continue;
				}
				int from = (int) Math.round(spot.y()) + 1;
				for (int y = from; y < from + 7; y++) {
					BlockState state = level.getBlockState(at.set(x, y, z));
					if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.canBeReplaced() && !state.isAir() && state.getFluidState().isEmpty()) {
						level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
	}

	private static void beside(WorldGenLevel level, ChunkPos chunk, Roads.Road road, int i, Roads.Dot dot, double ux, double uz) {
		Way way = road.way();
		int half = Roads.half(way);
		Place in = Atlas.place((int) dot.x(), (int) dot.z());
		if (in != null && Land.flat(in)) {
			return;
		}
		double base = Land.base(dot.x(), dot.z());
		switch (way) {
			case HIGHWAY -> {
				if (i % 4 == 0) {
					for (int side = -1; side <= 1; side += 2) {
						single(level, chunk, dot, ux, uz, side * (half + 1.9), ParkInit.POST.defaultBlockState());
					}
				}
				// у посёлков трасса освещена
				if (i % 5 == 2 && lit(dot)) {
					lamp(level, chunk, dot, ux, uz, i % 10 == 2 ? half + 2.9 : -half - 2.9);
				}
			}
			case DIRT -> {
				if (i % 6 == 1) {
					pole(level, chunk, dot, ux, uz, half + 4.5);
				}
				if (i % 9 == 4) {
					single(level, chunk, dot, ux, uz, -half - 1.9, ParkInit.POST.defaultBlockState());
				}
			}
			case ICE -> {
				if (i % 3 == 0) {
					single(level, chunk, dot, ux, uz, (i % 2 == 0 ? 1 : -1) * (half + 1.5), Blocks.SPRUCE_FENCE.defaultBlockState());
				}
			}
			default -> {
				// вешка через две точки: по таким тропам ходит и он
				if (i % 2 == 0 && base > 6) {
					single(level, chunk, dot, ux, uz, half + 1.4, StoryInit.WAYMARK.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.getNearest(ux, 0, uz)));
				}
			}
		}
	}

	private static boolean lit(Roads.Dot dot) {
		for (Place place : Place.values()) {
			if (Math.hypot(place.x - dot.x(), place.z - dot.z()) < place.radius + 110) {
				return true;
			}
		}
		return false;
	}

	private static void single(WorldGenLevel level, ChunkPos chunk, Roads.Dot dot, double ux, double uz, double side, BlockState state) {
		int x = (int) Math.floor(dot.x() - uz * side), z = (int) Math.floor(dot.z() + ux * side);
		if (x >> 4 != chunk.x || z >> 4 != chunk.z || Stops.get().at(x, z, 1) != null) {
			return;
		}
		Roads.Spot spot = Roads.get().near(x + .5, z + .5, 1);
		if (spot != null && spot.off() <= Roads.half(spot.road().way()) + .7) {
			return;     // встал бы посреди другой дороги
		}
		BlockPos at = ground(level, x, z);
		if (free(level, at)) {
			level.setBlock(at, state, 2);
		}
	}

	/** Фонарь: столб в пять блоков и плечо к дороге. Часть давно не горит */
	private static void lamp(WorldGenLevel level, ChunkPos chunk, Roads.Dot dot, double ux, double uz, double side) {
		int x = (int) Math.floor(dot.x() - uz * side), z = (int) Math.floor(dot.z() + ux * side);
		Direction to = Direction.getNearest(uz * Math.signum(side), 0, -ux * Math.signum(side));
		lantern(level, chunk, x, z, to, Earthworks.mix(x, z) < 5);
	}

	private static void lantern(WorldGenLevel level, ChunkPos chunk, int x, int z, Direction to, boolean lit) {
		if (x >> 4 != chunk.x || z >> 4 != chunk.z || Stops.get().at(x, z, 1) != null) {
			return;
		}
		BlockPos at = ground(level, x, z);
		if (!free(level, at)) {
			return;
		}
		for (int up = 0; up < 5; up++) {
			level.setBlock(at.above(up), ParkInit.POLE.defaultBlockState(), 2);
		}
		level.setBlock(at.above(5), ParkInit.LAMP.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, to).setValue(LampBlock.LIT, lit), 2);
	}

	/** Столб линии: бревно с перекладиной. Провода рисует клиент */
	private static void pole(WorldGenLevel level, ChunkPos chunk, Roads.Dot dot, double ux, double uz, double side) {
		int x = (int) Math.floor(dot.x() - uz * side), z = (int) Math.floor(dot.z() + ux * side);
		if (x >> 4 != chunk.x || z >> 4 != chunk.z || Stops.get().at(x, z, 2) != null) {
			return;
		}
		Roads.Spot spot = Roads.get().near(x + .5, z + .5, 3);
		BlockPos at = ground(level, x, z);
		if (spot != null && spot.off() < Roads.half(spot.road().way()) + 1.5 || !free(level, at)) {
			return;
		}
		for (int up = 0; up < 7; up++) {
			level.setBlock(at.above(up), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), 2);
		}
		Direction.Axis across = Math.abs(ux) > Math.abs(uz) ? Direction.Axis.Z : Direction.Axis.X;
		for (int s = -1; s <= 1; s += 2) {
			level.setBlock(at.above(6).relative(across, s), Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState().setValue(RotatedPillarBlock.AXIS, across), 2);
		}
	}

	/** Фонари на улицах посёлков через пятнадцать блоков, по очереди с двух сторон */
	private static void streets(WorldGenLevel level, ChunkPos chunk, Place place) {
		for (Street street : Atlas.streets(place)) {
			double dx = street.x2() - street.x1(), dz = street.z2() - street.z1(), len = Math.hypot(dx, dz);
			for (int step = 7, n = 0; step < len; step += 15, n++) {
				int side = n % 2 == 0 ? 1 : -1;
				double off = street.wide() / 2.0 + 1.2;
				int x = (int) Math.floor(place.x + street.x1() + dx / len * step - dz / len * off * side), z = (int) Math.floor(place.z + street.z1() + dz / len * step + dx / len * off * side);
				if (Atlas.street(place, x, z) == null) {
					lantern(level, chunk, x, z, Direction.getNearest(dz * side, 0, -dx * side), Earthworks.mix(x, z) < (place == Place.REZIDENCIYA ? 10 : place == Place.KEDROVKA ? 6 : 3));
				}
			}
		}
	}
}
