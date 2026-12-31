package ru.slaviki.horror.gear.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.client.intruder.GrabView;
import ru.slaviki.horror.intruder.Intruder;

/** Кто и какую камеру сейчас ест, одно на всех: на штатив и на картинку в планшете */
final class Meal {
	/** Где камера у его зубов в осях тела, пока поза этого не знает */
	private static final Vec3 MOUTH = new Vec3(0, 1.95, 1.05);
	private static Intruder who;

	private Meal() {
	}

	/** Кто ест камеру из этого блока, null - никто */
	static Intruder of(BlockPos camera) {
		return who != null && !who.isRemoved() && camera != null && camera.equals(who.feasts()) ? who : null;
	}

	/** Куда он несёт камеру, в мире: ось головы штатива, а не объектив */
	static Vec3 mouth(Intruder body, float partial) {
		Vec3 mouth = GrabView.mouth(body, partial);
		return mouth != null ? mouth : Axes.of(body, partial).out(MOUTH);
	}

	/** Раз в тик, даже если само тело сейчас за кадром и его tick() остановлен */
	static void tick(Minecraft mc) {
		Intruder now = null;
		if (mc.level != null) {
			for (Entity entity : mc.level.entitiesForRendering()) {
				if (entity instanceof Intruder one && one.feasts() != null) {
					now = one;
				}
			}
		}
		who = now;
	}

	/** Оси тела на этом кадре, как в Skeleton: лицо в +Z, левое в -X */
	record Axes(Vec3 feet, float yaw, float cos, float sin) {
		static Axes of(Intruder body, float partial) {
			float yaw = Mth.rotLerp(partial, body.yBodyRotO, body.yBodyRot), turn = yaw * Mth.DEG_TO_RAD;
			return new Axes(body.getPosition(partial).add(0, body.sunk(partial), 0), yaw, Mth.cos(turn), Mth.sin(turn));
		}

		Vec3 in(Vec3 world) {
			Vec3 to = world.subtract(feet);
			return new Vec3(to.x * cos + to.z * sin, to.y, to.z * cos - to.x * sin);
		}

		Vec3 out(Vec3 own) {
			return feet.add(own.x * cos - own.z * sin, own.y, own.x * sin + own.z * cos);
		}
	}
}
