package ru.slaviki.horror.gear.client;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.client.DarkNight;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.Tape;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Storm;

/** VHS-камера на лбу: видоискатель и лента с последними 20 секундами без читерного радара и лишних лагов. */
final class HeadCam {
	private static final Logger LOG = LogUtils.getLogger();
	private static final int GAP = 1000 / Tape.FPS;
	/** Снятую и снова надетую камеру не склеиваем в одну запись */
	private static final int CUT = 2000;
	private static final int SEND_PER_TICK = 4;
	private static final int BACKLOG = 6;

	private static final ExecutorService CODER = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "slaviki-vhs");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});
	/** Трогает только поток CODER */
	private static final ArrayDeque<Tape.Frame> RING = new ArrayDeque<>();
	private static final Film FILM = new Film(Tape.WIDTH, Tape.HEIGHT);
	private static final Jpeg.Encoder ENCODER = new Jpeg.Encoder();

	static List<Tape.Frame> snapshot() {
		return java.util.concurrent.CompletableFuture.supplyAsync(() -> List.copyOf(RING), CODER).join();
	}
	private static final AtomicInteger PENDING = new AtomicInteger();

	private static final Strap STRAP = new Strap();

	private static Grabber grabber;
	private static boolean broken;
	private static boolean filming;
	private static long shotAt;
	private static float noise;
	private static float targetNoise;
	private static float ambientWobble;
	private static int ambientTicks;
	private static int frame;
	private static int saved;

	private static UUID tape;
	private static ArrayDeque<Tape.Frame> outbox;

	private HeadCam() {
	}

	static boolean filming() {
		return filming;
	}

	static float noise() {
		return noise;
	}

	private static ItemStack worn(Minecraft mc) {
		return mc.player == null ? ItemStack.EMPTY : mc.player.getItemBySlot(EquipmentSlot.HEAD);
	}

	static void tick(Minecraft mc) {
		ItemStack head = worn(mc);
		filming = mc.level != null && mc.player != null && mc.player.isAlive() && head.is(Things.HEADCAM) && Battery.works(head);
		if (filming) {
			frame++;
			if (!mc.isPaused() && frame % 5 == 0) {
				float threat = closeVisibleThreat(mc);
				float ambient = ambientNoise(mc);
				targetNoise = Math.min(1f, Math.max(threat, ambient));
			}
			noise = Mth.lerp(0.18f, noise, targetNoise);
		} else {
			noise = 0f;
			targetNoise = 0f;
			ambientWobble = 0f;
			ambientTicks = 0;
		}
		saved = Math.max(0, saved - 1);
		while (GearClient.SAVE.consumeClick()) {
			if (filming) {
				GearClient.send(GearNet.SaveTape.INSTANCE);
			}
		}
		if (outbox != null && mc.getConnection() != null) {
			for (int i = 0; i < SEND_PER_TICK && outbox != null; i++) {
				Tape.Frame next = outbox.poll();
				if (next == null) {
					outbox = null;
					break;
				}
				GearClient.send(new GearNet.SendFrame(tape, outbox.size(), next));
			}
		}
	}

	/** Нечестного радара нет: помехи от угрозы возникают только в упор (<9 блоков), прямо в кадре и без стен */
	private static float closeVisibleThreat(Minecraft mc) {
		Vec3 eye = mc.player.getEyePosition();
		Vec3 look = mc.player.getViewVector(1f);
		float worst = 0f;
		for (Entity e : mc.level.getEntities(mc.player, new AABB(eye, eye).inflate(9.5),
				candidate -> candidate.isAlive() && !candidate.isInvisible() && Threats.of(candidate) != null && !CameraView.hiddenThreat(candidate))) {
			Vec3 target = e.position().add(0.0, e.getBbHeight() * 0.55, 0.0);
			Vec3 to = target.subtract(eye);
			double dist = to.length();
			if (dist >= 9.0 || (dist > 0.5 && look.dot(to.scale(1.0 / dist)) <= 0.25)) {
				continue;
			}
			if (dist >= 1.0 && !Sight.clear(mc.level, eye, target, 1)) {
				continue;
			}
			float s = Mth.clamp((9.0f - (float) dist) / 7.0f, 0f, 1f) * 0.85f;
			if (s > worst) {
				worst = s;
			}
		}
		return worst;
	}

	/** Фоновая дрожь ленты (погода, молния, редкие сбои трекинга), чтобы рябь не работала детектором */
	private static float ambientNoise(Minecraft mc) {
		if (ambientTicks > 0) {
			ambientTicks -= 5;
		} else if (mc.level.random.nextInt(300) == 0) {
			ambientTicks = 20 + mc.level.random.nextInt(25);
			ambientWobble = 0.10f + mc.level.random.nextFloat() * 0.10f;
		} else {
			ambientWobble = 0f;
		}
		float storm = Storm.force(mc.level, 1f) * 0.14f;
		float flash = DarkNight.flash() * 0.35f;
		return Math.max(ambientWobble, Math.max(storm, flash));
	}

	/** Пора ли снимать следующий кадр */
	static boolean due() {
		return filming && !broken && !Minecraft.getInstance().isPaused() && Util.getMillis() - shotAt >= GAP;
	}

	/** Забрать готовый кадр без лишних запросов к видеокарте, когда нового снимка на этом кадре не было */
	static void pollOnly() {
		if (grabber != null && grabber.hasPending()) {
			for (Grabber.Shot shot; (shot = grabber.poll()) != null; ) {
				encode(shot);
			}
		}
	}

	/** 12 раз в секунду снять уменьшенный кадр. Ждать видеокарту не будем никогда: не готово - кадр пропущен. */
	static void capture(RenderTarget screen) {
		pollOnly();
		Minecraft mc = Minecraft.getInstance();
		long now = Util.getMillis();
		if (filming && mc.isPaused()) {
			shotAt = now;
		}
		if (!filming || broken || now - shotAt < GAP) {
			return;
		}
		if (now - shotAt > CUT) {
			CODER.execute(() -> {
				RING.clear();
				FILM.cut();
			});
		}
		shotAt = now;
		try {
			if (grabber == null) {
				grabber = new Grabber(Tape.WIDTH, Tape.HEIGHT);
			}
			STRAP.move(mc.player, mc.getTimer().getGameTimeDeltaPartialTick(true), now);
			float w = screen.width * Strap.KEEP, h = screen.height * Strap.KEEP;
			int x = Math.round((screen.width - w) / 2 * (1 + STRAP.x())), y = Math.round((screen.height - h) / 2 * (1 + STRAP.y()));
			grabber.grab(screen.frameBufferId, x, y, x + Math.round(w), y + Math.round(h), Math.round(noise * 100));
		} catch (RuntimeException e) {
			broken = true;
			LOG.error("Запись с головы выключена", e);
		}
	}

	private static void encode(Grabber.Shot shot) {
		if (PENDING.get() >= BACKLOG) {
			return;
		}
		PENDING.incrementAndGet();
		CODER.execute(() -> {
			try {
				RING.add(new Tape.Frame(shot.tag(), ENCODER.encode(FILM.developBgra(shot.bgra()), Tape.WIDTH, Tape.HEIGHT, Tape.MAX_FRAME)));
				while (RING.size() > Tape.MAX_FRAMES) {
					RING.removeFirst();
				}
			} catch (IOException e) {
				LOG.warn("Кадр потерян", e);
			} finally {
				PENDING.decrementAndGet();
			}
		});
	}

	/** Сервер просит последние count кадров для кассеты */
	static void upload(UUID id, int count) {
		var connection = Minecraft.getInstance().getConnection();
		saved = 60;
		CODER.execute(() -> {
			List<Tape.Frame> all = new ArrayList<>(RING);
			List<Tape.Frame> last = all.subList(Math.max(0, all.size() - Math.min(count, Tape.MAX_FRAMES)), all.size());
			ArrayDeque<Tape.Frame> frames = new ArrayDeque<>(last);
			Minecraft.getInstance().execute(() -> {
				if (Minecraft.getInstance().getConnection() == connection && !frames.isEmpty()) {
					tape = id;
					outbox = frames;
				}
			});
		});
	}

	static void hud(GuiGraphics gui, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!filming || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen() || mc.level == null) {
			return;
		}
		long time = mc.level.getDayTime();
		VhsArt.draw(new GuiCanvas(gui, mc.font), new VhsArt.State(Battery.part(worn(mc)), time, Night.day(time), noise, saved / 20f, frame, 0f));
	}

	static void forget() {
		outbox = null;
		tape = null;
		filming = false;
		noise = 0f;
		targetNoise = 0f;
		ambientWobble = 0f;
		ambientTicks = 0;
		CODER.execute(RING::clear);
	}

	static void close() {
		TapeBody.close();
		if (grabber != null) {
			grabber.close();
			grabber = null;
		}
		CODER.execute(ENCODER::close);
		broken = true;
	}
}
