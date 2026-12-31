import ru.slaviki.horror.client.intruder.Muscles;
import ru.slaviki.horror.client.intruder.Skeleton;

/** То же для походки, какой она была до 25.12.2026 (метка base): с чем сравнивать */
class Rig {
	enum Manner { OWN, SNEAK, YOURS, HUNT, HURT }
	final Muscles muscles = new Muscles();
	final Muscles.Orders o = new Muscles.Orders();
	final Skeleton skeleton = new Skeleton();
	double x, y, z, xo, yo, zo, goX, goZ = 1, sunk, sunkO;
	float yawS, yaw, yawO, head, headO, pitch, pitchO, time, phase, phaseO, speed, speedO, deep, beat;
	boolean first = true;
	int landings;
	interface Ground { double at(double x, double z); }
	Ground ground = (a, b) -> 0;
	Manner manner = Manner.OWN;

	void tick(double nx, double ny, double nz, float yawTo, float headYaw, float headPitch) {
		xo = x; yo = y; zo = z; headO = head; pitchO = pitch; yawO = yaw; phaseO = phase; speedO = speed; sunkO = sunk;
		x = nx; y = ny; z = nz; head = headYaw; pitch = headPitch;
		if (first) { first = false; xo = x; yo = y; zo = z; yaw = yawO = yawTo; headO = head; }
		yaw += Math.max(-16, Math.min(16, wrap(yawTo - yaw)));
		double sum = 0, reach = Math.min(1, .35 + speed * .5);
		for (int i = -3; i <= 3; i++) sum += ground.at(x + goX * reach * i / 3, z + goZ * reach * i / 3);
		sunk = yo + sunkO + (sum / 7 - yo - sunkO) * .75 - y;
		double moved = Math.hypot(x - xo, z - zo);
		float want = (float) (moved < .2 ? moved / .2 : 1 + (moved - .2) / .25);
		speed += (Math.min(2, want) - speed) * .3f;
		if (moved > .008) { goX += ((x - xo) / moved - goX) * .4; goZ += ((z - zo) / moved - goZ) * .4; }
		float next = phase + (float) (moved * Math.PI / Skeleton.stride(speed, o.bend));
		if (Math.floor(next / Math.PI) != Math.floor(phase / Math.PI)) landings++;
		phase = next;
	}

	float turn(float k) { return yawO + (yaw - yawO) * k; }

	double at(int axis, float k) {
		return axis == 0 ? xo + (x - xo) * k : axis == 1 ? yo + sunkO + (y + sunk - yo - sunkO) * k : zo + (z - zo) * k;
	}

	void frame(float k, float dt) {
		time += Math.min(dt, 1);
		Skeleton.State s = muscles.state;
		s.time = time;
		s.breath = (float) -Math.cos(time * 2.4) * .55f;
		s.phase = phaseO + (phase - phaseO) * k;
		s.speed = speedO + (speed - speedO) * k;
		double r = Math.toRadians(turn(k)), cos = Math.cos(r), sin = Math.sin(r);
		o.moveX = (float) (goX * cos + goZ * sin);
		o.moveZ = (float) (goZ * cos - goX * sin);
		s.yaw = (float) Math.toRadians(Math.max(-85, Math.min(85, wrap(headO + wrap(head - headO) * k - turn(k)))));
		s.pitch = pitchO + (pitch - pitchO) * k;
		double px = at(0, k), py = at(1, k), pz = at(2, k);
		s.ground = (a, b) -> (float) (ground.at(px + a * cos - b * sin, pz + a * sin + b * cos) - py);
		muscles.tick(o, dt);
		skeleton.pose(s);
	}

	static float wrap(float a) { a %= 360; return a >= 180 ? a - 360 : a < -180 ? a + 360 : a; }
}
