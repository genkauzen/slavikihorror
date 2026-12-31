import ru.slaviki.horror.client.intruder.Muscles;
import ru.slaviki.horror.client.intruder.Skeleton;
import ru.slaviki.horror.intruder.Gait;

/** Тело в игре без игры: тот же порядок, что Intruder.tick на клиенте и IntruderRenderer.update */
class Rig {
	final Muscles muscles = new Muscles();
	final Muscles.Orders o = new Muscles.Orders();
	final Skeleton skeleton = new Skeleton();
	final Gait gait = new Gait();
	final Gait.In in = new Gait.In();
	double x, y, z, xo, yo, zo;
	float head, headO, pitch, pitchO, time;
	double sunk, sunkO;
	Gait.Ground ground = (a, b) -> 0;
	Gait.Manner manner = Gait.Manner.OWN;
	float deep, beat = -1;
	int landings;

	void tick(double nx, double ny, double nz, float yaw, float headYaw, float headPitch) {
		xo = x; yo = y; zo = z; headO = head; pitchO = pitch; sunkO = sunk;
		x = nx; y = ny; z = nz; head = headYaw; pitch = headPitch;
		double sum = 0, reach = Math.min(1, .35 + gait.speed * .5);
		for (int i = -3; i <= 3; i++) sum += ground.at(x + gait.goX * reach * i / 3, z + gait.goZ * reach * i / 3);
		sunk = yo + sunkO + (sum / 7 - yo - sunkO) * .75 - y;
		in.x = x; in.y = y; in.z = z; in.yaw = yaw; in.bend = o.bend; in.ground = ground; in.manner = manner; in.deep = deep; in.beat = beat;
		in.sharp = o.sharp; in.posed = o.hide || o.climb || o.hang;
		gait.tick(in);
		if (gait.landed >= 0) landings++;
	}

	float turn(float k) { return gait.yawO + (gait.yaw - gait.yawO) * k; }

	double at(int axis, float k) {
		return axis == 0 ? xo + (x - xo) * k : axis == 1 ? yo + sunkO + (y + sunk - yo - sunkO) * k : zo + (z - zo) * k;
	}

	void frame(float k, float dt) {
		time += Math.min(dt, 1);
		Skeleton.State s = muscles.state;
		s.time = time;
		s.breath = (float) -Math.cos(time * 2.4) * .55f;
		s.phase = gait.phaseO + (gait.phase - gait.phaseO) * k;
		s.speed = gait.speedO + (gait.speed - gait.speedO) * k;
		o.gait = in.posed ? null : gait;
		o.partial = k;
		o.x = at(0, k); o.y = at(1, k); o.z = at(2, k);
		o.body = turn(k);
		o.head = headO + wrap(head - headO) * k;
		o.pitch = pitchO + (pitch - pitchO) * k;
		double r = Math.toRadians(o.body), cos = Math.cos(r), sin = Math.sin(r);
		o.moveX = (float) (gait.goX * cos + gait.goZ * sin);
		o.moveZ = (float) (gait.goZ * cos - gait.goX * sin);
		s.ground = null;
		muscles.tick(o, dt);
		skeleton.pose(s);
	}

	static float wrap(float a) { a %= 360; return a >= 180 ? a - 360 : a < -180 ? a + 360 : a; }
}
