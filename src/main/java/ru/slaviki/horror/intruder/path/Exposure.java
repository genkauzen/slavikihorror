package ru.slaviki.horror.intruder.path;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Sight;

/** Насколько место на виду у тех, о ком он знает. Один луч на человека и куб 2x2x2, каждый куб считается один раз. */
public final class Exposure {
	/** Дальше фигуру в лесу не разобрать */
	public static final double FAR = 56;
	static final int HIDDEN = 0, OPEN = 1, WATCHED = 2;

	/** Глаза человека; look - куда смотрит, null - он знает только, где человек был */
	public record Eye(Vec3 at, Vec3 look) {
	}

	private final ServerLevel level;
	private final List<Eye> eyes;
	private final Long2ByteOpenHashMap seen = new Long2ByteOpenHashMap();

	public Exposure(ServerLevel level, List<Eye> eyes) {
		this.level = level;
		this.eyes = new ArrayList<>(eyes);
		seen.defaultReturnValue((byte) -1);
	}

	List<Eye> eyes() {
		return eyes;
	}

	int at(int x, int y, int z) {
		if (eyes.isEmpty()) {
			return HIDDEN;
		}
		int cx = x >> 1, cy = y >> 1, cz = z >> 1;
		long key = BlockPos.asLong(cx, cy, cz);
		byte known = seen.get(key);
		if (known < 0) {
			known = (byte) look(new Vec3(cx * 2 + 1, cy * 2 + 2.6, cz * 2 + 1));
			seen.put(key, known);
		}
		return known;
	}

	private int look(Vec3 chest) {
		int most = HIDDEN;
		for (Eye eye : eyes) {
			Vec3 to = chest.subtract(eye.at);
			double far = to.length();
			if (far > FAR || far > 1 && !Sight.clear(level, eye.at, chest, 1)) {
				continue;
			}
			// с запасом шире экрана: человек чуть повернёт голову
			if (eye.look != null && (far < 1 || eye.look.dot(to) / far > .5)) {
				return WATCHED;
			}
			most = OPEN;
		}
		return most;
	}
}
