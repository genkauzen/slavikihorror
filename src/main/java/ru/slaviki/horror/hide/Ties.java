package ru.slaviki.horror.hide;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import ru.slaviki.horror.ride.Vehicle;

/** Стыки укрытий и повадок с машинами, шкафом и погодой */
public final class Ties {
	private Ties() {}

	public static boolean locked(Entity car) { return car instanceof Vehicle v && v.locked(); }
	public static boolean warm(Entity car) { return car instanceof Vehicle v && v.warm(); }
	public static void handle(Entity car, int seat) {
		car.playSound(ru.slaviki.horror.intruder.IntruderSounds.HANDLE, 1, .9f);
		if (car instanceof Vehicle v) v.handle(seat);
	}
	public static boolean held(ServerPlayer player) { return ru.slaviki.horror.home.Wardrobes.held(player); }
	public static float scale(ServerLevel level) { return ru.slaviki.horror.frost.Climate.scale(level); }
	public static boolean storm(ServerLevel level) { return ru.slaviki.horror.frost.Climate.storm(level); }
}
