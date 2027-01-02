package ru.slaviki.horror.intruder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.home.ShutterBlock;

/** Дом глазами Intruder: не «что это за постройка», а где в ней окна и двери и откуда к ним подойти снаружи */
public final class House {
	private static final int SIDE = 16;
	private static final int UP = 12;
	private static final int MAX = 5000;

	public enum Kind { WINDOW, DOOR }

	/** out - наружу, floor - земля под окном снаружи */
	public record Opening(Kind kind, BlockPos pos, Direction out, int floor) {
		public Vec3 center() {
			return Vec3.atCenterOf(pos);
		}

		/** Снаружи закрыты ставни: не заглянуть и в стекло не постучать */
		public boolean shut(BlockGetter level) {
			return kind == Kind.WINDOW && shuttered(level, pos.relative(out));
		}

		/** То же, но на узком мостике не дальше его края */
		public Vec3 stand(net.minecraft.world.level.Level level, double away) {
			Vec3 far = stand(away);
			return Sight.standable(level, BlockPos.containing(far)) ? far : stand(.5);
		}

		/** Место у стены сбоку от окна, где изнутри его не видно вовсе. null - сбоку не встать */
		public Vec3 beside(net.minecraft.world.level.Level level, double away, boolean right) {
			Direction side = right ? out.getClockWise() : out.getCounterClockWise();
			for (int i = 1; i <= 4; i++) {
				if (Sight.seeThrough(level.getBlockState(pos.relative(side, i))) || level.getBlockState(pos.relative(side, i)).getCollisionShape(level, pos.relative(side, i)).isEmpty()) {
					continue;
				}
				Vec3 at = stand(away).add(Vec3.atLowerCornerOf(side.getNormal()).scale(i + .25));
				return Sight.standable(level, BlockPos.containing(at)) ? at : null;
			}
			return null;
		}

		/** Любая из двух сторон, случайная первой */
		public Vec3 beside(net.minecraft.world.level.Level level, double away) {
			boolean right = level.random.nextBoolean();
			Vec3 at = beside(level, away, right);
			return at != null ? at : beside(level, away, !right);
		}

		/** Куда смотрит, стоя у стены: прямо в неё, а не наискосок */
		public Vec3 facing(Vec3 from) {
			return from.subtract(Vec3.atLowerCornerOf(out.getNormal()).scale(3));
		}

		/** Где стоять снаружи, если от стены до тела away блоков */
		public Vec3 stand(double away) {
			return new Vec3(pos.getX() + .5 + out.getStepX() * (.5 + away), floor, pos.getZ() + .5 + out.getStepZ() * (.5 + away));
		}
	}

	private final LongOpenHashSet inside;
	public final AABB bounds;
	public final List<Opening> openings;
	public final long scanned;

	private House(LongOpenHashSet inside, AABB bounds, List<Opening> openings, long scanned) {
		this.inside = inside;
		this.bounds = bounds;
		this.openings = openings;
		this.scanned = scanned;
	}

	/** Двери и те окна, у которых ставни открыты прямо сейчас */
	public List<Opening> open(BlockGetter level) {
		return openings.stream().filter(one -> !one.shut(level)).toList();
	}

	private static boolean shuttered(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof ShutterBlock && !state.getValue(ShutterBlock.OPEN);
	}

	/**
	 * Видно ли снаружи, что внутри горит свет: 0 - темно, 1 - светятся окна, между ними - пробивается только в щели закрытых ставен.
	 * Любой свет: лампы, факелы, фонари. Огоньки приборов слабее и не в счёт.
	 */
	public float glow(ServerLevel level) {
		for (long at : inside) {
			BlockPos pos = BlockPos.of(at);
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && level.getBrightness(LightLayer.BLOCK, pos) > 6) {
				return openings.stream().anyMatch(one -> one.kind() == Kind.WINDOW && !one.shut(level)) ? 1 : .6f;
			}
		}
		return 0;
	}

	/** Кто встал на стол или кровать, тот всё ещё в комнате */
	public boolean contains(BlockPos pos) {
		return inside.contains(pos.asLong()) || inside.contains(pos.above().asLong());
	}

	/** Обход идёт порциями, чтобы сервер не заметил */
	public static final class Scan {
		private record Hole(Kind kind, BlockPos pos, Direction dir) {
		}

		private final ServerLevel level;
		private final BlockPos start;
		private final ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		private final LongOpenHashSet inside = new LongOpenHashSet();
		private final List<Hole> holes = new ArrayList<>();
		private final LongOpenHashSet known = new LongOpenHashSet();
		private boolean done;
		private House house;

		public Scan(ServerLevel level, BlockPos home) {
			this.level = level;
			BlockPos from = home;
			for (BlockPos pos : new BlockPos[]{home, home.above(), home.north(), home.south(), home.west(), home.east()}) {
				if (passable(level, pos)) {
					from = pos.immutable();
					break;
				}
			}
			start = from;
			if (passable(level, start) && !open(start)) {
				inside.add(start.asLong());
				queue.add(start);
			}
		}

		/** true - закончил */
		public boolean tick(int budget) {
			while (!done && budget-- > 0) {
				BlockPos pos = queue.poll();
				if (pos == null || inside.size() >= MAX) {
					finish();
					break;
				}
				for (Direction dir : Direction.values()) {
					visit(pos.relative(dir), dir);
				}
			}
			return done;
		}

		/** null - здесь не дом: слишком тесно или нет крыши */
		public House result() {
			return house;
		}

		private void visit(BlockPos pos, Direction dir) {
			if (inside.contains(pos.asLong()) || Math.abs(pos.getX() - start.getX()) > SIDE || Math.abs(pos.getZ() - start.getZ()) > SIDE
					|| Math.abs(pos.getY() - start.getY()) > UP || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
				return;
			}
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof DoorBlock) {
				if (dir.getAxis().isHorizontal() && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && known.add(pos.asLong())) {
					holes.add(new Hole(Kind.DOOR, pos, dir));
				}
				return;
			}
			if (state.getBlock() instanceof TrapDoorBlock || state.getBlock() instanceof FenceGateBlock) {
				return;
			}
			if (!passable(level, pos)) {
				if (dir.getAxis().isHorizontal() && Sight.seeThrough(state) && known.add(pos.asLong())) {
					holes.add(new Hole(Kind.WINDOW, pos, dir));
				}
				return;
			}
			if (!open(pos)) {
				inside.add(pos.asLong());
				queue.add(pos.immutable());
			}
		}

		private boolean open(BlockPos pos) {
			return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) <= pos.getY();
		}

		private void finish() {
			done = true;
			if (inside.size() < 8) {
				return;
			}
			AABB box = new AABB(start);
			for (long at : inside) {
				box = box.minmax(new AABB(BlockPos.of(at)));
			}
			List<Opening> openings = new ArrayList<>();
			for (Hole hole : holes) {
				BlockPos out = hole.pos.relative(hole.dir);
				if (inside.contains(out.asLong()) || !passable(level, out) && !shuttered(level, out)) {
					continue;
				}
				// место на блок дальше от стены: вплотную голова ушла бы в стекло
				Integer floor = floor(out.relative(hole.dir), hole);
				// за дверью может быть узкий мостик с проёмом лестницы: тогда встанет сразу у порога
				floor = floor == null && hole.kind == Kind.DOOR ? floor(out, hole) : floor;
				if (floor != null) {
					openings.add(new Opening(hole.kind, hole.pos.immutable(), hole.dir, floor));
				}
			}
			house = new House(inside, box, joined(openings), level.getGameTime());
		}

		/** Высота, на которой можно стоять в этой колонке; null - негде */
		private Integer floor(BlockPos from, Hole hole) {
			BlockPos.MutableBlockPos feet = from.mutable();
			for (int down = 0; down < 4; down++, feet.move(Direction.DOWN)) {
				if (Sight.standable(level, feet)) {
					return hole.pos.getY() - feet.getY() <= (hole.kind == Kind.DOOR ? 1 : 3) ? feet.getY() : null;
				}
			}
			return null;
		}

		/** Стёкла рядом и друг над другом - одно окно: остаётся нижнее, среднее в ряду */
		private static List<Opening> joined(List<Opening> all) {
			List<Opening> left = new ArrayList<>(all);
			List<Opening> result = new ArrayList<>();
			while (!left.isEmpty()) {
				List<Opening> window = new ArrayList<>();
				window.add(left.removeFirst());
				for (int i = 0; i < window.size(); i++) {
					Opening one = window.get(i);
					if (one.kind() != Kind.WINDOW) {
						continue;
					}
					left.removeIf(two -> two.kind() == Kind.WINDOW && two.out() == one.out() && two.pos().distManhattan(one.pos()) == 1 && window.add(two));
				}
				int low = window.stream().mapToInt(o -> o.pos().getY()).min().getAsInt();
				List<Opening> row = window.stream().filter(o -> o.pos().getY() == low)
						.sorted((a, b) -> a.pos().getX() != b.pos().getX() ? a.pos().getX() - b.pos().getX() : a.pos().getZ() - b.pos().getZ()).toList();
				result.add(row.get(row.size() / 2));
			}
			return List.copyOf(result);
		}

		private static boolean passable(ServerLevel level, BlockPos pos) {
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock) {
				return false;
			}
			VoxelShape shape = state.getCollisionShape(level, pos);
			return shape.isEmpty() || shape.max(Direction.Axis.Y) <= .5;     // ковёр и плита не стена
		}
	}
}
