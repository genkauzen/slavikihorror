package ru.slaviki.horror.gear;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;

/**
 * Где сейчас работают приборы одного вида: спрашивают часто, поэтому никаких обходов мира. Свой набор у каждого мира,
 * то есть отдельно у сервера и клиента. Читает и поток сборки чанков.
 */
public final class Running {
	/** Клиент: вокруг прибора надо перерисовать стёкла. Ставит клиентская часть модуля. */
	public static BiConsumer<Level, BlockPos> changed = (level, pos) -> {
	};

	private final Map<Level, Set<BlockPos>> levels = new ConcurrentHashMap<>();

	void set(Level level, BlockPos pos, boolean on) {
		boolean moved;
		if (on) {
			moved = levels.computeIfAbsent(level, key -> ConcurrentHashMap.newKeySet()).add(pos.immutable());
		} else {
			Set<BlockPos> here = levels.get(level);
			moved = here != null && here.remove(pos);
		}
		if (moved && level.isClientSide) {
			changed.accept(level, pos);
		}
	}

	/** Работающие приборы этого мира */
	public Set<BlockPos> at(Level level) {
		return levels.getOrDefault(level, Set.of());
	}

	/** getter - не всегда мир: при сборке чанка это кусок клиентского мира, тогда смотрим клиентские наборы */
	boolean any(BlockGetter getter, Predicate<BlockPos> test) {
		if (levels.isEmpty()) {
			return false;
		}
		Level level = getter instanceof Level own ? own : getter instanceof ServerLevelAccessor server ? server.getLevel() : null;
		for (var entry : levels.entrySet()) {
			if (level == null ? entry.getKey().isClientSide : entry.getKey() == level) {
				for (BlockPos pos : entry.getValue()) {
					if (test.test(pos)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Мир закрыт или сменился: его приборы забываются. client - какую сторону чистить */
	public void forget(boolean client) {
		levels.keySet().removeIf(level -> level.isClientSide == client);
	}
}
