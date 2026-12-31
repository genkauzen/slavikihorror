package ru.slaviki.horror.voice;

import net.minecraft.world.phys.Vec3;

/** Глаза у камеры, а уши остаются у человека. Общий для сервера и клиента расчёт: что слышно из планшета и с какой стороны. */
public final class Ears {
	/** Громкость динамика планшета для того, кто его держит, и для тех, кто стоит рядом */
	public static final float SPEAKER = .7f, BESIDE = .3f;

	private Ears() {
	}

	/** Одно и то же дважды не звучит: слышно либо своими ушами, либо из планшета, смотря что громче */
	public static boolean tablet(double toLens, double toHead, double range) {
		return toLens < range && SPEAKER * (1 - toLens / range) > Math.max(0, 1 - toHead / range);
	}

	/**
	 * Как громко микрофон отдаёт звук: part - доля пути до предела слышимости. Тихое он подтягивает, как любая рация: шаг друга в семи блоках
	 * иначе приходил бы втрое тише собственного. 0 - не поймал.
	 */
	public static float picked(float volume, double part) {
		double loud = Math.min(1, volume) * part;
		return loud < .015 ? 0 : (float) Math.pow(loud, .6);
	}

	/** Где это для смотрящего туда: x - вправо, y - вверх, z - вперёд */
	public static Vec3 seen(Vec3 way, float yaw, float pitch) {
		Vec3 ahead = Vec3.directionFromRotation(pitch, yaw), up = Vec3.directionFromRotation(pitch - 90, yaw);
		return new Vec3(way.dot(ahead.cross(up)), way.dot(up), way.dot(ahead));
	}

	/** Обратно: направление в мире для того, кто смотрит туда */
	public static Vec3 turned(Vec3 seen, float yaw, float pitch) {
		Vec3 ahead = Vec3.directionFromRotation(pitch, yaw), up = Vec3.directionFromRotation(pitch - 90, yaw);
		return ahead.cross(up).scale(seen.x).add(up.scale(seen.y)).add(ahead.scale(seen.z));
	}
}
