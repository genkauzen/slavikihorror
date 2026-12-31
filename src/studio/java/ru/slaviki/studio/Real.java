package ru.slaviki.studio;

import java.util.function.UnaryOperator;

import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Intruder;

/** Съёмка настоящего ума Intruder: где он, что решил, и камера, которая держится рядом */
final class Real {
	private static final int TURNS = 16;
	static int log = -1;
	/** Что режиссёр говорит о нём сейчас */
	static volatile String report = "";

	private Real() {
	}

	static Intruder body(Minecraft mc) {
		for (var entity : mc.level.entitiesForRendering()) {
			if (entity instanceof Intruder intruder && !intruder.isRemoved()) {
				return intruder;
			}
		}
		return null;
	}

	static double distance(Minecraft mc) {
		Intruder body = body(mc);
		ServerPlayer friend = Actor.friend();
		return body == null || friend == null ? Double.MAX_VALUE : body.position().distanceTo(friend.position());
	}

	/** Раз в секунду пишет в журнал, что он делает: по нему потом видно правду, а не догадки */
	static void tick(Minecraft mc) {
		gaze(mc);
		if (log < 0 || mc.level == null || mc.getSingleplayerServer() == null || log++ % 10 != 0) {
			return;
		}
		int second = log / 20;
		boolean print = log % 20 == 1;
		mc.getSingleplayerServer().execute(() -> {
			ServerPlayer friend = Actor.friend();
			if (friend == null) {
				return;
			}
			Intruder body = Director.of(friend.server).body();
			String all = Director.of(friend.server).report(friend);
			report = all.substring(all.indexOf("сейчас:") + 8);
			if (print) {
				System.out.printf("[Real] %d с: %s, до игрока %s%n", second, report, body == null ? "-" : String.format("%.1f, стоит %s, %s, цена %.2f мс, путь %s", body.distanceTo(friend), body.position(), body.guide().report(), ru.slaviki.horror.intruder.Budget.average(ru.slaviki.horror.intruder.Budget.Part.WHOLE), body.getNavigation().isDone() ? "нет" : body.getNavigation().getTargetPos()));
			}
			if (body == null && log > 60) {
				log = -1;
			}
		});
	}

	static UnaryOperator<Studio.Cam> track(Minecraft mc, Vec3 eye, float fov) {
		return old -> {
			Intruder body = body(mc);
			if (body == null) {
				return old != null ? old : new Studio.Cam(eye, eye.add(0, 0, 1), fov, 0);
			}
			Vec3 at = body.position().add(0, 2, 0);
			return new Studio.Cam(eye, old == null ? at : old.target().lerp(at, .2), fov, 0);
		};
	}

	static UnaryOperator<Studio.Cam> follow(Minecraft mc, double far, double up, float fov) {
		int[] side = {-1};
		return old -> {
			Intruder body = body(mc);
			if (body == null) {
				return old != null ? old : new Studio.Cam(mc.player.getEyePosition(), mc.player.getEyePosition().add(0, 0, 1), fov, 0);
			}
			Vec3 chest = body.position().add(0, 2.1, 0);
			double front = Math.toRadians(body.yBodyRot) + Math.PI / 2;
			int best = 0;
			double top = -99;
			for (int i = 0; i < TURNS; i++) {
				double angle = Math.PI * 2 * i / TURNS;
				double room = clear(mc, body, chest, seat(chest, angle, far, up)) / far;
				// лучше спереди-сбоку; без нужды сторону не меняет
				double facing = Math.cos(angle - front);
				double jump = side[0] < 0 ? 0 : Math.abs(Mth.wrapDegrees((i - side[0]) * 360f / TURNS)) / 180;
				double score = room * 2.5 + facing * .35 - (facing > .9 ? .2 : 0) - jump * .8 + (i == side[0] ? .35 : 0);
				if (score > top) {
					top = score;
					best = i;
				}
			}
			side[0] = best;
			Vec3 want = seat(chest, Math.PI * 2 * best / TURNS, far, up);
			want = chest.lerp(want, Math.max(.25, clear(mc, body, chest, want) / chest.distanceTo(want) - .06));
			if (old == null || old.eye().distanceTo(want) > far * 3) {
				return new Studio.Cam(want, chest, fov, 0);
			}
			Vec3 eye = old.eye().lerp(want, .1);
			// перелетая на другую сторону, не проходить сквозь него и стены
			double room = clear(mc, body, chest, eye);
			if (room < chest.distanceTo(eye) - .1) {
				eye = chest.lerp(eye, Math.max(.2, room / chest.distanceTo(eye) - .06));
				eye = old.eye().lerp(eye, .35);
			}
			return new Studio.Cam(eye, old.target().lerp(chest, .25), fov, 0);
		};
	}

	/** Живой зритель поворачивает голову: к углам или вслед за Intruder. Скорость 0 - голова своя. */
	static float gazeYaw, gazePitch, gazeSpeed;
	/** Куда зритель смотрел на «gaze base»: повороты с ~ считаются отсюда */
	static float gazeBase;

	static float yaw(String text) {
		return text.startsWith("~") ? gazeBase + (text.length() > 1 ? Float.parseFloat(text.substring(1)) : 0) : Float.parseFloat(text);
	}
	static boolean gazeHim;

	private static void gaze(Minecraft mc) {
		if (gazeSpeed <= 0 || mc.player == null || mc.level == null) {
			return;
		}
		Intruder body = gazeHim ? body(mc) : null;
		if (body != null) {
			Vec3 to = body.position().add(0, body.bend() > .5f ? 1.5 : 2.9, 0).subtract(mc.player.getEyePosition());
			gazeYaw = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90;
			gazePitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
		}
		float yaw = Mth.wrapDegrees(gazeYaw - mc.player.getYRot()), pitch = gazePitch - mc.player.getXRot();
		mc.player.setYRot(mc.player.getYRot() + Mth.clamp(yaw * .22f, -gazeSpeed, gazeSpeed));
		mc.player.setXRot(mc.player.getXRot() + Mth.clamp(pitch * .22f, -gazeSpeed, gazeSpeed));
	}

	private static Vec3 seat(Vec3 chest, double angle, double far, double up) {
		return chest.add(Math.cos(angle) * far, up, Math.sin(angle) * far);
	}

	private static double clear(Minecraft mc, Intruder body, Vec3 from, Vec3 to) {
		return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, body)).getLocation().distanceTo(from);
	}
}
