package ru.drist.cam.overhaul;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import ru.drist.cam.api.CameraEffect;
import ru.drist.cam.api.CameraFrame;
import ru.drist.cam.api.CameraPose;
import ru.drist.cam.api.DristCam;

/** Движение камеры поверх drist-cam-api. Каждый эффект - отдельный слой, другой мод может приглушить любой. */
public class DristCamMod implements ClientModInitializer {
	private static Config config = new Config();

	private Player seen;
	private float side;
	private float ahead;
	private float vertical;
	private float turnRate;
	private float lastYaw;
	private float dip;
	private float dipSpeed;
	private float fallSpeed;
	private boolean wasOnGround = true;
	private float still;
	private float clock;
	private float crawlPhase;
	private float crawlAmount;

	@Override
	public void onInitializeClient() {
		config = Config.load();
		layer("move", this::move);
		layer("turn", this::turn);
		layer("landing", this::landing);
		layer("idle", this::idle);
		layer("crawl", this::crawl);
	}

	private void layer(String name, CameraEffect effect) {
		DristCam.register(ResourceLocation.fromNamespaceAndPath("drist-cam", name), (frame, pose) -> {
			if (frame.player() != seen) {      // новый мир или возрождение: старые скорости не тянем
				seen = frame.player();
				side = ahead = vertical = turnRate = dip = dipSpeed = fallSpeed = still = crawlAmount = 0;
				wasOnGround = true;
				lastYaw = frame.player().getViewYRot(frame.partialTick());
			}
			effect.apply(frame, pose);
		});
	}

	/** Крен вбок и лёгкий наклон по скорости, в блоках в секунду */
	private void move(CameraFrame frame, CameraPose pose) {
		Player player = frame.player();
		Vec3 v = player.isPassenger() ? Vec3.ZERO : player.getDeltaMovement().scale(20);
		float yaw = player.getViewYRot(frame.partialTick()) * Mth.DEG_TO_RAD;
		float right = (float) (-v.x * Mth.cos(yaw) - v.z * Mth.sin(yaw));
		float front = (float) (-v.x * Mth.sin(yaw) + v.z * Mth.cos(yaw));
		side = ease(side, right, 7, frame.seconds());
		ahead = ease(ahead, front, 6, frame.seconds());
		// на земле игра всегда держит небольшую скорость вниз, это не падение
		vertical = ease(vertical, player.onGround() ? 0 : (float) v.y, 5, frame.seconds());
		if (frame.firstPerson()) {
			pose.roll = Mth.clamp(side * .42f, -5, 5) * config.strafe;
			pose.pitch = (Mth.clamp(ahead * .16f, -1.5f, 2) + Mth.clamp(-vertical * .10f, -1, 3)) * config.speed;
		}
	}

	/** При резком повороте голова заваливается в сторону поворота */
	private void turn(CameraFrame frame, CameraPose pose) {
		float yaw = frame.player().getViewYRot(frame.partialTick());
		float moved = Mth.wrapDegrees(yaw - lastYaw);
		lastYaw = yaw;
		if (frame.seconds() > 0) {
			turnRate = ease(turnRate, Mth.clamp(moved / frame.seconds(), -500, 500), 6, frame.seconds());
		}
		if (frame.firstPerson()) {
			pose.roll = turnRate * .007f * config.turn;
		}
	}

	/** Пружина: чем выше упал, тем глубже проседает голова */
	private void landing(CameraFrame frame, CameraPose pose) {
		Player player = frame.player();
		boolean ground = player.onGround();
		if (!ground) {
			fallSpeed = Math.max(0, (float) -player.getDeltaMovement().y * 20);
		} else if (!wasOnGround && !player.isInWater() && fallSpeed > 4) {
			dipSpeed += Math.min(fallSpeed, 30) * .10f;
			fallSpeed = 0;
		}
		wasOnGround = ground;
		// маленькие шаги, иначе при низком fps пружина разлетится
		for (float left = frame.seconds(); left > 0; left -= .008f) {
			float step = Math.min(left, .008f);
			dipSpeed += (-170 * dip - 17 * dipSpeed) * step;
			dip += dipSpeed * step;
		}
		if (frame.firstPerson()) {
			pose.up = -dip * config.landing;
			pose.pitch = dip * 26 * config.landing;
		}
	}

	/** Стоишь - камера дышит, чем дольше, тем заметнее */
	private void idle(CameraFrame frame, CameraPose pose) {
		clock += frame.seconds();
		boolean moving = Math.abs(side) + Math.abs(ahead) > .4f || Math.abs(turnRate) > 8;
		still = ease(still, moving ? 0 : 1, moving ? 4 : .5f, frame.seconds());
		if (frame.firstPerson()) {
			float power = still * config.idle;
			pose.pitch = (Mth.sin(clock * 1.5f) * .22f + Mth.sin(clock * .61f) * .12f) * power;
			pose.yaw = Mth.sin(clock * .47f + 1) * .20f * power;
			pose.roll = Mth.sin(clock * .39f + 2) * .30f * power;
			pose.up = Mth.sin(clock * 1.5f) * .006f * power;
		}
	}

	/** Ползком корпус переваливается с локтя на локоть */
	private void crawl(CameraFrame frame, CameraPose pose) {
		float speed = Mth.sqrt(side * side + ahead * ahead);
		boolean on = frame.player().isVisuallyCrawling();
		crawlAmount = ease(crawlAmount, on ? Math.min(speed / 1.2f, 1) : 0, 6, frame.seconds());
		crawlPhase = (crawlPhase + frame.seconds() * speed * 3.4f) % (Mth.TWO_PI * 100);
		if (frame.firstPerson() && crawlAmount > .001f) {
			float power = crawlAmount * config.crawl;
			pose.roll = Mth.sin(crawlPhase) * 2.6f * power;
			pose.yaw = Mth.sin(crawlPhase + .6f) * .8f * power;
			pose.up = -Math.abs(Mth.cos(crawlPhase)) * .035f * power;
		}
	}

	public static void explosion(Vec3 pos, float power) {
		if (config.explosions > 0 && Minecraft.getInstance().player != null) {
			DristCam.shakeAt(pos, Math.min(power * .3f, 1.5f) * config.explosions, power * 9, .5f + power * .12f);
		}
	}

	private static float ease(float from, float to, float rate, float seconds) {
		return from + (to - from) * (1 - (float) Math.exp(-rate * seconds));
	}
}
