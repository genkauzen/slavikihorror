package ru.slaviki.horror.api;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Шум, который не издаёт сама игра: рация, голос, скрип шкафа. Слышат Intruder и рации рядом. */
public final class Noise {
	/** Что именно шумело: шорох приводит к укрытию, а человека в нём выдаёт только голос или рация */
	public enum Kind { OTHER, VOICE, RADIO, DOOR, STEP }

	public interface Listener {
		void heard(ServerLevel level, Vec3 at, Player source, double loudness);

		default void heard(ServerLevel level, Vec3 at, Player source, double loudness, Kind kind) {
			heard(level, at, source, loudness);
		}
	}

	private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

	private Noise() {
	}

	/** loudness - на сколько блоков слышно: шёпот 6, шаги 13, разговор 24, крик 40. source может быть null. */
	public static void make(ServerLevel level, Vec3 at, Player source, double loudness) {
		make(level, at, source, loudness, Kind.OTHER);
	}

	public static void make(ServerLevel level, Vec3 at, Player source, double loudness, Kind kind) {
		for (Listener listener : LISTENERS) {
			listener.heard(level, at, source, loudness, kind);
		}
	}

	public static void listen(Listener listener) {
		LISTENERS.add(listener);
	}
}
