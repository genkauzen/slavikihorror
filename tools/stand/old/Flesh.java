import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import ru.slaviki.horror.client.intruder.*;
import ru.slaviki.horror.intruder.*;

/** Тело 1.0.0 без игры: Intruder.tick и IntruderRenderer.update слово в слово, вместе с их ошибками времени */
class Flesh {
	final Muscles muscles = new Muscles();
	final Muscles.Orders o = new Muscles.Orders();
	final Skeleton skeleton = new Skeleton();
	final Gait gait = new Gait();
	final Gait.In in = new Gait.In();
	double x, y, z, xo, yo, zo, last = Double.NaN;
	float bodyO, body, head, headO, pitch, pitchO, tap, eaten = -1;
	int age;
	boolean fresh = true;

	void calm() {
		o.hide = o.cross = o.hold = o.climb = o.hang = o.reach = o.crawl = o.feed = o.sharp = false;
		o.peek = o.knockY = o.sill = o.jaw = o.tilt = 0;
		o.gesture = Gesture.NONE; o.gestureY = 1; o.gripY = 9; o.gripZ = .6f; o.wall = o.left = o.right = 9;
		tap = 0; eaten = -1;
	}

	/** Как Smash.eat: приказ руке, шее и челюсти по тикам от удара */
	void eats(float t, StandCheck.Cue c) {
		t = Math.max(0, t - 40);
		if (t < 72) { eaten = t; o.feed = t < 66; }
		c.bend = t < 14 ? 1 - .6f * t / 14 : .4f;
		o.knockY = t < 68 ? 2.3f : 0;
		o.jaw = t > 22 && (t - 22) % 10 < 4 ? .05f : 1;
	}

	void tick(double nx, double ny, double nz, float yaw, float headYaw, float headPitch, boolean culled) {
		if (fresh) { xo = nx; yo = ny; zo = nz; headO = headYaw; } else { xo = x; yo = y; zo = z; headO = head; }
		fresh = false;
		pitchO = pitch;
		x = nx; y = ny; z = nz; head = headYaw; pitch = headPitch;
		age++;
		bodyO = body;
		if (culled) return;       // EntityCulling двигает тело, но своего тика ему не даёт
		in.x = x; in.y = y; in.z = z; in.yaw = yaw; in.bend = o.bend; in.sharp = o.sharp; in.ground = (a, b) -> y;
		gait.tick(in);
		body = bodyO + wrap(gait.yaw - bodyO);
	}

	void frame(float k) {
		double now = (age + k) / 20.;
		boolean reset = Double.isNaN(last) || now < last || now - last > 1;
		float dt = reset ? 10 : (float) (now - last);
		last = now;
		Skeleton.State s = muscles.state;
		pose(s, now, k);
		muscles.tick(o, dt);
		skeleton.pose(s);
	}

	void pose(Skeleton.State s, double now, float k) {
		s.time = (float) now;
		s.breath = (float) -Math.cos(now * 2.4) * .55f;
		s.phase = gait.phaseO + (gait.phase - gait.phaseO) * k;
		s.speed = gait.speedO + (gait.speed - gait.speedO) * k;
		s.tap = tap;
		o.gait = in.posed ? null : gait;
		o.partial = k;
		o.x = xo + (x - xo) * k; o.y = yo + (y - yo) * k; o.z = zo + (z - zo) * k;
		o.body = turn(k);
		o.head = headO + wrap(head - headO) * k;
		o.pitch = (float) Math.toRadians(pitchO + (pitch - pitchO) * k);
		double r = Math.toRadians(o.body), cos = Math.cos(r), sin = Math.sin(r);
		o.moveX = (float) (gait.goX * cos + gait.goZ * sin);
		o.moveZ = (float) (gait.goZ * cos - gait.goX * sin);
	}

	float turn(float k) { return bodyO + wrap(body - bodyO) * k; }

	/** Опора держит и на прошлом тике */
	boolean planted(int i, float k) { return muscles.state.feet[i].air == 0; }

	/** Подушечка стопы в мире */
	Vector3d sole(int i, float k) {
		int s = i == 0 ? -1 : 1;
		Vector3f p = skeleton.parts[java.util.Arrays.asList(Skeleton.PARTS).indexOf(i == 0 ? "boot_l" : "boot_r")].transformPosition(new Vector3f(s * .25f, 0, .27f));
		double r = Math.toRadians(turn(k)), cos = Math.cos(r), sin = Math.sin(r);
		return new Vector3d(xo + (x - xo) * k + p.x * cos - p.z * sin, p.y, zo + (z - zo) * k + p.x * sin + p.z * cos);
	}

	static float wrap(float a) { a %= 360; return a >= 180 ? a - 360 : a < -180 ? a + 360 : a; }
}
