package ru.slaviki.horror.client.intruder;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ru.drist.cam.api.CameraPose;
import ru.drist.cam.api.DristCam;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.intruder.Grab;
import ru.slaviki.horror.intruder.Intruder;

/**
 * Схватил. Обе руки на голове, рывок - и тут же крик в лицо с раскрытой до предела пастью, которая в конце накрывает целиком. Убивая, делает
 * ровно то же, только темнота уже не кончается. Всё это поза тела и камера, а не картинка поверх экрана: голова сама встаёт
 * на нужное расстояние от глаз человека, где бы тот ни стоял и ни лежал.
 */
public final class GrabView {
	private static int left;
	private static int length = 1;
	private static int by;
	/** Минус - через столько тиков ударит криком, 0 - кричит сразу */
	private static int quiet;
	private static boolean eats;
	private static int after;
	/** Где сейчас его лицо в мире: туда и смотрит человек */
	private static Vec3 face;
	/** Последние тики крика - темнота, и сколько потом светлеет. Короткий бросок обходится без неё */
	private static final int DARK = 6, FADE = 9, SHORT = 20;
	/** Съел: темнота держится, пока человек не очнётся, иначе между смертью и сном мелькает мир */
	private static final int DEAD = 40;

	private GrabView() {
	}

	/** 0..1, насколько всё плохо: для виньетки и зерна */
	public static float force(float partial) {
		return left <= 0 ? 0 : Mth.clamp((length - left + partial) / 4, 0, 1);
	}

	/** 0..1, кричит ли этот прямо в лицо: тогда лицо видно и в полной темноте */
	static float faces(Intruder body) {
		return left > 0 && body.getId() == by ? force(0) : body.getId() == peer ? .6f : 0;
	}

	/** Он держит взгляд: лежачий тоже смотрит туда, куда решено здесь */
	public static boolean leads() {
		return left > 0;
	}

	/** Тиков от удара криком, минус - ещё молчит */
	private static float now(float partial) {
		return length - left + partial + Math.min(0, quiet);
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Grab.TYPE, (grab, context) -> {
			boolean fresh = left <= 0;
			left = length = grab.ticks();
			by = grab.entity();
			quiet = grab.quiet();
			eats = grab.eats();
			after = 0;
			face = null;
			if (fresh) {
				DristCam.shake(1.0f, .70f);
			}
			// мир глохнет: остаётся только он. Крик страшнее от этой тишины, а не от громкости
			for (SoundSource source : new SoundSource[]{SoundSource.MUSIC, SoundSource.AMBIENT, SoundSource.WEATHER, SoundSource.RECORDS}) {
				context.client().getSoundManager().stop(null, source);
			}
		});
		ClientTickEvents.START_CLIENT_TICK.register(GrabView::tick);
		DristCam.register(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "grab"), (frame, pose) -> {
			if (left > 0) {
				camera(pose, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
			}
		});
		HudRenderCallback.EVENT.register((gui, delta) -> {
			float black = black(delta.getGameTimeDeltaPartialTick(false));
			if (black > 0) {
				gui.fill(0, 0, gui.guiWidth(), gui.guiHeight(), (int) (black * 255) << 24);
			}
		});
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (after > 0) {
			after--;
		}
		if (left <= 0 || player == null || mc.level == null) {
			left = 0;
			return;
		}
		left--;
		if (left == 0 && (eats || length + quiet > SHORT)) {
			after = eats ? FADE + DEAD : FADE;
		}
		KeyMapping.releaseAll();
		if (mc.screen != null) {
			mc.setScreen(null);
		}
		if (mc.level.getEntity(by) instanceof Intruder body) {
			Vec3 to = (face != null ? face : body.eyes().add(0, -.18, 0)).subtract(mc.gameRenderer.getMainCamera().getPosition());
			float yaw = (float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90;
			float pitch = Mth.clamp((float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance())), -84, 84);
			// голову дёргает к нему рывком
			player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * .78f);
			player.setXRot(player.getXRot() + (pitch - player.getXRot()) * .78f);
		}
	}

	/** Рывок: сразу в полную силу и за несколько тиков гаснет. t - тиков от рывка */
	private static float kick(float t, float fades) {
		return t < 0 ? 0 : t < 1 ? t : (float) Math.exp((1 - t) / fades);
	}

	private static float jolt(int step, int salt) {
		long hash = (step * 31L + salt) * 0x9E3779B97F4A7C15L;
		return ((hash >>> 40 & 1023) / 511.5f - 1);
	}

	private static void camera(CameraPose pose, float partial) {
		float t = now(partial);
		if (t < 0) {
			float pull = Mth.clamp((t - quiet) / -quiet, 0, 1);
			float side = (by & 1) == 0 ? 1 : -1;
			pose.roll += side * (11.5f * pull + 2.5f * Mth.sin(pull * Mth.PI));
			pose.yaw += side * 2.5f * pull;
			pose.forward += .14f * pull;
			pose.fov -= 13 * pull;
			return;
		}
		// удар: обзор распахивается, голову отбрасывает, и тут же всё сжимается обратно
		pose.fov += t < 1.2f ? 24 * t / 1.2f : Mth.lerp(Math.min(1, (t - 1.2f) / 4.2f), 24, -8);
		pose.pitch -= 17 * kick(t, 2.2f);
		// трясёт рывками, по кадру на тик, а не волной: так дёргается схваченный человек
		float shock = 1 + .40f * Math.max(0, Mth.sin(t * 2.1f)) * (float) Math.exp(-t / 8);
		float power = (.42f + .92f * (float) Math.exp(-t / 4.5f)) * shock;
		int step = (int) t;
		pose.roll += jolt(step, 1) * 10 * power;
		pose.pitch += jolt(step, 2) * 5.2f * power;
		pose.yaw += jolt(step, 3) * 4.6f * power;
	}

	// ---------- что делает голова ----------

	/** Пасть накрывает за столько тиков */
	private static final int PLUNGE = 3;

	/** На каком тике от крика станет темно */
	private static int swallows() {
		return eats ? Grab.SWALLOW : length + quiet > SHORT ? length + quiet - DARK : Integer.MAX_VALUE;
	}

	/** Крик и пасть обрываются чернотой. Потом глаза открываются, а перед ними уже ничего. */
	public static float black(float partial) {
		if (left > 0) {
			float t = now(partial);
			return t > swallows() ? 1 : 0;
		}
		return after > 0 ? Mth.clamp((after - partial) / FADE, 0, 1) : 0;
	}

	/** 0..1, сколько крови в глазах: заливает, когда зубы сходятся */
	public static float blood(float partial) {
		if (left <= 0 || !eats) {
			return 0;
		}
		float x = Mth.clamp((now(partial) - Grab.SWALLOW + 4) / 2.2f, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/**
	 * Ставит голову так, чтобы между зубами и глазами человека было ровно столько, сколько нужно в этот миг.
	 * Кости уже стоят в обычной позе; State правится, а кости после этого надо поставить ещё раз.
	 */
	static void act(Intruder body, Skeleton.State s, Skeleton bones, float partial) {
		s.stretch = 0;
		s.graspL = s.graspR = 1;
		s.holdX = 0;
		s.holdY = Skeleton.HOLD_Y;
		s.holdZ = Skeleton.HOLD_Z;
		if (body.getId() == peer) {
			aim(body, s, bones, lens(body, partial), peerGap, 0, 0, 0, 0, partial);
			return;
		}
		if (left <= 0 || body.getId() != by) {
			return;
		}
		Vector3f lens = lens(body, partial);
		s.holdX = Mth.clamp(lens.x, -.5f, .5f);
		s.holdY = lens.y + .04f;
		s.holdZ = Mth.clamp(lens.z - .28f, .5f, 1.9f);       // ладони по бокам от глаз, пальцы уже за краем кадра
		float t = now(partial), gap, chin = -.20f, shiver = 0;
		if (t < 0) {
			// обе руки разом, и лицо уже летит навстречу с раскрытой пастью
			float in = Mth.clamp((t - quiet) / -quiet, 0, 1);
			s.graspL = s.graspR = in;
			s.jaw = 1.4f * in;
			s.tilt = 0;
			gap = Mth.lerp(in * in, 1.6f, .85f);
			chin = -.08f;
		} else {
			s.jaw = t < .9f ? 1.4f + .7f * t / .9f : 2.1f - .26f * Math.abs(jolt((int) t, 5));
			gap = t < 1.0f ? Mth.lerp(t / 1.0f, .85f, .22f) : Mth.lerp(Math.min(1, (t - 1.0f) / 4.5f), .22f, .38f);
			gap += .05f * jolt((int) t, 4) * (1 + .5f * (float) Math.exp(-t / 4));
			// голова прямо: орёт в глаза, а не крутится. Дрожит от крика, и только
			s.tilt = jolt((int) t, 6) * .09f;
			shiver = jolt((int) t, 7) * .045f;
			float over = Mth.clamp((t - swallows() + PLUNGE) / PLUNGE, 0, 1);
			gap = Mth.lerp(over * over, gap, .02f);
		}
		aim(body, s, bones, lens, gap, 0, 0, chin, shiver, partial);
	}

	/** Зубы того, кто ест камеру, когда он её поднял: сюда Feast.carry и несёт объектив. Место в мире, тело для этого рисовать не надо */
	public static Vec3 mouth(Intruder body, float partial) {
		return world(body, Meal.MOUTH, partial);
	}

	/** Точка из осей тела в мир */
	static Vec3 world(Intruder body, Vector3f at, float partial) {
		float turn = Mth.rotLerp(partial, body.yBodyRotO, body.yBodyRot) * Mth.DEG_TO_RAD, cos = Mth.cos(turn), sin = Mth.sin(turn);
		return body.getPosition(partial).add(at.x * cos - at.z * sin, at.y + body.sunk(partial), at.x * sin + at.z * cos);
	}

	/** И обратно: точка мира в осях тела */
	static Vector3f local(Intruder body, Vec3 at, float partial) {
		Vec3 to = at.subtract(body.getPosition(partial));
		float turn = Mth.rotLerp(partial, body.yBodyRotO, body.yBodyRot) * Mth.DEG_TO_RAD, cos = Mth.cos(turn), sin = Mth.sin(turn);
		return new Vector3f((float) (to.x * cos + to.z * sin), (float) (to.y - body.sunk(partial)), (float) (to.z * cos - to.x * sin));
	}

	/** Лицо того, кто стоит вплотную к камере, из которой смотрят с планшета, и место, куда он поднимает её в руках */
	private static Vec3 feedFace, feedSpot;
	private static long feedAt;

	/** null - рядом с камерой никого */
	public static Vec3 feedFace() {
		return fed() ? feedFace : null;
	}

	public static Vec3 feedSpot() {
		return fed() ? feedSpot : null;
	}

	private static boolean fed() {
		var level = Minecraft.getInstance().level;
		return feedFace != null && level != null && Math.abs(level.getGameTime() - feedAt) <= 3;
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/** Склонился над лежащим и просто смотрит: никого не держит, ничего не решает. -1 - никто */
	private static int peer = -1;
	private static float peerGap;
	private static Vec3 peerFace;

	public static void peer(int entity, float gap) {
		if (entity != peer) {
			peerFace = null;
		}
		peer = entity;
		peerGap = gap;
	}

	/** Где лицо склонившегося, null - ещё не нарисован */
	public static Vec3 peerFace() {
		return peerFace;
	}

	/** Поворот головы и вытянутая шея: зубы в gap блоках от точки рядом с глазами человека, turn - насколько отвернулся */
	private static void aim(Intruder body, Skeleton.State s, Skeleton bones, Vector3f lens, float gap, float side, float drop, float chin, float turn, float partial) {
		float far = 1;
		// шея подаётся за взглядом, поэтому место черепа уточняется
		for (int i = 0; i < 3; i++) {
			bones.pose(s);
			Vector3f to = new Vector3f(lens).add(side, drop, 0).sub(bones.nape);
			far = to.length();
			s.yaw = (float) -Math.atan2(to.x, to.z) + turn;
			s.pitch = (float) -Math.asin(Mth.clamp(to.y / far, -1, 1)) + Skeleton.nod(s) + chin;
		}
		s.stretch = Mth.clamp(far - Skeleton.TEETH - Math.max(gap, glass(body, partial)), -.25f, 1.6f);
	}

	/** Между ними стекло: лицо в него упирается, а не проходит насквозь. Сколько от глаз человека до стекла, 0 - ничего нет */
	private static float glass(Intruder body, float partial) {
		Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
		Vec3 to = body.getEyePosition(partial);
		to = new Vec3(to.x, eye.y, to.z);
		var hit = body.level().clip(new net.minecraft.world.level.ClipContext(eye, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, body));
		return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? 0 : (float) hit.getLocation().distanceTo(eye) + .16f;
	}

	/** Глаза человека в координатах модели */
	private static Vector3f lens(Intruder body, float partial) {
		Vector3f lens = local(body, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), partial);
		// висит вниз головой: в его осях человек перевёрнут
		return body.hangs() ? lens.set(-lens.x, (float) Intruder.HUNG - lens.y, lens.z) : lens;
	}

	/** Поза готова: запомнить, где лицо, чтобы человек смотрел прямо на него. С открытой пастью - в пасть */
	static void seen(Intruder body, Skeleton.State s, Skeleton bones, float partial) {
		boolean filmed = ru.slaviki.horror.gear.client.CameraView.active()
				&& body.getPosition(partial).distanceTo(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 4;
		if ((left <= 0 || body.getId() != by) && body.getId() != peer && !filmed) {
			return;
		}
		Vector3f at = bones.parts[0].transformPosition(new Vector3f(0, 3.12f - .055f * s.jaw, .55f));
		Vec3 now = world(body, at, partial);
		if (filmed) {
			feedFace = now;
			feedSpot = world(body, new Vector3f(0, 2.5f, 1.9f), partial);
			feedAt = body.level().getGameTime();
		} else if (body.getId() == peer) {
			peerFace = now;
		} else {
			face = now;
		}
	}
}
