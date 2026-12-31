package ru.drist.cam.api;

/** Слой камеры. Вызывается раз в кадр, пишет свой сдвиг в пустую pose. */
@FunctionalInterface
public interface CameraEffect {
	void apply(CameraFrame frame, CameraPose pose);
}
