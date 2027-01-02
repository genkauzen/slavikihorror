package ru.slaviki.horror.intruder;

/** Студия задаёт момент попытки. Дистанцию, видимость и саму дверь проверяет игра. */
public final class StudioDoor {
	private StudioDoor() {
	}

	public static boolean tryWindow(net.minecraft.server.level.ServerLevel level, Intruder body) {
		return DoorTease.window(level, body);
	}

	public static void board(net.minecraft.server.level.ServerLevel level, Intruder body) {
		level.getEntities(body, body.getBoundingBox().inflate(12), one -> Wheels.source().read(one) != null).stream()
				.min(java.util.Comparator.comparingDouble(body::distanceToSqr)).ifPresent(car -> body.board(car, Wheels.source().read(car).seat()));
	}

	public static boolean tryDoor(net.minecraft.server.level.ServerLevel level, Intruder body) {
		return DoorTease.attempt(level, body);
	}
}
