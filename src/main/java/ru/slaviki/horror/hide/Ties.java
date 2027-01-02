package ru.slaviki.horror.hide;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import ru.slaviki.horror.ride.Vehicle;

/** Стыки с соседними частями до сборки главы. */
public final class Ties {
	private Ties() {}

	public static boolean locked(Entity car) { return true; }
	public static boolean warm(Entity car) { return car instanceof Vehicle v && v.warm(); }
	public static void handle(Entity car, int seat) {
		car.playSound(ru.slaviki.horror.intruder.IntruderSounds.HANDLE, 1, .9f);
		if (car instanceof Vehicle v) v.shake = 1;
	}
	public static boolean held(ServerPlayer player) { return false; }
	public static float scale(ServerLevel level) { return 1; }
	public static boolean storm(ServerLevel level) { return false; }
}
