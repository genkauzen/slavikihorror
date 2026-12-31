import java.nio.file.*;
import java.util.*;
import org.joml.Vector3f;
import ru.slaviki.horror.client.intruder.Skeleton;

/** Меряет движение тела в числах: скользят ли ступни, не дёргается ли голова, не выворачиваются ли суставы, нет ли скачков. Запуск: tools/gait.sh */
public class GaitCheck {
	/** Скольжение опоры за шаг, градусы головы в секунду и в секунду за секунду, изменение скорости точки тела за кадр (блоки), уход под землю */
	static final double SLIDE = .03, SPIN = 300, JERK = 4500, JUMP = .12, SINK = .05;
	static final int FPS = 60;
	static final float DT = 1f / FPS;

	/** Приказы сервера на этот тик */
	static final class Cue {
		double vx, vz;      // блоков в тик
		float yaw, head, pitch, bend;
		boolean sharp;
	}

	interface Script { void at(float t, Cue c, Rig rig); }

	record Scene(String name, float seconds, Script script) {}

	static final List<Scene> SCENES = new ArrayList<>();

	static void walk(Cue c, float yaw, double speed) {
		c.yaw = yaw;
		c.vx = -Math.sin(Math.toRadians(yaw)) * speed;
		c.vz = Math.cos(Math.toRadians(yaw)) * speed;
	}

	static double ramp(float t, float from, float to, double most) {
		return most * Math.max(0, Math.min(1, Math.min((t - from) / .5, (to - t) / .4)));
	}

	static {
		SCENES.add(new Scene("идёт", 5, (t, c, r) -> walk(c, 0, ramp(t, .3f, 4, .19))));
		SCENES.add(new Scene("крадётся", 6, (t, c, r) -> { r.manner = Rig_SNEAK(); walk(c, 0, ramp(t, .3f, 5, .08)); }));
		SCENES.add(new Scene("бежит", 4, (t, c, r) -> walk(c, 0, ramp(t, .3f, 3.4f, .42))));
		SCENES.add(new Scene("поворот на ходу", 5, (t, c, r) -> walk(c, t < 2 ? 0 : t < 3.4 ? 90 : 30, ramp(t, .2f, 4.6f, .19))));
		SCENES.add(new Scene("по кругу", 6, (t, c, r) -> walk(c, t * 70, ramp(t, .2f, 5.6f, .17))));
		SCENES.add(new Scene("боком", 4, (t, c, r) -> { walk(c, 90, ramp(t, .3f, 3.6f, .08)); c.yaw = 0; c.head = 0; }));
		SCENES.add(new Scene("поворот на месте", 6, (t, c, r) -> { c.yaw = t < 1 ? 0 : t < 3.4 ? 130 : 20; c.head = c.yaw; }));
		SCENES.add(new Scene("оглядывается", 6, (t, c, r) -> { c.yaw = 0; c.head = t < 1 ? 0 : t < 2.4 ? 70 : t < 4 ? -60 : 0; c.pitch = t > 3 && t < 4 ? .4f : 0; }));
		SCENES.add(new Scene("ступени", 6, (t, c, r) -> { r.ground = (x, z) -> z < 3 ? 0 : z > 9 ? 3 : Math.floor((z - 3) / 1) * .5; walk(c, 0, ramp(t, .2f, 5.6f, .15)); }));
		SCENES.add(new Scene("присел на ходу", 5, (t, c, r) -> { walk(c, 0, ramp(t, .2f, 4.4f, .12)); c.bend = t > 1.5 && t < 3.4 ? .5f : 0; }));
		SCENES.add(new Scene("шаг-стоп-шаг", 7, (t, c, r) -> walk(c, t < 3.5 ? 0 : 60, t < 1.6 ? ramp(t, .2f, 1.5f, .18) : t < 3 ? 0 : t < 4.5 ? ramp(t, 3, 4.4f, .18) : ramp(t, 5.4f, 6.8f, .1))));
		SCENES.add(new Scene("охота", 4, (t, c, r) -> { r.manner = t < 1.4 ? r.manner : Rig_HUNT(); walk(c, t < 2.6 ? 0 : 40, ramp(t, .2f, 3.8f, t < 1.4 ? .17 : .3)); }));
	}

	static {
		SCENES.add(new Scene("ранен", 5, (t, c, r) -> { r.manner = pick("HURT"); walk(c, 0, ramp(t, .3f, 4.6f, .2)); c.yaw = 48; c.head = 160; }));
	}

	static <E> E pick(String name) {
		try {
			for (Object one : Rig.class.getDeclaredField("manner").getType().getEnumConstants()) if (one.toString().equals(name)) return (E) one;
		} catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
		return null;
	}
	static <E> E Rig_SNEAK() { return pick("SNEAK"); }
	static <E> E Rig_HUNT() { return pick("HUNT"); }

	static final Vector3f HEEL = new Vector3f(.21f, 0, -.10f), BALL = new Vector3f(.25f, 0, .27f);
	static final Map<String, Vector3f> POINTS = new LinkedHashMap<>();
	static {
		POINTS.put("head", new Vector3f(0, 3.2f, .6f));
		POINTS.put("body", new Vector3f(0, 1.9f, 0));
		for (int i = -1; i <= 1; i += 2) {
			String n = i < 0 ? "_l" : "_r";
			POINTS.put("leg" + n, new Vector3f(i * .165f, 1.18f, .04f));
			POINTS.put("shin" + n, new Vector3f(i * .214f, .12f, 0));
			POINTS.put("arm" + n, new Vector3f(i * .458f, 2.43f, -.045f));
			POINTS.put("forearm" + n, new Vector3f(i * .542f, 1.39f, .085f));
			POINTS.put("hand" + n, new Vector3f(i * .50f, .75f, .10f));
		}
	}

	static Vector3f at(Rig rig, float k, String part, Vector3f rest) {
		int i = Arrays.asList(Skeleton.PARTS).indexOf(part);
		Vector3f p = rig.skeleton.parts[i].transformPosition(new Vector3f(rest));
		double r = Math.toRadians(rig.turn(k)), cos = Math.cos(r), sin = Math.sin(r);
		return new Vector3f((float) (rig.at(0, k) + p.x * cos - p.z * sin), (float) (rig.at(1, k) + p.y), (float) (rig.at(2, k) + p.x * sin + p.z * cos));
	}

	/** Результат одной сцены */
	static final class Sum {
		double slide, slideMid, spin, jerk, turn, jump, sink, lift;
		int bad, contacts;
		String where = "";
	}

	static Sum run(Scene scene, StringBuilder dump) {
		Rig rig = new Rig();
		Cue c = new Cue();
		Sum sum = new Sum();
		double x = 0, y = 0, z = 0;
		float yaw = 0, head = 0;
		double[] slid = new double[2], from = new double[2];
		int[] frames = new int[2];
		Vector3f[][] was = new Vector3f[2][2];
		Map<String, Vector3f> before = new HashMap<>(), steps = new HashMap<>();
		List<Double> slides = new ArrayList<>();
		float headWas = Float.NaN, spinWas = 0, turnWas = Float.NaN;
		int n = 0;
		for (int tick = 0; tick < scene.seconds * 20; tick++) {
			float t = tick / 20f;
			c.head = Float.NaN;
			scene.script.at(t, c, rig);
			if (Float.isNaN(c.head)) c.head = c.yaw;
			// как сервер: корпус и голова идут к цели с потолком на тик, тело ещё и сдвигается
			yaw += Math.max(-24, Math.min(24, Rig.wrap(c.yaw - yaw)));
			head += Math.max(-10, Math.min(10, Rig.wrap(c.head - head)));
			x += c.vx; z += c.vz; y = rig.ground.at(x, z);
			rig.o.bend = c.bend;
			rig.tick(x, y, z, yaw, head, c.pitch);
			for (int f = 0; f < 3; f++) {
				float k = (f + 1) / 3f;
				rig.frame(k, n == 0 ? 10 : DT);
				if (dump != null) write(rig, k, dump);
				if (n++ < 6) { before.clear(); steps.clear(); headWas = Float.NaN; continue; }
				// ступни
				for (int i = 0; i < 2; i++) {
					String part = i == 0 ? "boot_l" : "boot_r";
					int s = i == 0 ? -1 : 1;
					Vector3f[] now = {at(rig, k, part, new Vector3f(s * HEEL.x, 0, HEEL.z)), at(rig, k, part, new Vector3f(s * BALL.x, 0, BALL.z))};
					double[] high = {now[0].y - rig.ground.at(now[0].x, now[0].z), now[1].y - rig.ground.at(now[1].x, now[1].z)};
					int low = high[0] < high[1] ? 0 : 1;
					sum.sink = Math.max(sum.sink, -high[low]);
					boolean on = high[low] < .015;
					if (on && was[i][0] != null) {
						slid[i] += Math.hypot(now[low].x - was[i][low].x, now[low].z - was[i][low].z);
						frames[i]++;
					} else if (!on) {
						if (frames[i] > 4) { slides.add(slid[i]); if (slid[i] > sum.slide) sum.slide = slid[i]; }
						slid[i] = 0; frames[i] = 0;
					}
					sum.lift = Math.max(sum.lift, high[low]);
					was[i] = now;
				}
				// голова в мире
				float look = rig.turn(k) + (float) Math.toDegrees(rig.muscles.state.yaw);
				if (!Float.isNaN(headWas)) {
					float spin = Rig.wrap(look - headWas) / DT;
					sum.spin = Math.max(sum.spin, Math.abs(spin));
					if (!Float.isNaN(turnWas)) sum.jerk = Math.max(sum.jerk, Math.abs(spin - spinWas) / DT);
					spinWas = spin; turnWas = 1;
				}
				headWas = look;
				// суставы: колено впереди линии бедро - щиколотка, локоть позади линии плечо - запястье
				double r = Math.toRadians(rig.turn(k));
				Vector3f ahead = new Vector3f((float) -Math.sin(r), 0, (float) Math.cos(r));
				for (String side : new String[]{"_l", "_r"}) {
					int s = side.equals("_l") ? -1 : 1;
					Vector3f hip = at(rig, k, "leg" + side, new Vector3f(s * .085f, 1.86f, -.03f)), knee = at(rig, k, "leg" + side, POINTS.get("leg" + side)), ankle = at(rig, k, "shin" + side, POINTS.get("shin" + side));
					Vector3f mid = new Vector3f(hip).lerp(ankle, knee.distance(hip) / (knee.distance(hip) + ankle.distance(knee)));
					if (new Vector3f(knee).sub(mid).dot(ahead) < -.03) { sum.bad++; sum.where += " колено" + side + "@" + t; }
					Vector3f shoulder = at(rig, k, "arm" + side, new Vector3f(s * .435f, 3.13f, -.08f)), elbow = at(rig, k, "arm" + side, POINTS.get("arm" + side)), wrist = at(rig, k, "forearm" + side, POINTS.get("forearm" + side));
					mid = new Vector3f(shoulder).lerp(wrist, elbow.distance(shoulder) / (elbow.distance(shoulder) + wrist.distance(elbow)));
					if (new Vector3f(elbow).sub(mid).dot(ahead) > .06) { sum.bad++; sum.where += " локоть" + side + "@" + t; }
				}
				// скачки: точка тела относительно места тела за кадр
				Vector3f place = new Vector3f((float) rig.at(0, k), (float) rig.at(1, k), (float) rig.at(2, k));
				for (var one : POINTS.entrySet()) {
					Vector3f now = at(rig, k, one.getKey(), one.getValue()).sub(place), old = before.put(one.getKey(), now);
					if (old == null) continue;
					// плавное движение почти не меняет скорость за 1/60 секунды, скачок меняет сразу
					Vector3f step = new Vector3f(now).sub(old), last = steps.put(one.getKey(), step);
					double jolt = last == null ? 0 : step.distance(last);
					if (jolt > sum.jump) { sum.jump = jolt; if (jolt > JUMP) sum.where = " рывок " + one.getKey() + "@" + t; }
				}
			}
		}
		for (int i = 0; i < 2; i++) if (frames[i] > 4) { slides.add(slid[i]); sum.slide = Math.max(sum.slide, slid[i]); }
		Collections.sort(slides);
		sum.contacts = slides.size();
		sum.slideMid = slides.isEmpty() ? 0 : slides.get(slides.size() / 2);
		return sum;
	}

	static void write(Rig rig, float k, StringBuilder out) {
		out.append(rig.at(0, k)).append(' ').append(rig.at(1, k)).append(' ').append(rig.at(2, k)).append(' ').append(rig.turn(k));
		for (int i = 0; i <= Skeleton.PARTS.length; i++) {
			var m = i < Skeleton.PARTS.length ? rig.skeleton.parts[i] : rig.skeleton.chest;
			for (float v : m.get(new float[16])) out.append(' ').append(v);
		}
		out.append('\n');
	}

	public static void main(String[] args) throws Exception {
		if (args.length > 1) {
			for (Scene scene : SCENES) {
				StringBuilder out = new StringBuilder();
				run(scene, out);
				Files.writeString(Path.of(args[1], scene.name.replace(' ', '_') + ".txt"), out);
			}
			return;
		}
		System.out.printf("%-18s %9s %9s %8s %9s %8s %8s %7s%n", "сцена", "скольз", "медиана", "голова", "ускор", "рывок", "в земле", "вывих");
		int failed = 0;
		for (Scene scene : SCENES) {
			Sum s = run(scene, null);
			double limit = scene.name.matches("бежит|ступени|ранен") ? JUMP * 1.6 : JUMP;      // на бегу, по ступеням и когда отшатнулся, ноги и у живого ходят резче
			boolean ok = s.slide <= SLIDE && s.spin <= SPIN && s.jerk <= JERK && s.jump <= limit && s.sink <= SINK && s.bad == 0;
			failed += ok ? 0 : 1;
			System.out.printf("%-18s %9.3f %9.3f %8.0f %9.0f %8.3f %8.3f %7d  %s%s%n", scene.name, s.slide, s.slideMid, s.spin, s.jerk, s.jump, s.sink, s.bad, ok ? "хорошо" : "ПЛОХО", ok ? "" : s.where.substring(0, Math.min(70, s.where.length())));
		}
		System.out.printf("предел             %9.3f %9s %8.0f %9.0f %8.3f %8.3f %7d%n", SLIDE, "", SPIN, JERK, JUMP, SINK, 0);
		System.out.println(failed == 0 ? "походка: всё в пределах" : "походка: плохих сцен " + failed + " из " + SCENES.size());
		System.exit(failed == 0 ? 0 : 1);
	}
}
