package ru.slaviki.horror.two;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.rail.GhostTrainEntity;
import ru.slaviki.horror.rail.RailInit;

/**
 * Поезд, которого нет: те же модели вагонов чёрным силуэтом со светлыми окнами, в окнах сорок два силуэта.
 * Едет на запад (в сторону -x). По сети ходит одна лёгкая сущность вместо десятков блоков.
 */
public final class GhostTrain {
	public static final String KIND = "train";
	/** От носа тепловоза до последнего буфера; силуэтов ровно столько, сколько билетов и ещё один */
	public static final int LENGTH = 76, PEOPLE = 42;

	private final GhostTrainEntity entity;

	private GhostTrain(GhostTrainEntity entity) {
		this.entity = entity;
	}

	/** nose - середина рельсов под носом тепловоза */
	public static GhostTrain put(ServerLevel level, Vec3 nose) {
		GhostTrainEntity entity = RailInit.GHOST_TRAIN.create(level);
		if (entity == null) {
			throw new IllegalStateException("Не удалось создать сущность поезда-призрака");
		}
		entity.addTag(Dummy.TAG + "." + KIND);
		entity.moveToNose(nose);
		level.addFreshEntity(entity);
		return new GhostTrain(entity);
	}

	public void move(Vec3 nose) {
		if (!entity.isRemoved()) {
			entity.moveToNose(nose);
		}
	}

	public void remove() {
		if (!entity.isRemoved()) {
			entity.discard();
		}
	}
}
