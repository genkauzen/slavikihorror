package ru.slaviki.horror.park;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Карта парка второй главы: где какое место, какая дорога идёт через точку. Одна и та же при каждом запуске. */
public final class Atlas {
	/** Трасса, грунтовка, лесная дорога, тропа, зимник по льду */
	public enum Way { HIGHWAY, DIRT, FOREST, PATH, ICE }

	private static volatile boolean on;

	private Atlas() {
	}

	/** Есть ли в этом мире вторая глава: в новых мирах да, в старых - только после переноса карты */
	public static boolean on() {
		return on;
	}

	/** Середина места на земле */
	public static BlockPos at(ServerLevel level, Place place) {
		return new BlockPos(place.x, level.getSeaLevel(), place.z);
	}

	/** Место, на площадке которого стоит точка; null - вне посёлков */
	public static Place place(int x, int z) {
		for (Place place : Place.values()) {
			if (Math.hypot(place.x - x, place.z - z) <= place.radius) {
				return place;
			}
		}
		return null;
	}

	/** Какая дорога проходит через колонку; null - никакая */
	public static Way way(int x, int z) {
		return null;
	}

	/** Важные точки чертежей места (Plan.mark) в координатах мира, например mark(level, KEDROVKA, "valve0"). Пусто - такой нет */
	public static List<BlockPos> marks(ServerLevel level, Place place, String mark) {
		return List.of();
	}

	/** Дорога от точки до места по карте, редкие точки через 8-16 блоков; пусто - дороги нет */
	public static List<BlockPos> route(BlockPos from, Place to) {
		return List.of();
	}
}
