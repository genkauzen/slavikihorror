import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import ru.slaviki.horror.client.intruder.*;
import ru.slaviki.horror.intruder.*;

/** Он и штатив без игры: стоит на Feast.STAND, ест камеру тем же кодом, что в игре. Пишет кадры целиком, вместе с пальцами, лицом и остатком камеры, для film.py */
class Table {
	static final int[] FACE = {0, 1}, HANDS = {6, 11};
	final Muscles muscles = new Muscles();
	final Muscles.Orders o = new Muscles.Orders();
	final Skeleton skeleton = new Skeleton();
	final Gait gait = new Gait();
	final Gait.In in = new Gait.In();
	final Trace trace = new Trace();
	final Feast.Spot tripod = new Feast.Spot(), spot = new Feast.Spot();
	/** Где тело стоит и куда повёрнуто, если встало неточно */
	double x, z;
	float yaw;
	int ticks;
	/** Сколько до стен по бокам */
	float room = 9;

	Table() {
		tripod.y = 12.5f / 16;
		tripod.z = (float) Feast.STAND;
	}

	/** Тик игры, age - тик сцены, минус - ещё не началась */
	void tick(float age) {
		in.x = x; in.z = z; in.y = 0; in.yaw = yaw; in.bend = age < 0 ? 0 : Feast.bend(age); in.ground = (a, b) -> ground(a, b);
		gait.tick(in);
		ticks++;
	}

	double ground(double x, double z) { return 0; }

	/** Кадр: доля тика и тик сцены */
	void frame(float partial, float age) {
		double now = (ticks + partial) / 20.;
		float dt = trace.step(now);
		Skeleton.State s = muscles.state;
		s.time = (float) now;
		s.breath = (float) -Math.cos(now * 2.4) * .5f;
		s.phase = gait.phaseO + (gait.phase - gait.phaseO) * partial;
		s.speed = gait.speedO + (gait.speed - gait.speedO) * partial;
		o.gait = gait; o.partial = partial; o.x = x; o.z = z; o.body = o.head = gait.yawO + (gait.yaw - gait.yawO) * partial;
		o.left = o.right = room;
		s.ground = (a, b) -> (float) ground(x + a, z + b);
		muscles.tick(o, dt);
		Meal.Keep keep = new Meal.Keep(s);
		if (age >= 0) {
			Meal.act(s, skeleton, age, tripod, 1);
			Meal.spot(age, tripod, spot);
		}
		skeleton.pose(s);
		curl = s.curl.clone(); spread = s.spread.clone(); thumb = s.thumb.clone();
		keep.back(s);
	}

	float[] curl, spread, thumb;

	/** Подушечка стопы в мире. Тело стоит в нуле лицом в +Z */
	Vector3d sole(int i, float k) {
		int s = i == 0 ? -1 : 1;
		Vector3f p = skeleton.parts[i == 0 ? 14 : 16].transformPosition(new Vector3f(s * .25f, 0, .27f));
		return new Vector3d(x + p.x, p.y, z + p.z);
	}

	// ---------- модель ----------

	static float[] mesh;
	static int[] start;

	static void load(String obj) throws IOException {
		String[] names = Skeleton.PARTS;
		List<float[]> v = new ArrayList<>(), vt = new ArrayList<>(), vn = new ArrayList<>();
		List<List<float[]>> parts = new ArrayList<>();
		for (String n : names) parts.add(new ArrayList<>());
		List<float[]> quads = null;
		for (String line : Files.readAllLines(Path.of(obj))) {
			String[] p = line.split(" ");
			switch (p[0]) {
				case "o" -> quads = parts.get(Arrays.asList(names).indexOf(p[1]));
				case "v" -> v.add(floats(p));
				case "vt" -> vt.add(floats(p));
				case "vn" -> vn.add(floats(p));
				case "f" -> {
					for (int i = 2; i < p.length - 1; i += 2) for (int k : new int[]{1, i, i + 1, Math.min(i + 2, p.length - 1)}) {
						String[] ref = p[k].split("/");
						float[] a = v.get(Integer.parseInt(ref[0]) - 1), t = vt.get(Integer.parseInt(ref[1]) - 1), n = vn.get(Integer.parseInt(ref[2]) - 1);
						quads.add(new float[]{a[0], a[1], a[2], t[0], 1 - t[1], n[0], n[1], n[2]});
					}
				}
				default -> { }
			}
		}
		start = new int[names.length + 1];
		for (int i = 0; i < names.length; i++) start[i + 1] = start[i] + parts.get(i).size();
		mesh = new float[start[names.length] * 8];
		int at = 0;
		for (List<float[]> part : parts) for (float[] one : part) { System.arraycopy(one, 0, mesh, at, 8); at += 8; }
		fingers = new Fingers[]{new Fingers(mesh, start[HANDS[0]], start[HANDS[0] + 1], -1), new Fingers(mesh, start[HANDS[1]], start[HANDS[1] + 1], 1)};
		rigs = new Face.Rig[]{new Face.Rig(mesh, start[0], start[1], false), new Face.Rig(mesh, start[1], start[2], true)};
	}

	static Fingers[] fingers;
	static Face.Rig[] rigs;

	static float[] floats(String[] p) {
		float[] out = new float[p.length - 1];
		for (int i = 0; i < out.length; i++) out[i] = Float.parseFloat(p[i + 1]);
		return out;
	}

	/** Все вершины в мире: x y z на каждую */
	float[] shape(float[] weights) {
		float[] out = new float[start[start.length - 1] * 3];
		Vector3f at = new Vector3f(), normal = new Vector3f();
		for (int part = 0; part < start.length - 1; part++) {
			float[] m = mesh;
			int from = start[part] * 8;
			if (part < 2 && weights != null) { m = rigs[part].shape(weights); from = 0; }
			if (part == HANDS[0] || part == HANDS[1]) {
				int i = part == HANDS[0] ? 0 : 1;
				m = fingers[i].shape(curl[i], spread[i], thumb[i]);
				from = 0;
			}
			for (int i = 0; i < start[part + 1] - start[part]; i++) {
				skeleton.skin(part, m, from + i * 8, at, normal);
				int q = (start[part] + i) * 3;
				out[q] = at.x; out[q + 1] = at.y; out[q + 2] = at.z;
			}
		}
		return out;
	}

	/** Камера в этот кадр */
	Matrix4f camera() { return Meal.matrix(spot); }
}
