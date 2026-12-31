package ru.slaviki.horror.intruder.path;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.core.BlockPos;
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

	private static final int LIMIT = 7000, DROP = 3;

	private Reach() {
	}

	/** far - не дальше стольких шагов */
	public static List<Spot> around(ServerLevel level, BlockPos from, int far) {
		Terrain land = new Terrain(level);
		Long2IntLinkedOpenHashMap steps = new Long2IntLinkedOpenHashMap();
		steps.defaultReturnValue(-1);
		LongArrayFIFOQueue wave = new LongArrayFIFOQueue();
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-1, -1, -1), from.offset(1, 1, 1))) {
			// стоит на краю ступени или у стены: начинает со всех клеток вплотную, но не через стену
			if (pos.distManhattan(from) < 2 && land.stands(pos.getX(), pos.getY(), pos.getZ())) {
				steps.put(pos.asLong(), 0);
				wave.enqueue(pos.asLong());
			}
		}
		List<Spot> spots = new ArrayList<>();
		while (!wave.isEmpty() && steps.size() < LIMIT) {
			long key = wave.dequeueLong();
			int x = BlockPos.getX(key), y = BlockPos.getY(key), z = BlockPos.getZ(key), walked = steps.get(key);
			int cell = land.cell(x, y, z);
			if (Terrain.kind(cell) == Terrain.FLOOR && (cell & (Terrain.DOOR | Terrain.GATE)) == 0) {
				spots.add(new Spot(new Vec3(x + .5, y + Terrain.height(cell), z + .5), walked));
			}
			if (walked >= far) {
				continue;
			}
			for (Direction way : Direction.Plane.HORIZONTAL) {
				int nx = x + way.getStepX(), nz = z + way.getStepZ();
				int next = next(land, x, y, z, nx, nz);
				if (next != Integer.MIN_VALUE) {
					long there = BlockPos.asLong(nx, next, nz);
					if (steps.get(there) < 0) {
						steps.put(there, walked + 1);
						wave.enqueue(there);
					}
				}
			}
		}
		return spots;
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
