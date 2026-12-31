package ru.slaviki.horror.gear.client;

import net.minecraft.world.level.ChunkPos;

/** Клиент держит чанки только вокруг игрока. Здесь - место под чанки вокруг далёкой камеры. */
public interface CameraChunks {
	void slaviki$openCamera(ChunkPos center, int radius);

	void slaviki$closeCamera();
}
