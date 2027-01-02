package ru.slaviki.horror.intruder.path;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import it.unimi.dsi.fastutil.booleans.BooleanArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import ru.slaviki.horror.api.Thin;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Все места, откуда до человека можно дойти ногами: по пещере, через деревянную дверь, по лестнице вышки. Волна расходится от самого человека,
 * поэтому место за глухой стеной или в соседней пещере сюда просто не попадёт.
 */
public final class Reach {
	/** steps - сколько клеток идти */
	public record Spot(Vec3 at, int steps) {
	}

	/** То же, но связанное: near - по четыре соседа на клетку, -1 - туда хода нет. rests - здесь можно стоять, а не только пройти */
	public record Web(List<Spot> spots, boolean[] rests, int[] near) {
	}

	private static final int LIMIT = 7000, DROP = 3;

	private Reach() {
	}

	/** far - не дальше стольких шагов */
	public static List<Spot> around(ServerLevel level, BlockPos from, int far) {
		List<Spot> spots = new ArrayList<>();
		wave(level, from, far, (at, steps, rests) -> {
			if (rests) {
				spots.add(new Spot(at, steps));
			}
		}, null);
		return spots;
	}

	/** Кто куда может перейти: по этой сети расходятся догадки, где человек сейчас */
	public static Web web(ServerLevel level, BlockPos from, int far) {
		List<Spot> spots = new ArrayList<>();
		BooleanArrayList rests = new BooleanArrayList();
		Long2IntLinkedOpenHashMap steps = new Long2IntLinkedOpenHashMap();
		LongArrayList links = new LongArrayList();
		wave(level, from, far, (at, walked, rest) -> {
			spots.add(new Spot(at, walked));
			rests.add(rest);
		}, (a, b) -> {
			links.add(a);
			links.add(b);
		}, steps);
		// клетка попадает в список в том же порядке, в каком волна её нашла
		Long2IntLinkedOpenHashMap number = new Long2IntLinkedOpenHashMap();
		number.defaultReturnValue(-1);
		for (long key : steps.keySet()) {
			number.put(key, number.size());
		}
		int[] near = new int[spots.size() * 4];
		Arrays.fill(near, -1);
		for (int i = 0; i < links.size(); i += 2) {
			int a = number.get(links.getLong(i)), b = number.get(links.getLong(i + 1));
			if (a >= 0 && b >= 0 && a < spots.size() && b < spots.size()) {
				link(near, a, b);
				link(near, b, a);
			}
		}
		return new Web(spots, rests.toBooleanArray(), near);
	}

	private static void link(int[] near, int a, int b) {
		for (int i = a * 4; i < a * 4 + 4; i++) {
			if (near[i] == b) {
				return;
			}
			if (near[i] < 0) {
				near[i] = b;
				return;
			}
		}
	}

	private interface Found {
		void at(Vec3 at, int steps, boolean rests);
	}

	private interface Linked {
		void both(long a, long b);
	}

	private static void wave(ServerLevel level, BlockPos from, int far, Found found, Linked linked) {
		wave(level, from, far, found, linked, new Long2IntLinkedOpenHashMap());
	}

	private static void wave(ServerLevel level, BlockPos from, int far, Found found, Linked linked, Long2IntLinkedOpenHashMap steps) {
		Terrain land = new Terrain(level);
		if (level.getBlockState(from).getBlock() instanceof Thin thin && thin.floor(level.getBlockState(from))) {
			from = from.above();      // человек в вагоне: его клетка округлилась до клетки пола
		}
		steps.defaultReturnValue(-1);
		LongArrayFIFOQueue wave = new LongArrayFIFOQueue();
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-1, -1, -1), from.offset(1, 1, 1))) {
			// стоит на краю ступени или у стены: начинает со всех клеток вплотную, но не через стену
			if (pos.distManhattan(from) < 2 && land.stands(pos.getX(), pos.getY(), pos.getZ())) {
				steps.put(pos.asLong(), 0);
				wave.enqueue(pos.asLong());
			}
		}
		while (!wave.isEmpty() && steps.size() < LIMIT) {
			long key = wave.dequeueLong();
			int x = BlockPos.getX(key), y = BlockPos.getY(key), z = BlockPos.getZ(key), walked = steps.get(key);
			int cell = land.cell(x, y, z);
			found.at(new Vec3(x + .5, y + Terrain.height(cell), z + .5), walked, Terrain.kind(cell) == Terrain.FLOOR && (cell & (Terrain.DOOR | Terrain.GATE)) == 0);
			if (walked >= far) {
				continue;
			}
			for (Direction way : Direction.Plane.HORIZONTAL) {
				if (land.fenced(x, y, z, way)) {
					continue;
				}
				int nx = x + way.getStepX(), nz = z + way.getStepZ();
				int next = next(land, x, y, z, nx, nz);
				if (next != Integer.MIN_VALUE) {
					long there = BlockPos.asLong(nx, next, nz);
					if (steps.get(there) < 0) {
						steps.put(there, walked + 1);
						wave.enqueue(there);
					}
					if (linked != null) {
						linked.both(key, there);
					}
				}
			}
		}
	}

	/** На какой высоте окажется, шагнув из клетки в соседнюю. Волна идёт от человека, а он пойдёт к нему: спуск и подъём меняются местами */
	private static int next(Terrain land, int x, int y, int z, int nx, int nz) {
		if (land.stands(nx, y, nz)) {
			return y;
		}
		if (land.stands(nx, y - 1, nz) && land.free(nx, y + 1, nz)) {
			return y - 1;      // оттуда он поднимется на один
		}
		if (land.free(x, y + 2, z)) {
			for (int up = 1; up <= DROP; up++) {
				if (land.stands(nx, y + up, nz)) {
					boolean open = true;
					for (int i = 2; i <= up + 1; i++) {
						open &= land.free(x, y + i, z);
					}
					return open ? y + up : Integer.MIN_VALUE;      // оттуда спрыгнет
				}
			}
		}
		return Integer.MIN_VALUE;
	}
}
