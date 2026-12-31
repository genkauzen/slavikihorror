package ru.drist.cam.api;

/** Сдвиг камеры от одного слоя. Углы в градусах, сдвиг в блоках относительно взгляда, fov в градусах. */
public final class CameraPose {
	/** вправо */
	public float yaw;
	/** вниз */
	public float pitch;
	/** по часовой стрелке */
	public float roll;
	public float forward;
	public float up;
	public float left;
	public float fov;

	public void clear() {
		yaw = pitch = roll = forward = up = left = fov = 0;
	}

	public void add(CameraPose other, float weight) {
		yaw += other.yaw * weight;
		pitch += other.pitch * weight;
		roll += other.roll * weight;
		forward += other.forward * weight;
		up += other.up * weight;
		left += other.left * weight;
		fov += other.fov * weight;
	}

	/** NaN от одного мода не должен ломать картинку остальным */
	public boolean isFinite() {
		return Float.isFinite(yaw + pitch + roll + forward + up + left + fov);
	}
}
