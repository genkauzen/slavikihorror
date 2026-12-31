package ru.slaviki.horror.client.intruder;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import ru.slaviki.horror.intruder.Feast;
import ru.slaviki.horror.intruder.Mood;

/**
 * Поза сцены с камерой. Чистая функция тика Feast и места штатива: у того, кто смотрит с планшета, у очевидца сбоку и на соседней камере тело стоит
 * одинаково в любой кадр, даже если они начали смотреть с середины. Без классов игры: tools/feast.sh меряет и рисует ту же позу.
 */
public final class Meal {
	/** Сторона руки, которая берёт камеру и держит до конца: -1 - его правая */
	public static final int HAND = -1;
	/** Середина ладони на корпусе от оси штатива, в осях камеры: сбоку, ближе к задней стенке. Пальцы идут назад и заворачивают за неё */
	private static final Vector3f HOLD = new Vector3f(-.205f, .005f, .10f);
	/** Зубы в поднятой позе, в осях тела */
	public static final Vector3f MOUTH = mouth();

	private Meal() {
	}

	/** Поза правит State, который помнят мышцы: после кадра всё возвращается, как было */
	public static final class Keep {
		private final float bend, weight, yaw, pitch, tilt, jaw, stretch;

		public Keep(Skeleton.State s) {
			bend = s.bend;
			weight = s.weight;
			yaw = s.yaw;
			pitch = s.pitch;
			tilt = s.tilt;
			jaw = s.jaw;
			stretch = s.stretch;
		}

		public void back(Skeleton.State s) {
			s.bend = bend;
			s.weight = weight;
			s.yaw = yaw;
			s.pitch = pitch;
			s.tilt = tilt;
			s.jaw = jaw;
			s.stretch = stretch;
			s.hipX = s.hipY = s.hipZ = s.hunch = s.arch = s.twist = 0;
			for (int i = 0; i < 2; i++) {
				s.grips[i].k = s.grips[i].far = s.curl[i] = s.spread[i] = s.thumb[i] = 0;
			}
		}
	}

	/** Сцена одного тела. Сорвали до захвата - поза отпускает его за треть секунды, а не бросает посреди движения */
	public static final class Course {
		private static final float LETS_GO = .35f;
		private float last = -1, left;
		private final Feast.Spot tripod = new Feast.Spot();

		/** age - тик сцены, минус - её нет; camera - штатив в осях тела. true - поза наша */
		public boolean act(Skeleton.State s, Skeleton bones, float age, Feast.Spot camera, float dt) {
			if (age >= 0 && camera != null) {
				last = age;
				left = 1;
				tripod.set(camera);
			} else {
				left -= dt / LETS_GO;
			}
			if (left <= 0) {
				last = -1;
				return false;
			}
			Meal.act(s, bones, last, tripod, left * left * (3 - 2 * left));
			return true;
		}
	}

	/** Что на лице: разглядывает, злится, пока рвёт, раскрывает глаза перед укусом и доволен, когда съел */
	public static Mood mood(float t) {
		return t < Feast.GRAB - 6 ? Mood.STUDY : t < Feast.RAISED - 10 ? Mood.ANGRY : t < Feast.BITE + 4 ? Mood.SCREAM : t < Feast.EMPTY ? Mood.ANGRY : Mood.PLEASED;
	}

	/** Камера в этот тик: на штативе или в руке. tripod - ось головы штатива и поворот объектива относительно «на него» */
	public static Feast.Spot spot(float t, Feast.Spot tripod, Feast.Spot out) {
		Feast.carry(t, tripod.x, tripod.y, tripod.z, tripod.yaw, tripod.pitch, MOUTH.x, MOUTH.y, MOUTH.z, out);
		return out;
	}

	/** Место ладони на камере, в осях камеры */
	public static Vector3f hold(Vector3f out) {
		return out.set(-HAND * HOLD.x, HOLD.y, HOLD.z);
	}

	/** Камера в осях тела: из модели головки (объектив в -Z, ноль на оси штатива) */
	public static Matrix4f matrix(Feast.Spot spot) {
		return new Matrix4f().translation(spot.x, spot.y, spot.z).rotateY(spot.yaw).rotateX(-spot.pitch).rotateZ(spot.roll);
	}

	private static Vector3f mouth() {
		Skeleton.State s = new Skeleton.State();
		Skeleton bones = new Skeleton();
		s.time = 0;
		stand(s, Feast.RAISED, 1);
		s.yaw = 0;
		s.pitch = LEAN + Skeleton.nod(s);
		bones.pose(s);
		return new Vector3f(0, bones.mouth.y, bones.mouth.z);
	}

	/** Наклон головы, пока ест: смотрит чуть вниз, на то, что держит */
	private static final float LEAN = .12f;

	/** Корпус: осанка, вес на передней ноге, плечо за рукой */
	private static void stand(Skeleton.State s, float t, float k) {
		float bent = Feast.bend(t), rise = Feast.way(t), reach = ease(t, Feast.REACH, Feast.GRAB - 2) * (1 - rise);
		float pull = t < Feast.GRAB || t > Feast.TORN + 4 ? 0 : (float) Math.sin((t - Feast.GRAB) / (Feast.TORN + 4 - Feast.GRAB) * Math.PI);
		// сперва вес уходит на переднюю ногу, и только потом он наклоняется
		float shift = ease(t, 8, 22) * (1 - ease(t, Feast.EMPTY, Feast.EMPTY + 24));
		s.bend = lerp(s.bend, bent, k);
		s.hipX = -.05f * shift * k;
		s.hipZ = (.10f * shift + .26f * reach - .10f * pull) * k;
		s.hipY = (-.03f * shift - .10f * reach) * k;
		s.hunch = (.10f * ease(t, 30, 46) * (1 - rise) + .10f * reach - .14f * pull - .06f * rise) * k;
		s.arch = 0;
		s.twist = (.40f * reach + .14f * rise * (1 - ease(t, Feast.EMPTY - 4, Feast.EMPTY + 10))) * k;
		s.weight = lerp(s.weight, -.8f * shift, k);
	}

	/**
	 * Поставить тело. bones - его скелет: поза считается несколько раз, пока лицо не окажется точно там, куда придёт камера.
	 * force - насколько поза ещё держит тело. В State остаются правки: вернуть их должен тот, кто звал: Keep.
	 */
	public static void act(Skeleton.State s, Skeleton bones, float t, Feast.Spot tripod, float force) {
		float k = ease(t, 0, 10) * (1 - ease(t, Feast.END - 14, Feast.END)) * force;
		if (k <= 0) {
			return;
		}
		Feast.Spot spot = spot(t, tripod, new Feast.Spot());
		Matrix4f camera = matrix(spot);
		stand(s, t, k);
		right(s, t, k, grasp(spot));
		lean(s, bones);
		head(s, bones, t, k, camera);
		left(s, t, k);
	}

	/**
	 * Оси, за которые держится рука. Это сама камера; но если объектив смотрел не на него, рука берёт корпус с той стороны, где стоит он сам,
	 * и доворачивает камеру в пальцах, а не выкручивает себе запястье
	 */
	public static Matrix4f grasp(Feast.Spot spot) {
		return new Matrix4f().translation(spot.x, spot.y, spot.z).rotateY(clamp(spot.yaw, -.3f, .3f)).rotateX(-clamp(spot.pitch, -.35f, .35f)).rotateZ(spot.roll);
	}

	/** Рука короче, чем до камеры: подаётся всем телом, а не вытягивает кость */
	private static void lean(Skeleton.State s, Skeleton bones) {
		Skeleton.Grip grip = s.grips[HAND < 0 ? 0 : 1];
		if (grip.k <= 0) {
			return;
		}
		for (int pass = 0; pass < 2; pass++) {
			bones.pose(s);
			Vector3f way = new Vector3f(grip.palm).fma(-Skeleton.PALM, grip.along).sub(bones.shoulder(HAND, new Vector3f()));
			float over = way.length() - Skeleton.ARM * .955f;
			if (over > 0) {
				s.hipZ += Math.min(.35f, over) * grip.k;
				s.hipY += clamp(way.y, -.2f, .2f) * Math.min(1, over * 4) * grip.k;
			}
		}
	}

	private static void head(Skeleton.State s, Skeleton bones, float t, float k, Matrix4f camera) {
		float tear = Feast.tear(t) * (Feast.bites(t) % 2 == 0 ? 1 : -1), eats = ease(t, Feast.TORN + 4, Feast.RAISED - 2) * (1 - ease(t, Feast.EMPTY, Feast.EMPTY + 16)), look = ease(t, 1, 9) * k;
		s.jaw = lerp(s.jaw, jaw(t), k);
		s.tilt = lerp(s.tilt, .42f * ease(t, 38, 47) * (1 - .75f * ease(t, Feast.REACH, Feast.GRAB)) * (1 - ease(t, Feast.TORN, Feast.TORN + 14)) + .42f * tear
				- .10f * ease(t, Feast.EMPTY + 4, Feast.LOOK) * (1 - ease(t, Feast.LOOK, Feast.LOOK + 8)), k);
		s.stretch = 0;
		Vector3f lens = camera.transformPosition(new Vector3f(0, 0, -Feast.LENS));
		float baseYaw = s.yaw, basePitch = s.pitch;
		// насмотрелся: оглядывается через одно плечо, потом через другое
		float round = 1.0f * (ease(t, Feast.LOOK, Feast.LOOK + 7) - 2 * ease(t, Feast.LOOK + 15, Feast.LOOK + 25) + ease(t, Feast.LOOK + 31, Feast.LOOK + 38));
		float rest = ease(t, Feast.EMPTY, Feast.EMPTY + 14);
		for (int pass = 0; pass < 4; pass++) {
			bones.pose(s);
			if (pass > 0 && eats > 0) {
				// на неровной земле таз стоит иначе, а зубы обязаны быть там же, куда придёт камера
				Vector3f off = new Vector3f(MOUTH).sub(bones.mouth).mul(eats * k);
				s.hipX += clamp(off.x, -.2f, .2f);
				s.hipY += clamp(off.y, -.3f, .3f);
				s.hipZ += clamp(off.z, -.3f, .3f);
			}
			Vector3f to = new Vector3f(lens).sub(bones.nape);
			float yaw = (float) -Math.atan2(to.x, to.z), pitch = (float) -Math.asin(clamp(to.y / to.length(), -1, 1));
			// у пасти голова больше не гоняется за объективом: камера сама приходит к ней
			s.yaw = lerp(baseYaw, lerp(yaw, 0, eats) * (1 - rest), look);
			s.pitch = lerp(basePitch, lerp(lerp(pitch, LEAN, eats), 0, rest) + Skeleton.nod(s), look);
		}
		s.yaw += (.30f * tear + round) * k;
		s.pitch += (-.16f * Feast.tear(t) + .10f * ease(t, Feast.EMPTY + 2, Feast.EMPTY + 14) * (1 - ease(t, Feast.LOOK, Feast.LOOK + 8))) * k;
		s.stretch = k * (Feast.LUNGE * bite(t) - .09f * Feast.tear(t) + .10f * ease(t, 34, 50) * (1 - ease(t, Feast.GRAB, Feast.TORN + 6)));
	}

	/** 0..1: голова подалась вперёд, к камере, и держится там, пока не рванёт назад */
	private static float bite(float t) {
		return Math.max(Feast.strike(t), t < Feast.BITE ? 0 : 1 - ease(Feast.into(t), .8f, 4));
	}

	/** Челюсть: открывается, пока он несёт камеру, ждёт раскрытой и закрывается на ней */
	private static float jaw(float t) {
		if (t < Feast.BITE) {
			float open = .10f * ease(t, 30, 44) + .30f * ease(t, Feast.REACH, Feast.GRAB) + 1.50f * ease(t, Feast.TORN + 12, Feast.RAISED);
			return lerp(open, 1.05f, Feast.strike(t));       // в тик укуса зубы уже на корпусе
		}
		float in = Feast.into(t);
		if (Feast.bites(t) >= Feast.BITES) {
			// дожёвывает, медленнее и медленнее, и глотает
			return in < 2 ? lerp(1.05f, .05f, in / 2) : (.20f + .20f * (float) Math.sin(in * .85f)) * (1 - ease(in, 34, 46));
		}
		float chews = .16f + .16f * (float) Math.sin((in - 3) * 1.5f), open = lerp(chews, 1.75f, ease(in, 8, 12));
		return in < 1.6f ? lerp(1.05f, .05f, in / 1.6f) : lerp(lerp(.05f, open, ease(in, 2.5f, 4)), 1.05f, Feast.strike(t));
	}

	/** Рука, которая берёт. Кисть идёт к корпусу сбоку, раскрыв пальцы, смыкает их и дальше стоит на камере как приклеенная */
	private static void right(Skeleton.State s, float t, float k, Matrix4f camera) {
		int side = HAND < 0 ? 0 : 1;
		Skeleton.Grip grip = s.grips[side];
		float take = ease(t, Feast.REACH - 4, Feast.REACH + 8), release = ease(t, Feast.EMPTY - 2, Feast.EMPTY + 16);
		grip.k = take * (1 - release) * k;
		if (grip.k <= 0) {
			return;
		}
		float close = ease(t, Feast.GRAB - 5, Feast.GRAB), come = ease(t, Feast.REACH + 1, Feast.GRAB - 1);
		// растопыренная кисть вырастает перед самым объективом, уходит за край кадра и только у корпуса прижимается
		Vector3f hold = hold(new Vector3f());
		hold.add(HAND * (.02f * (1 - come) + .11f * (1 - close)), .12f * (1 - come), -1.35f * (1 - come) - .02f * (1 - close));
		camera.transformPosition(grip.palm.set(hold));
		float open = 1 - close;
		camera.transformDirection(grip.along.set(-HAND * (.05f - .16f * open * come), .22f * open, 1)).normalize();
		camera.transformDirection(grip.face.set(-HAND, -.25f * open, .10f * open)).normalize();
		float rise = Feast.way(t);
		grip.pole.set(HAND * lerp(.75f, .55f, rise), lerp(-.55f, -1, rise), lerp(-.25f, -.55f, rise));
		grip.far = .10f * come * (1 - rise);
		s.curl[side] = lerp(lerp(0, -.75f, take * (1 - close)), 1.08f, close) * (1 - release) * k;
		s.spread[side] = lerp(1.0f, .25f, close) * take * (1 - release) * k;
		s.thumb[side] = lerp(-.35f, .95f - .16f * Feast.bites(t), close) * take * (1 - release) * k;
	}

	/** Другая рука держит вес: он наклонился к самой земле и опёрся на неё. Когда распрямляется, рука отрывается последней */
	private static void left(Skeleton.State s, float t, float k) {
		int i = -HAND, side = i < 0 ? 0 : 1;
		Skeleton.Grip grip = s.grips[side];
		float prop = ease(t, Feast.STUDY + 2, Feast.STUDY + 20) * (1 - ease(t, Feast.TORN + 1, Feast.TORN + 15));
		grip.k = prop * k;
		if (grip.k <= 0) {
			return;
		}
		float x = i * .50f, z = 1.22f, floor = s.ground == null ? 0 : clamp(s.ground.at(x, z), -.35f, .5f);
		grip.palm.set(x, floor + .05f, z);
		grip.along.set(-i * .18f, -.12f, 1).normalize();
		grip.face.set(0, -1, -.1f).normalize();
		grip.pole.set(i * .8f, .25f, -.8f);
		grip.far = 0;
		s.spread[side] = .8f * grip.k;
		s.curl[side] = -.12f * grip.k;
	}

	private static float ease(float t, float from, float to) {
		float x = clamp((t - from) / (to - from), 0, 1);
		return x * x * (3 - 2 * x);
	}

	private static float clamp(float x, float a, float b) {
		return Math.max(a, Math.min(b, x));
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}
}
