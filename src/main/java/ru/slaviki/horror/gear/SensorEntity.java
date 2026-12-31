package ru.slaviki.horror.gear;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Нужна только затем, чтобы знать, где сейчас загружены пищалки: искать их по миру было бы дорого */
public class SensorEntity extends BlockEntity {
	private static final Set<SensorEntity> LOADED = ConcurrentHashMap.newKeySet();

	public SensorEntity(BlockPos pos, BlockState state) {
		super(Things.SENSOR_ENTITY, pos, state);
	}

	static void init() {
		ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof SensorEntity sensor) {
				LOADED.add(sensor);
			}
		});
		ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof SensorEntity sensor) {
				LOADED.remove(sensor);
			}
		});
	}

	static void clear() {
		LOADED.clear();
	}

	/** Все пищалки вокруг камеры. true - хоть одна есть */
	static boolean ring(ServerLevel level, BlockPos camera, double radius) {
		return each(level, camera, radius, SensorBlock::ring);
	}

	/** То же одним тихим писком */
	static boolean chirp(ServerLevel level, BlockPos camera, double radius) {
		return each(level, camera, radius, SensorBlock::chirp);
	}

	private interface Call {
		void ring(ServerLevel level, BlockPos pos, BlockState state);
	}

	private static boolean each(ServerLevel level, BlockPos camera, double radius, Call call) {
		boolean any = false;
		for (SensorEntity sensor : List.copyOf(LOADED)) {
			BlockPos pos = sensor.getBlockPos();
			if (!sensor.isRemoved() && sensor.getLevel() == level && pos.closerThan(camera, radius) && level.getBlockState(pos).getBlock() instanceof SensorBlock) {
				call.ring(level, pos, level.getBlockState(pos));
				any = true;
			}
		}
		return any;
	}
}
