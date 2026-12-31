package ru.slaviki.horror.gear.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import ru.slaviki.horror.client.intruder.GrabView;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.intruder.Feast;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.voice.Ears;

/** Взгляд из камеры на штативе: игра рисует мир оттуда, а сам игрок остаётся на месте */
public final class CameraView {
	private static Entity eye;
	private static BlockPos at;
	private static int index = -1;
	private static int age;
	private static float noise;
	/** Помехи от него самого, без поблажек на то, что он в кадре: по ним сбивается картинка */
	private static float near;
	private static Glitch glitch = new Glitch(0);
	/** Можно ли нам поворачивать: камера свободна или крутим её мы. told - сервер уже ответил */
	private static boolean free, told;
	private static String driver = "";
	/** Когда другой отпустил камеру */
	private static int passedAt;
	/** Столько тиков экран говорит, что камера освободилась */
	private static final int TOLD = 80;
	private static float threat;
	/** Кто ест эту камеру, null - никто. held - она уже побывала у него в руке, cut - зубы сошлись, картинки больше нет */
	private static Intruder eater;
	private static boolean held, cut;
	/** Тик сцены на последнем кадре: feastAge сам сглаживает часы, поэтому между кадрами его не спрашиваем */
	private static float beat;
	/** Куда головка была повёрнута на штативе: ноги могут сломать, пока камеру несут */
	private static float hadYaw, hadPitch;
	private static final Feast.Spot SPOT = new Feast.Spot();
	/** Если камера сорвана, а того, кто её держит, всё нет: столько тиков ждём его, потом связи нет */
	private static final int WAITS = 60;
	/** Куда повёрнута. Угол не сворачивается в круг, чтобы поворот оставался плавным. */
	private static float yaw;
	private static final float[] ZOOMS = {1.0f, 1.6f, 2.4f};
	private static int zoomIdx = 0;
	private static float dragPitch;
	private static int step;
	/** Всё, на что смотрит камера, уже собрано отрисовщиком. Иначе вместо земли в кадре чёрная дыра */
	private static boolean drawn;
	/** Дольше этого помехами не прикрываем: лучше неполная картинка, чем никакой */
	private static final int BUILDS = 80;
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
	private static boolean moved;
	private static boolean hadGui;
	private static CameraType hadType;
	private static final List<TabletSound> SOUNDS = new ArrayList<>();

	private CameraView() {
	}

	static void start(GearNet.WatchStart p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null && mc.player != null) {
			if (mc.screen instanceof TabletScreen screen) {
				if (cut && p.pos().equals(at)) {
					return;
				}
				if (eye != null && p.pos().equals(at)) {
					yaw = yaw + Mth.wrapDegrees(p.yaw() - yaw);
					step = Math.round(p.pitch() / 15.0F);
					moved = false;
					index = p.index();
					screen.show(index);
				} else {
					ChunkPos center = new ChunkPos(p.pos());
					if (!p.pos().equals(at)) {
						zoomIdx = 0;
						dragPitch = 0;
						MonitorCapture.yieldCameraChunks();
						((CameraChunks)mc.level.getChunkSource()).slaviki$openCamera(center, 4);
						age = 0;
						drawn = false;
						staring = 0.0F;
						threat = 0.0F;
						noise = 0.0F;
						near = 0;
						glitch = new Glitch(mc.level.getGameTime());
						free = told = false;
						passedAt = -TOLD;
						NightEye.open(mc.level, p.pos());
						eater = null;
						held = cut = false;
					}

					if (eye == null) {
						hadGui = mc.options.hideGui;
						hadType = mc.options.getCameraType();
					}

					Vec3 lens = TripodEntity.lens(p.pos(), p.yaw(), p.pitch());
					eye = EntityType.MARKER.create(mc.level);
					if (eye != null) {
						eye.moveTo(lens.x, lens.y, lens.z, p.yaw(), p.pitch());
						eye.setOldPosAndRot();
						yaw = p.yaw();
						step = Math.round(p.pitch() / 15.0F);
						moved = false;
						at = p.pos();
						index = p.index();
						screen.show(index);
						mc.options.hideGui = true;
						mc.options.setCameraType(CameraType.FIRST_PERSON);
						mc.setCameraEntity(eye);
					}
				}
			} else {
				GearClient.send(new GearNet.TabletAction(-2));
			}
		}
	}

	/** Сервер сказал, кто крутит эту камеру */
	static void steer(GearNet.Steer p) {
		if (eye != null) {
			if (told && !free && p.free()) {
				passedAt = age;
			}
			told = true;
			free = p.free();
			driver = p.driver();
			moved &= free;
		}
	}

	/** null - про руль сказать нечего: сервер ещё не ответил или камеру уже держит Intruder */
	static TabletArt.Wheel wheel() {
		return !told || gripped() ? null : new TabletArt.Wheel(free, driver, free && driver.isEmpty() && age - passedAt < TOLD);
	}

	private static boolean gripped() {
		return eater != null && beat >= Feast.REACH;
	}

	/** Вернуть взгляд игроку. Можно звать сколько угодно раз. */
	static void stop() {
		zoomIdx = 0;
		dragPitch = 0;
		if (eye != null) {
			Minecraft mc = Minecraft.getInstance();
			if (moved && mc.getConnection() != null) {
				moved = false;
				GearClient.send(new GearNet.Aim(Mth.wrapDegrees(yaw), step));
			}

			if (mc.getCameraEntity() == eye) {
				mc.setCameraEntity(mc.player);
			}

			mc.options.hideGui = hadGui;
			mc.options.setCameraType(hadType);
			if (!cut) {      // последний хруст в динамике дозвучит и без картинки
				SOUNDS.forEach(mc.getSoundManager()::stop);
			}
			SOUNDS.clear();
			if (mc.level != null) {
				((CameraChunks)mc.level.getChunkSource()).slaviki$closeCamera();
			}

			eye = null;
			at = null;
			index = -1;
			staring = 0.0F;
			threat = 0.0F;
			noise = 0.0F;
			near = 0;
			eater = null;
			held = cut = false;
		}
	}

	static void tick(Minecraft mc) {
		if (eye != null) {
			if (mc.level != null && mc.player != null && eye.level() == mc.level && mc.getCameraEntity() == eye && mc.screen instanceof TabletScreen) {
				age++;
				// чужой поворот приходит через тик, поэтому за ним взгляд едет, а не прыгает
				float turn = told && !free ? eye.getYRot() + Mth.wrapDegrees(yaw - eye.getYRot()) * .5f : yaw;
				Vec3 lens = TripodEntity.lens(at, turn, step * 15);
				eye.setOldPosAndRot();
				eye.setPos(lens);
				eye.setYRot(turn);
				eye.setXRot(Mth.lerp(0.55F, eye.getXRot(), step * 15));
				eater = cut ? null : Meal.of(at);
				TripodEntity tripod = tripod();
				if (eater == null && (held || tripod != null && tripod.headless() && age > WAITS)) {
					cut();      // сцену сорвали с камерой в руке: картинки оттуда уже не будет
				}
				Shot shot = shot(eye, 0);
				if (shot != null) {
					eye.setPos(shot.at);
					eye.setYRot(shot.yaw);
					eye.setXRot(shot.pitch);
				} else if (cut) {
					eye.setPos(eye.xo, eye.yo, eye.zo);
				} else if (eater == null) {
					stares(lens);
				}

				if (!drawn && age > 8 && age % 2 == 0) {
					BlockPos hole = hole(mc);
					drawn = hole == null || age > BUILDS;
					if (hole != null && drawn) {
						LOG.warn("Камера {}: участок у {} не собран за {} тиков", at.toShortString(), hole.toShortString(), age);
					}
				}

				if (moved && age % 2 == 0) {
					moved = false;
					GearClient.send(new GearNet.Aim(Mth.wrapDegrees(yaw), step));
				}

				if (age % 4 == 1) {
					threat = clientInterference(mc.level, eye.position());
					close = threat;
					Vec3 look = Vec3.directionFromRotation(eye.getXRot(), yaw);

					for (Entity one : mc.level.getEntities((Entity)null, new AABB(lens, lens).inflate(SHOWN), e -> Threats.of(e) != null && !hiddenThreat(e))) {
						Vec3 to = one.position().add(0.0, one.getBbHeight() * 0.5, 0.0).subtract(lens);
						boolean front = look.dot(to.normalize()) > 0.4;
						if (to.length() < 4) {
							threat = Math.min(threat, front ? 0.12F : 0.6F);
						} else if (front) {
							threat = Math.min(threat, TORN);
						}
					}
				}
				if (eater != null) {
					threat = close = CLEAN;
				}

				noise = Mth.lerp(0.25F, noise, threat);
				near = Mth.lerp(.15f, near, close);
				glitch.tick(near);
				if (noise > 0.3F && age % 25 == 0) {
					mc.player.playNotifySound(Things.STATIC, SoundSource.PLAYERS, noise * 0.8F * 0.75F, 1.0F);
				}
			} else {
				stop();
			}
		}
	}

	/** Угроза скрыта под чужим обликом, личной маской или маскарадом: приборы и помехи на неё молчат */
	static boolean hiddenThreat(Entity e) {
		return Threats.masked(e) || ru.slaviki.horror.client.intruder.VeilsClient.mask(e.getId()) != null
				|| (e instanceof Intruder b && b.guise() != Intruder.Guise.NONE);
	}

	/** Клиентская сила помех: дополнительно учитывает личные маски Veils и маскарад */
	static float clientInterference(net.minecraft.world.level.Level level, Vec3 at) {
		float worst = 0;
		for (Entity entity : level.getEntities((Entity) null, new AABB(at, at).inflate(48), e -> Threats.of(e) != null)) {
			Threats.Threat threat = Threats.of(entity);
			if (threat != null && !hiddenThreat(entity)) {
				worst = Math.max(worst, 1 - (float) entity.position().distanceTo(at) / threat.interference());
			}
		}
		return Math.max(0, worst);
	}

	private static float close;
	/** Он стоит в кадре поодаль: снега не больше этого, чтобы его самого было видно, пугают срывы (Glitch). Ближе скольких блоков это уже он, а не точка */
	private static final float TORN = .35f;
	private static final double SHOWN = 14;
	/** Пока он занят этой самой камерой, картинка почти чистая: пугать должно лицо, а не помехи */
	private static final float CLEAN = .1f;
	/** Ближе скольких блоков до лица камера сама поднимает на него взгляд */
	private static final double PEERS = 1.5;

	/** Он вплотную рассматривает камеру, но не трогает её: в кадре его лицо, а не лоб и не живот, на какой бы высоте он ни согнулся */
	private static void stares(Vec3 lens) {
		Vec3 face = GrabView.feedFace();
		if (face != null && face.subtract(lens).horizontalDistance() < PEERS) {
			Vec3 to = face.subtract(lens);
			float aside = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(to.z, to.x)) - 90.0F - yaw);
			if (Math.abs(aside) < 45.0F) {
				staring = Math.min(1.0F, staring + 0.1F);
				float blend = staring * staring * (3.0F - 2.0F * staring);
				float pitch = (float)(-Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
				eye.setYRot(Mth.rotLerp(0.42F, eye.yRotO, yaw + aside * blend));
				eye.setXRot(Mth.lerp(0.42F, eye.xRotO, Mth.lerp(blend, step * 15, pitch)));
				return;
			}
		}

		staring = 0.0F;
	}

	private static float staring;

	/** Объектив в этом кадре. Углы в градусах, roll - завал по часовой стрелке, если смотреть из камеры */
	public record Shot(Vec3 at, float yaw, float pitch, float roll) {
	}

	/** Где объектив, если им распоряжается сцена Feast. null - камера стоит на штативе и смотрит сама */
	public static Shot shot(Entity from, float partial) {
		if (eye == null || from != eye || eater == null || eater != Meal.of(at) || cut) {
			return null;
		}
		float t = beat = eater.feastAge(partial);
		if (t < Feast.REACH) {
			return null;
		}
		TripodEntity tripod = tripod();
		if (tripod != null && t >= Feast.GRAB && !tripod.taken(t)) {
			return null;       // на то же место поставили новую камеру: её он не держит
		}
		if (tripod != null) {
			hadYaw = tripod.yaw(partial);
			hadPitch = tripod.pitch();
		}
		if (t < Feast.GRAB) {
			// головку разворачивает он, а не хозяин: взгляд переходит от своего поворота к настоящему
			float in = (float) Mth.smoothstep(Mth.clamp((t - Feast.REACH) / 8, 0, 1));
			float turn = Mth.rotLerp(in, Mth.rotLerp(partial, eye.yRotO, eye.getYRot()), hadYaw), nod = Mth.lerp(in, Mth.lerp(partial, eye.xRotO, eye.getXRot()), hadPitch);
			return new Shot(TripodEntity.lens(at, turn, nod), turn, nod, 0);
		}
		held = true;
		if (t >= Feast.BITE) {
			cut();
			t = Feast.BITE;
		}
		Meal.Axes axes = Meal.Axes.of(eater, partial);
		Vec3 pivot = axes.in(TripodEntity.pivot(at)), mouth = axes.in(Meal.mouth(eater, partial));
		Feast.carry(t, (float) pivot.x, (float) pivot.y, (float) pivot.z, Mth.wrapDegrees(hadYaw - axes.yaw() - 180) * Mth.DEG_TO_RAD, hadPitch * Mth.DEG_TO_RAD,
				(float) mouth.x, (float) mouth.y, (float) mouth.z, SPOT);
		float turn = axes.yaw() + 180 + SPOT.yaw * Mth.RAD_TO_DEG, nod = SPOT.pitch * Mth.RAD_TO_DEG;
		return new Shot(TripodEntity.lens(axes.out(new Vec3(SPOT.x, SPOT.y, SPOT.z)), turn, nod), turn, nod, SPOT.roll * Mth.RAD_TO_DEG);
	}

	/** Зубы сошлись: экран гаснет в этом же кадре, а сервер закроет канал через несколько тиков */
	private static void cut() {
		cut = true;
		moved = false;
		TabletScreen.lost();
	}

	/** Камера сейчас у него в руке, а мы смотрим из неё */
	public static boolean carried() {
		return held && !cut && eater != null;
	}

	/** Штатив этой камеры, null - ног уже нет или участок не загружен */
	static TripodEntity tripod() {
		var level = Minecraft.getInstance().level;
		return at != null && level != null && level.getBlockEntity(at) instanceof TripodEntity tripod ? tripod : null;
	}

	/** Повернуть на столько градусов и шагов наклона. Серверу уходит раз в два тика. */
	static void aim(float degrees, int steps) {
		if (eye != null && ready() && free && !gripped()) {
			yaw += degrees;
			step = Math.clamp(step + steps, TripodEntity.UP, TripodEntity.DOWN);
			moved = true;
		}
	}

	static float zoom() {
		return ZOOMS[zoomIdx];
	}

	public static double fov() {
		return TripodEntity.FOV / zoom();
	}

	static void cycleZoom() {
		zoomIdx = (zoomIdx + 1) % ZOOMS.length;
	}

	static void zoomBy(int dir) {
		zoomIdx = Mth.clamp(zoomIdx + dir, 0, ZOOMS.length - 1);
	}

	static void drag(double dx, double dy) {
		if (!active() || !ready() || !free || gripped()) {
			return;
		}
		aim((float) (-dx * .45 / zoom()), 0);
		dragPitch += (float) dy;
		while (Math.abs(dragPitch) >= 16f) {
			aim(0, dragPitch > 0 ? 1 : -1);
			dragPitch -= Math.signum(dragPitch) * 16f;
		}
	}

	static float yaw() {
		return yaw;
	}

	public static boolean active() {
		return eye != null;
	}

	static boolean isAt(BlockPos pos) {
		return eye != null && pos.equals(at);
	}

	static int index() {
		return index;
	}

	static float noise() {
		return noise;
	}

	static Glitch glitch() {
		return glitch;
	}

	/** Лучами по кадру: место, которое должно быть видно, а его участок ещё не собран. null - дыр нет */
	private static BlockPos hole(Minecraft mc) {
		Vec3 from = eye.position();
		for (int down = -30; down <= 30; down += 15) {
			for (int side = -45; side <= 45; side += 15) {
				Vec3 to = from.add(Vec3.directionFromRotation(eye.getXRot() + down, eye.getYRot() + side).scale(40));
				var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.VISUAL,
						net.minecraft.world.level.ClipContext.Fluid.ANY, net.minecraft.world.phys.shapes.CollisionContext.empty()));
				if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS && !mc.levelRenderer.isSectionCompiled(hit.getBlockPos())) {
					return hit.getBlockPos();
				}
			}
		}
		return null;
	}

	/** Чанк камеры уже здесь, собран, и рядом с ней есть что показать */
	static boolean ready() {
		Minecraft mc = Minecraft.getInstance();
		TripodEntity tripod = tripod();
		return eye != null && !cut && drawn && mc.level != null && mc.level.getChunkSource().hasChunk(at.getX() >> 4, at.getZ() >> 4)
				&& (tripod == null || !tripod.headless() || eater != null);      // камера в руке, а самой руки ещё не прислали
	}

	/**
	 * Откуда ванильный отрисовщик считает сетку участков мира. Обычно от игрока, и для камеры рядом с ним это годится:
	 * тогда при закрытии планшета ничего не перестраивается. Далёкая камера без этого показала бы пустоту.
	 */
	public static Vec3 grid(Player player) {
		Vec3 monitor = MonitorCapture.grid(player);
		if (monitor != null) {
			return monitor;
		}
		if (eye == null) {
			return null;
		}
		int reach = Minecraft.getInstance().options.getEffectiveRenderDistance() - Watch.RADIUS;
		return new ChunkPos(at).getChessboardDistance(player.chunkPosition()) > Math.max(0, reach) ? eye.position() : null;
	}

	static Vec3 seen(Vec3 point) {
		return eye == null ? null : Ears.seen(point.subtract(eye.position()), eye.getYRot(), eye.getXRot());
	}

	/** Слышим по-прежнему своими ушами, а звуки у камеры идут из динамика планшета: тихо и без направления */
	public static SoundInstance hear(SoundInstance sound) {
		Minecraft mc = Minecraft.getInstance();
		if (eye == null || mc.player == null || sound.isRelative() || sound.getAttenuation() == Attenuation.NONE || sound instanceof TabletSound.Beside) {
			return sound;
		}

		if (sound instanceof TickableSoundInstance && sound.isLooping()) {
			return sound;
		}

		WeighedSoundEvents choice = sound.resolve(mc.getSoundManager());
		if (choice == null) {
			return sound;
		}

		Vec3 from = new Vec3(sound.getX(), sound.getY(), sound.getZ());
		if (!Ears.tablet(from.distanceTo(eye.position()), from.distanceTo(mc.player.getEyePosition()), TabletSound.range(sound))) {
			return sound;
		}

		SOUNDS.removeIf(old -> !mc.getSoundManager().isActive(old));
		TabletSound quiet = new TabletSound(sound, choice);
		SOUNDS.add(quiet);
		return quiet;
	}
}
