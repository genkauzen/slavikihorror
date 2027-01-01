package ru.slaviki.horror.gear;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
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

	private final Map<Level, Map<BlockPos, Object>> levels = new ConcurrentHashMap<>();

	/** owner - сам прибор: на место старого новый встаёт раньше, чем старый убран, и чужую запись он не сотрёт */
	void set(Level level, BlockPos pos, Object owner, boolean on) {
		boolean moved;
		if (on) {
			moved = levels.computeIfAbsent(level, key -> new ConcurrentHashMap<>()).put(pos.immutable(), owner) == null;
		} else {
			Map<BlockPos, Object> here = levels.get(level);
			moved = here != null && here.remove(pos, owner);
		}
		if (moved && level.isClientSide) {
			changed.accept(level, pos);
		}
	}

	/** Работающие приборы этого мира */
	public Set<BlockPos> at(Level level) {
		return levels.getOrDefault(level, Map.of()).keySet();
	}

	/** getter - не всегда мир: при сборке чанка это кусок клиентского мира, тогда смотрим клиентские наборы */
	boolean any(BlockGetter getter, Predicate<BlockPos> test) {
		return any(getter, (pos, owner) -> test.test(pos));
	}

	/** То же, но вместе с самим прибором */
	boolean any(BlockGetter getter, BiPredicate<BlockPos, Object> test) {
		if (levels.isEmpty()) {
			return false;
		}
		Level level = getter instanceof Level own ? own : getter instanceof ServerLevelAccessor server ? server.getLevel() : null;
		for (var entry : levels.entrySet()) {
			if (level == null ? entry.getKey().isClientSide : entry.getKey() == level) {
				for (var one : entry.getValue().entrySet()) {
					if (test.test(one.getKey(), one.getValue())) {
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
