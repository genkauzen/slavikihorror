package ru.slaviki.horror.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Раз в десять секунд переставляет стрелку. Сущность, а не отложенный тик: вышки из генерации тиков не заводят. */
public class WeatherStationEntity extends BlockEntity {
	private static final int PERIOD = 200;
	private boolean fresh = true;

	public WeatherStationEntity(BlockPos pos, BlockState state) {
		super(Things.WEATHER_STATION_ENTITY, pos, state);
	}

	void tick() {
		if (fresh || Math.floorMod(level.getGameTime() + worldPosition.hashCode(), PERIOD) == 0) {
			fresh = false;
			WeatherStationBlock.refresh((ServerLevel) level, worldPosition);
		}
	}
}
