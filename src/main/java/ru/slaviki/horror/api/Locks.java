package ru.slaviki.horror.api;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Единое место для вопроса «заперта ли дверь». Замков пока нет: будущий подключается через Locks.register. */
public final class Locks {
	@FunctionalInterface
	public interface Lock {
		/** door - нижняя половина двери */
		boolean holds(ServerLevel level, BlockPos door);
	}

	private static final List<Lock> LOCKS = new CopyOnWriteArrayList<>();

	private Locks() {
	}

	public static void register(Lock lock) {
		LOCKS.add(lock);
	}

	public static void unregister(Lock lock) {
		LOCKS.remove(lock);
	}

	public static boolean locked(ServerLevel level, BlockPos door) {
		return LOCKS.stream().anyMatch(lock -> lock.holds(level, door));
	}
}
