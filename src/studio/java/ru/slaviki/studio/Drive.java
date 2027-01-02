package ru.slaviki.studio;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.UnaryOperator;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Съёмка езды: камера, привязанная к машине зрителя, и рулевой, который ведёт её по точкам */
final class Drive {
	private static final Deque<Vec3> WAY = new ArrayDeque<>();

	static float pace;

	private Drive() {
	}

	private static Entity car(Minecraft mc) {
		return mc.player.getRootVehicle();
	}

	/** Точка в осях машины: вправо, вверх, вперёд */
	private static Vec3 local(Entity car, float yaw, Vec3 at) {
		Vec3 on = Vec3.directionFromRotation(0, yaw);
		return car.position().add(on.scale(at.z)).add(-on.z * at.x, at.y, on.x * at.x);
	}

	/** Камера едет вместе с машиной. stiff 0..1 - насколько жёстко держится: мало - отстаёт на поворотах */
	static UnaryOperator<Studio.Cam> chase(Minecraft mc, Vec3 eye, Vec3 target, Vec3 eyeTo, int ticks, float fov, double stiff) {
		float[] yaw = {car(mc).getYRot()};
		double[] height = {car(mc).getY()};
		int[] age = {0};
		return old -> {
			Entity car = car(mc);
			yaw[0] += Mth.wrapDegrees(car.getYRot() - yaw[0]) * (float) stiff;
			height[0] += (car.getY() - height[0]) * .35;      // кочки гасит, горки повторяет
			double t = ticks <= 0 ? 0 : Mth.clamp(age[0]++ / (double) ticks, 0, 1);
			t = t * t * (3 - 2 * t);
			Vec3 drop = new Vec3(0, height[0] - car.getY(), 0);
			return new Studio.Cam(local(car, yaw[0], eye.lerp(eyeTo, t)).add(drop), local(car, yaw[0], target).add(drop), fov, 0);
		};
	}

	/** Камера стоит на обочине и провожает машину взглядом */
	static UnaryOperator<Studio.Cam> watch(Minecraft mc, Vec3 eye, float fov) {
		return old -> {
			Vec3 at = car(mc).position().add(0, 1, 0);
			return new Studio.Cam(eye, old == null ? at : old.target().lerp(at, .45), fov, 0);
		};
	}

	/** Ехать по точкам x z. Пусто - бросить руль */
	static void way(Minecraft mc, java.util.List<Vec3> points) {
		WAY.clear();
		WAY.addAll(points);
		if (points.isEmpty()) {
			release(mc);
		}
	}

	private static void release(Minecraft mc) {
		mc.options.keyUp.setDown(false);
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
	}

	static void tick(Minecraft mc) {
		Vec3 to = WAY.peek();
		if (to == null || mc.player == null || !mc.player.isPassenger()) {
			return;
		}
		Entity car = car(mc);
		Vec3 way = to.subtract(car.position()).multiply(1, 0, 1);
		if (way.length() < 5) {
			WAY.poll();
			if (WAY.isEmpty()) {
				release(mc);
			}
			return;
		}
		float off = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(way.z, way.x)) - 90 - car.getYRot());
		mc.options.keyUp.setDown(Math.abs(off) < 50 && (pace <= 0 || !(car instanceof ru.slaviki.horror.ride.Vehicle v) || v.kmh < pace));
		mc.options.keyLeft.setDown(off < -3);
		mc.options.keyRight.setDown(off > 3);
	}
}
