package ru.slaviki.horror.intruder;

/** Студия задаёт момент попытки. Дистанцию, видимость и саму дверь проверяет игра. */
public final class StudioDoor {
	private StudioDoor() {
	}

	public static boolean tryWindow(net.minecraft.server.level.ServerLevel level, Intruder body) {
		return DoorTease.window(level, body);
	}

	public static boolean tryDoor(net.minecraft.server.level.ServerLevel level, Intruder body) {
		return DoorTease.attempt(level, body);
	}
}
