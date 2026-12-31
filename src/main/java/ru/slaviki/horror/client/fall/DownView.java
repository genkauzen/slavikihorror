package ru.slaviki.horror.client.fall;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.client.intruder.GrabView;
import ru.slaviki.horror.fall.Down;
import ru.slaviki.horror.intruder.Intruder;

/**
 * Падение глазами игрока. В полёте тело теряет опору и кувыркается, от удара голова валится набок, подпрыгивает и лежит щекой на земле,
 * потом человек поднимается в два рывка. Сбил Intruder - падает на спину и видит его над собой. Смерть - то же, но без подъёма.
 */
public final class DownView {
	/** Глаза над землёй, когда лежит */
	private static final float LOW = .3f;
	private static final float SIDE = 78, BACK = 24;

	private static int left, length = 1, by = -1;
	private static int side = 1;
	/** 0..1, полёт с большой высоты */
	private static float air, airO;
	/** 0..1, мёртв и лежит */
	private static float dead, deadO;
	private static int clock;
	private static LocalPlayer known;

	private DownView() {
	}

	/** Сдвиг камеры в этом кадре: крен и наклон в градусах, low - насколько глаза у самой земли */
	public record View(float roll, float pitch, float low, float black) {
		static final View NONE = new View(0, 0, 0, 0);
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Down.Payload.TYPE, (down, context) -> {
			left = length = down.ticks();
			by = down.by();
			side = context.player().getRandom().nextBoolean() ? 1 : -1;
			Down.lie(context.player(), down.ticks());
		});
		ClientTickEvents.START_CLIENT_TICK.register(DownView::tick);
		HudRenderCallback.EVENT.register((gui, delta) -> {
			float black = view(delta.getGameTimeDeltaPartialTick(false)).black;
			if (black > .01f) {
				gui.fill(0, 0, gui.guiWidth(), gui.guiHeight(), (int) (black * 255) << 24);
			}
		});
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		airO = air;
		deadO = dead;
		if (player == null || mc.level == null) {
			left = 0;
			air = dead = airO = deadO = 0;
			return;
		}
		clock++;
		if (player != known) {      // возродился: новый человек стоит на ногах
			known = player;
			left = 0;
			air = dead = airO = deadO = 0;
		}
		boolean falls = !player.onGround() && player.fallDistance > 3.5 && player.getDeltaMovement().y < -.8 && !player.isFallFlying()
				&& !player.getAbilities().flying && !player.isInWater() && !player.isPassenger();
		air = Mth.approach(air, falls ? 1 : 0, falls ? .1f : .25f);
		dead = player.isDeadOrDying() ? Math.min(1, dead + .12f) : 0;
		if (left <= 0) {
			return;
		}
		left--;
		if (left == 0) {
			KeyMapping.setAll();      // кнопки, которые человек держал всё это время, снова работают
			return;
		}
		if (left > Down.RISE / 2) {
			KeyMapping.releaseAll();
			if (mc.screen != null && player.isAlive()) {
				mc.setScreen(null);
			}
		}
		if (GrabView.leads()) {
			return;
		}
		if (left > Down.RISE && by >= 0 && mc.level.getEntity(by) instanceof Intruder body) {
			Vec3 to = body.eyes().subtract(player.getX(), player.getY() + LOW, player.getZ());
			float yaw = (float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90;
			float pitch = (float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance()));
			player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * .3f);
			player.setXRot(player.getXRot() + (Math.max(pitch, -82) - player.getXRot()) * .3f);
		} else if (by < 0) {
			player.setXRot(player.getXRot() * .8f);      // смотрел вниз, а лежит щекой на земле
		}
	}

	public static View view(float partial) {
		float fly = Mth.lerp(partial, airO, air), gone = Mth.lerp(partial, deadO, dead);
		if (left <= 0 && fly <= 0 && gone <= 0) {
			return View.NONE;
		}
		float time = clock + partial;
		float roll = 0, pitch = 0, low = 0, black = 0;
		if (left > 0) {
			float t = length - left + partial, rest = left - partial;
			boolean hit = by >= 0;
			float fall = Mth.clamp(t / (hit ? 7 : 4), 0, 1);
			fall *= fall;
			float up = Mth.clamp(1 - rest / Down.RISE, 0, 1);
			// первая попытка встать срывается: руки не держат
			float first = Mth.clamp(up / .38f, 0, 1), second = Mth.clamp((up - .42f) / .58f, 0, 1);
			up = .34f * (float) Math.sin(first * Math.PI) * (first < 1 ? 1 : 0) + second * second * (3 - 2 * second);
			low = fall * (1 - up);
			// голова ударилась и подпрыгнула
			float after = Math.max(0, t - (hit ? 7 : 4));
			float bounce = after > 0 ? (float) (Math.abs(Math.sin(after * .55)) * Math.exp(-after * .28)) : 0;
			low -= bounce * .26f * low;
			roll = side * ((hit ? BACK : SIDE) * low - bounce * 14);
			// встаёт в два рывка, качаясь
			float sway = (float) Math.sin(up * Math.PI);
			roll += side * -9 * sway * (float) Math.sin(up * Math.PI * 2);
			pitch = 26 * sway + (float) Math.sin(time * .16) * 1.5f * low;
			black = after > 0 ? Math.max(0, .92f - after * (hit ? .16f : .07f)) : 0;
			// веки тяжёлые: ещё раз темнеет, пока лежит
			if (!hit && rest > Down.RISE) {
				black = Math.max(black, .45f * Math.max(0, (float) Math.sin(after * .3) - .5f) * 2);
			}
		}
		if (fly > 0) {
			float wild = fly * (1 - low);
			roll += ((float) Math.sin(time * .19) * 26 + (float) Math.sin(time * .47) * 7) * wild;
			pitch += ((float) Math.sin(time * .23 + 1) * 15 + (float) Math.cos(time * .53) * 4) * wild;
		}
		if (gone > 0 && by >= 0) {
			black = Math.max(black, Math.min(1, gone * 4));      // последнее, что видел, - его лицо. Потом сразу темнота.
		}
		if (gone > low) {
			float more = gone * gone;
			roll = Mth.lerp(more, roll, side * (by >= 0 && left > 0 ? BACK : SIDE));
			pitch *= 1 - more;
			low = Math.max(low, more);
		}
		return new View(roll, pitch, low, black);
	}

	/** Высота глаз: обычная y, лёжа - у самой земли */
	public static double eye(double y, double feet, float low) {
		return low <= 0 ? y : Math.min(y, Mth.lerp(low, y, feet + LOW));
	}
}
