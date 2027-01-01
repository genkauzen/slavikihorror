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
import ru.slaviki.horror.fall.Down;
import ru.slaviki.horror.intruder.End;
import ru.slaviki.horror.intruder.Grab;
import ru.slaviki.horror.intruder.Intruder;

/**
 * Схватил. Обе руки на голове, рывок - и тут же крик в лицо с раскрытой до предела пастью. Убивает он одним из трёх способов (End): накрывает
 * пастью, молча поднимает и разрывает или тащит за ногу в темноту. Всё это поза тела и камера, а не картинка поверх экрана: голова сама встаёт
 * на нужное расстояние от глаз человека, где бы тот ни стоял и ни лежал.
 */
public final class GrabView {
	private static int left;
	private static int length = 1;
	private static int by;
	/** Минус - через столько тиков ударит криком, 0 - кричит сразу */
	private static int quiet;
	/** Как убивает, null - отпустит */
	private static End how;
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
		float calm = how == End.TEAR && now(partial) < how.hit ? .45f : how == End.DRAG ? .6f : 1;      // молчит - и картинка почти спокойная
		return left <= 0 ? 0 : Mth.clamp((length - left + partial) / 4, 0, 1) * calm;
	}

	/** 0..1, кричит ли этот прямо в лицо: тогда лицо видно и в полной темноте */
	static float faces(Intruder body) {
		return left > 0 && body.getId() == by ? how == End.DRAG ? .85f : force(0) : body.getId() == peer ? .6f : 0;
	}

	/** Он держит взгляд: лежачий тоже смотрит туда, куда решено здесь */
	public static boolean leads() {
		return left > 0 && !(how == End.TEAR && now(0) >= how.hit);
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
			how = grab.how();
			after = 0;
			face = null;
			if (fresh) {
				DristCam.shake(how == End.TEAR ? .6f : 1.0f, .70f);
			}
			// мир глохнет: остаётся только он. Крик страшнее от этой тишины, а не от громкости
			for (SoundSource source : new SoundSource[]{SoundSource.MUSIC, SoundSource.AMBIENT, SoundSource.WEATHER, SoundSource.RECORDS}) {
				context.client().getSoundManager().stop(null, source);
			}
		});
		ClientTickEvents.START_CLIENT_TICK.register(GrabView::tick);
		DristCam.register(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "grab"), (frame, pose) -> {
			if (leads()) {
				camera(pose, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
			}
		});
		HudRenderCallback.EVENT.register((gui, delta) -> hud(gui, delta.getGameTimeDeltaPartialTick(false)));
	}

	/** Поверх экрана: темнота и застывшая плёнка */
	public static void hud(net.minecraft.client.gui.GuiGraphics gui, float partial) {
		float black = black(partial);
		if (black > 0) {
			gui.fill(0, 0, gui.guiWidth(), gui.guiHeight(), (int) (black * 255) << 24);
		}
		// камера на голове ещё крутит плёнку: кадр застывает там, где оборвалось
		if (left > 0 && how != null) {
			Freeze.draw(gui, now(partial) - how.hit + 1, length + Math.min(0, quiet) - how.hit - 2);
		}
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
		if (left == 0 && (how != null || length + quiet > SHORT)) {
			after = how != null ? FADE + DEAD : FADE;
		}
		KeyMapping.releaseAll();
		if (mc.screen != null) {
			mc.setScreen(null);
		}
		if (leads() && mc.level.getEntity(by) instanceof Intruder body) {
			if (how != null) {
				carries(player, body);
			}
			Vec3 to = (face != null ? face : body.eyes().add(0, -.18, 0)).subtract(mc.gameRenderer.getMainCamera().getPosition());
			float yaw = (float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90;
			float pitch = Mth.clamp((float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance())), -84, 84);
			// голову дёргает к нему рывком
			player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * .78f);
			player.setXRot(player.getXRot() + (pitch - player.getXRot()) * .78f);
		}
	}

	/** Между ним и тем, кого волочёт за ногу */
	private static final double ARM = 1.8;

	/** Человека несёт его же игра: так движение ровное, а не рывками с сервера */
	private static void carries(LocalPlayer player, Intruder body) {
		float t = now(0);
		Vec3 out = player.position().subtract(body.position()).multiply(1, 0, 1);
		out = out.lengthSqr() < .01 ? Vec3.directionFromRotation(0, body.yBodyRot) : out.normalize();
		if (how == End.TEAR) {
			// вверх, пока глаза не окажутся против его глаз
			Vec3 want = body.position().add(out.scale(1.55)).add(0, body.eyes().y - .1 - body.getY() - player.getEyeHeight(), 0);
			Vec3 go = want.subtract(player.position());
			double rise = Mth.clamp(go.y * .3, -.1, .03 + .11 * smooth(t / 9));
			player.setDeltaMovement(Mth.clamp(go.x * .3, -.12, .12), rise, Mth.clamp(go.z * .3, -.12, .12));
			player.fallDistance = 0;
		} else if (how == End.DRAG && t >= End.FALLS) {
			Vec3 go = body.position().add(out.scale(ARM)).subtract(player.position()).multiply(1, 0, 1);
			double pace = Math.min(.42, go.length() * .6);
			go = out.dot(go) > 0 ? Vec3.ZERO : go.normalize().scale(pace);      // только к себе, не отталкивает
			player.setDeltaMovement(go.x, Math.min(0, player.getDeltaMovement().y), go.z);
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
		if (how == End.TEAR) {
			// поднимает: обзор медленно сжимается к его лицу, тело висит и чуть качается. Под конец хватка дрожит
			float up = smooth(t / 30), shake = Mth.clamp((t - how.hit + 9) / 9, 0, 1);
			pose.fov += 9 * kick(t, 2.5f) - 20 * up;
			pose.roll += 3.2f * Mth.sin(t * .16f) * up + jolt((int) (t * 1.5f), 1) * 3.4f * shake * shake;
			pose.pitch += 1.4f * Mth.sin(t * .23f) * up - 9 * kick(t, 2.2f) + jolt((int) (t * 1.5f), 2) * 2 * shake * shake;
			return;
		}
		if (how == End.DRAG) {
			float since = t - End.FALLS;
			if (since > 0 && t < how.hit - 8) {
				// каждый рывок бьёт затылком о землю
				float beat = since % End.PULL, hit = kick(beat, 1.6f);
				int step = (int) (since / End.PULL);
				pose.pitch += 5.5f * hit;
				pose.roll += jolt(step, 8) * 7 * hit + 2 * Mth.sin(t * .5f);
				pose.yaw += jolt(step, 9) * 4 * hit;
				if (End.pulls((int) t)) {
					pose.pitch += jolt((int) (t * 2), 2) * 1.1f;
					pose.roll += jolt((int) (t * 2), 1) * 1.6f;
				}
			}
			pose.pitch += 9 * smooth((t - 8) / 8) * (1 - smooth((t - how.hit + 9) / 6));      // видно, как под ногами уезжает земля
			pose.fov += 6 * kick(t, 3) - 12 * smooth((t - how.hit + 9) / 9);
			return;
		}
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
		return how != null ? how.hit : length + quiet > SHORT ? length + quiet - DARK : Integer.MAX_VALUE;
	}

	/** Крик и пасть обрываются чернотой. Потом глаза открываются, а перед ними уже ничего. */
	public static float black(float partial) {
		if (left > 0) {
			float t = now(partial);
			if (how == End.TEAR) {
				return smooth((t - how.all + 9) / 8);      // лежит на снегу и видит его ступни, пока не потемнеет
			}
			return t > swallows() ? 1 : 0;
		}
		return after > 0 ? Mth.clamp((after - partial) / FADE, 0, 1) : 0;
	}

	/** 0..1, сколько крови в глазах: заливает, когда зубы сходятся */
	public static float blood(float partial) {
		if (left <= 0 || how == null || how == End.DRAG) {
			return 0;
		}
		if (how == End.TEAR) {
			float since = now(partial) - how.hit;
			return since < 0 ? 0 : .35f + .55f * (float) Math.exp(-since / 9);
		}
		float x = Mth.clamp((now(partial) - how.hit + 4) / 2.2f, 0, 1);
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
			if (body.holdsVictim()) {
				others(body, s, partial);
			}
			return;
		}
		Vector3f lens = lens(body, partial);
		if (how == End.TEAR) {
			lifts(body, s, bones, lens, partial);
			return;
		}
		if (how == End.DRAG) {
			hauls(body, s, bones, lens, partial);
			return;
		}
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

	/** Поднял к своему лицу и смотрит. Рот закрыт: страшно, что он молчит */
	private static void lifts(Intruder body, Skeleton.State s, Skeleton bones, Vector3f lens, float partial) {
		float t = now(partial);
		if (t >= how.hit) {
			// руки в стороны, голова медленно идёт за упавшим
			s.graspL = s.graspR = Math.max(0, 1 - (t - how.hit) / 7);
			s.holdX = 0;
			s.holdY = 1.9f;
			s.holdZ = 1.1f;
			return;
		}
		s.graspL = s.graspR = smooth(t / 3);
		s.holdX = Mth.clamp(lens.x, -.5f, .5f);
		s.holdY = lens.y - .10f;
		s.holdZ = Mth.clamp(lens.z - .26f, .5f, 1.9f);
		float near = smooth((t - 12) / 24);
		s.jaw = .05f + .32f * smooth((t - how.hit + 10) / 10);
		s.tilt = .24f * smooth((t - 14) / 16);      // разглядывает
		aim(body, s, bones, lens, Mth.lerp(near, 1.0f, .46f), 0, 0, -.05f, 0, partial);
	}

	/** Согнулся и тянет за щиколотку. Лицо всё время повёрнуто к человеку */
	private static void hauls(Intruder body, Skeleton.State s, Skeleton bones, Vector3f lens, float partial) {
		float t = now(partial), over = smooth((t - how.hit + 8) / 8), taken = smooth((t - 5) / 6);
		ankle(s, lens);
		s.graspL = taken * (1 - over);
		s.graspR = over;
		if (over > 0) {
			s.holdX = Mth.lerp(over, s.holdX, lens.x);
			s.holdY = Mth.lerp(over, s.holdY, lens.y + .1f);
			s.holdZ = Mth.lerp(over, s.holdZ, Mth.clamp(lens.z - .25f, .5f, 1.9f));
			s.graspL = s.graspR = 1;
		}
		s.jaw = .08f + 1.5f * over * over;
		s.tilt = .12f;
		float straight = Math.max(.4f, new Vector3f(lens).sub(0, 2.2f, .5f).length() - .5f);
		aim(body, s, bones, lens, Mth.lerp(over * over, straight, .05f), 0, 0, -.05f, 0, partial);
	}

	/** Ступни лежащего ближе к тому, кто тащит, чем его глаза */
	private static void ankle(Skeleton.State s, Vector3f head) {
		s.holdX = head.x * .4f + .2f;
		s.holdY = .42f;
		s.holdZ = Mth.clamp(head.z * .5f, .55f, 1.2f);
	}

	/** Чужая смерть со стороны: руки там же, где жертва */
	private static void others(Intruder body, Skeleton.State s, float partial) {
		net.minecraft.world.entity.player.Player victim = body.level().getNearestPlayer(body, 3.2);
		if (victim == null) {
			return;
		}
		if (Down.lies(victim)) {
			ankle(s, local(body, victim.getPosition(partial), partial));
			s.graspR = 0;
			return;
		}
		Vector3f eyes = local(body, victim.getEyePosition(partial), partial);
		s.holdX = Mth.clamp(eyes.x, -.5f, .5f);
		s.holdY = Mth.clamp(eyes.y, .6f, 3.1f);
		s.holdZ = Mth.clamp(eyes.z - .05f, .5f, 1.9f);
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
