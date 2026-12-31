import java.util.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3d;
import ru.slaviki.horror.client.intruder.*;
import ru.slaviki.horror.intruder.*;

/** Двадцать с лишним захватов: штатив выше, ниже, боком, спиной, тело встало неточно, тесный проход, неровная земля, 30 и 60 к/с, рваные кадры, зритель пришёл с середины */
public class FeastCheck {
	record Case(String name, double x, double z, float yaw, float up, float turned, float pitch, float room, double slope) {}

	static final Case[] CASES = {
			new Case("ровно", 0, 0, 0, 0, 0, 0, 9, 0), new Case("выше на .25", 0, 0, 0, .25f, 0, 0, 9, 0), new Case("выше на .5", 0, 0, 0, .5f, 0, 0, 9, 0), new Case("ниже на .25", 0, 0, 0, -.25f, 0, 0, 9, 0),
			new Case("ниже на .5", 0, 0, 0, -.5f, 0, 0, 9, 0), new Case("объектив вбок", 0, 0, 0, 0, 90, 0, 9, 0), new Case("объектив в другой бок", 0, 0, 0, 0, -90, 0, 9, 0), new Case("объектив от него", 0, 0, 0, 0, 179, 0, 9, 0),
			new Case("объектив от него, другая сторона", 0, 0, 0, 0, -179, 0, 9, 0), new Case("объектив вниз", 0, 0, 0, 0, 20, 45, 9, 0), new Case("объектив вверх", 0, 0, 0, 0, -20, -30, 9, 0), new Case("встал левее", .15, 0, 0, 0, 0, 0, 9, 0),
			new Case("встал правее", -.15, 0, 0, 0, 0, 0, 9, 0), new Case("встал дальше", 0, -.12, 0, 0, 0, 0, 9, 0), new Case("встал ближе", 0, .15, 0, 0, 0, 0, 9, 0), new Case("повёрнут на 10", 0, 0, 10, 0, 0, 0, 9, 0),
			new Case("повёрнут на -10", 0, 0, -10, 0, 0, 0, 9, 0), new Case("тесно с боков", 0, 0, 0, 0, 0, 0, .55f, 0), new Case("подъём", 0, 0, 0, .3f, 0, 0, 9, .14), new Case("спуск", 0, 0, 0, -.3f, 0, 0, 9, -.14),
			new Case("всё сразу", .1, -.08, -7, .4f, 140, 30, .6f, .1), new Case("всё сразу наоборот", -.1, .1, 8, -.4f, -120, -15, .6f, -.1)};

	static final double[][] RATES = {{1 / 60.}, {1 / 30.}, {.008, .05, .017, .11, .02, .19, .009, .033}};
	static final String[] RATE = {"60", "30", "рваные"};

	/** Что меряется, предел и худшее */
	static final class Limit {
		final String name; final double most; double worst; String where = "";
		Limit(String name, double most) { this.name = name; this.most = most; ALL.add(this); }
		void see(double v, String at) { if (!(v <= worst)) { worst = v; where = at; } }
	}

	static final List<Limit> ALL = new ArrayList<>();
	static final Limit NAN = new Limit("нечисла и растяжение костей", 0), PALM = new Limit("ладонь от корпуса, блоки", .05), FACE = new Limit("ладонь мимо корпуса, градусы", 45), OTHER = new Limit("вторая рука у камеры (ближе .35)", 0),
			PATH = new Limit("камера за 1/60 с, блоки", .16), SEAM = new Limit("скачок камеры в миг захвата, блоки", .002), BITE = new Limit("зубы от камеры в тик укуса, блоки", .06), MOUTH = new Limit("рот мимо обещанного места, блоки", .03),
			FEET = new Limit("скольжение опорной стопы за кадр, блоки", .012), SINK = new Limit("стопа в земле, блоки", .06), HEAD = new Limit("рука сквозь голову, блоки", .02), VIEW = new Limit("глаза или зубы за краем кадра, градусы", 0),
			LATE = new Limit("поздний зритель: голова и кисть с камерой, блоки", .06), FREE = new Limit("поздний зритель: корпус и другая рука, блоки", .08), POP = new Limit("рывок кисти или головы за 1/60 с, блоки", .20), ELBOW = new Limit("рука распрямлена, доля", .995), TPOSE = new Limit("Т-ность", .5);

	static Table table(Case c) {
		Table t = new Table() {
			@Override double ground(double x, double z) { return z * c.slope; }
		};
		t.room = c.room;
		// штатив стоит в мире, а тело встало как встало: место штатива в осях тела
		double r = Math.toRadians(c.yaw), cos = Math.cos(r), sin = Math.sin(r), dx = -c.x, dz = Feast.STAND - c.z;
		t.yaw = 0;
		t.tripod.x = (float) (dx * cos + dz * sin);
		t.tripod.z = (float) (dz * cos - dx * sin);
		t.tripod.y = 12.5f / 16 + c.up;
		t.tripod.yaw = (float) Math.toRadians(c.turned + c.yaw);
		t.tripod.pitch = (float) Math.toRadians(c.pitch);
		return t;
	}

	static void run(Case c, int rate, float from) {
		Table t = table(c), late = null;
		String who = c.name + " [" + RATE[rate] + "]";
		double time = 0;
		int ticks = 0, n = 0;
		Vector3f camWas = null, handWas = null, headWas = null, handStep = null, headStep = null;
		Vector3d[] soles = new Vector3d[2];
		double was = 0;
		while (true) {
			time += RATES[rate][n++ % RATES[rate].length];
			while (ticks * .05 <= time) { t.tick(ticks - 20); if (late != null) late.tick(ticks - 20); else if (ticks - 20 == from) { late = table(c); late.tick(from); } ticks++; }
			float k = (float) (time / .05 - (ticks - 1)), age = ticks - 21 + k;
			if (age > Feast.END + 6) break;
			t.frame(k, age);
			double dt = time - was;
			was = time;
			String at = String.format(Locale.ROOT, "%s тик %.1f", who, age);
			String fault = Trace.fault(t.skeleton);
			NAN.see(fault == null || fault.startsWith("Т") ? 0 : 1, at + " " + fault);
			TPOSE.see(Trace.spread(t.skeleton), at);
			Vector3f palm = t.skeleton.palmOf(Meal.HAND, new Vector3f()), other = t.skeleton.palmOf(-Meal.HAND, new Vector3f()), head = t.skeleton.nape;
			if (age > Feast.REACH && age < Feast.EMPTY) ELBOW.see(t.skeleton.wrist(Meal.HAND, new Vector3f()).distance(t.skeleton.shoulder(Meal.HAND, new Vector3f())) / Skeleton.ARM, at);
			if (age >= 0) {
				Matrix4f cam = t.camera();
				Vector3f place = cam.transformPosition(new Vector3f());
				if (camWas != null && age < Feast.EMPTY) PATH.see(place.distance(camWas) * Math.min(1, 1 / 60. / dt), at);
				camWas = place;
				if (age >= Feast.GRAB && age < Feast.EMPTY - 3) {
					Matrix4f cam_ = cam; cam = Meal.grasp(t.spot);
					PALM.see(palm.distance(cam.transformPosition(Meal.hold(new Vector3f()))), at);
					Vector3f in = cam.transformDirection(new Vector3f(-Meal.HAND, 0, 0)), looks = t.skeleton.parts[Table.HANDS[Meal.HAND < 0 ? 0 : 1]].transformDirection(Skeleton.palm(Meal.HAND));
					FACE.see(Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, in.dot(looks))))), at);
					cam = cam_;
					OTHER.see(other.distance(place) < .35 ? 1 : 0, at);
					// предплечье и плечо держатся в стороне от черепа
					Vector3f skull = t.skeleton.parts[0].transformPosition(new Vector3f(0, 3.25f, .42f)), elbow = t.skeleton.elbow(Meal.HAND, new Vector3f()), wrist = t.skeleton.wrist(Meal.HAND, new Vector3f());
					for (float u = 0; u <= 1; u += .1f) HEAD.see(.36 - new Vector3f(elbow).lerp(wrist, u).distance(skull), at);
				}
				if (age > Feast.RAISED && age < Feast.BITE - 4) {
					MOUTH.see(t.skeleton.mouth.distance(Meal.MOUTH), at);
					Matrix4f eye = new Matrix4f(cam).translate(0, 0, -Feast.LENS).invert();
					for (Vector3f f : new Vector3f[]{new Vector3f(-.112f, 3.26f, .70f), new Vector3f(.112f, 3.26f, .70f), new Vector3f(0, 2.93f, .72f)}) {
						Vector3f seen = eye.transformPosition(t.skeleton.parts[0].transformPosition(f));
						VIEW.see(Math.max(0, Math.toDegrees(Math.atan2(Math.abs(seen.y), -seen.z)) - 34), at);
					}
				}
				for (int b = 0; b < Feast.BITES; b++) if (Math.abs(age - (Feast.BITE + b * Feast.EVERY)) < .02) {
					// край того, что останется после укуса, на зубах
					float cut = -Feast.LENS + (b == Feast.BITES - 1 ? .46f : Feast.eaten(b + 1));
					Vector3f edge = cam.transformPosition(new Vector3f(0, 0, cut)), teeth = new Vector3f(t.skeleton.mouth);
					edge.y = teeth.y = 0;
					BITE.see(edge.distance(teeth), at);
				}
			}
			if (Math.abs(age - Feast.GRAB) < .7) {
				Feast.Spot before = Meal.spot(Feast.GRAB - .01f, t.tripod, new Feast.Spot()), after = Meal.spot(Feast.GRAB + .01f, t.tripod, new Feast.Spot());
				SEAM.see(Math.hypot(Math.hypot(before.x - after.x, before.y - after.y), before.z - after.z), at);
				SEAM.see(Math.hypot(Math.hypot(before.x - t.tripod.x, before.y - t.tripod.y), before.z - t.tripod.z), at);
			}
			Vector3f crown = t.skeleton.parts[0].transformPosition(new Vector3f(0, 3.2f, .6f));
			if (handWas != null) {
				Vector3f h = new Vector3f(palm).sub(handWas).div((float) dt), q = new Vector3f(crown).sub(headWas).div((float) dt);
				if (handStep != null) { POP.see(h.distance(handStep) / 60 * Math.min(1, 1 / 60. / dt), at + " кисть"); POP.see(q.distance(headStep) / 60 * Math.min(1, 1 / 60. / dt), at + " голова"); }
				handStep = h; headStep = q;
			}
			handWas = palm; headWas = crown;
			for (int i = 0; i < 2; i++) {
				Vector3d sole = t.sole(i, k);
				boolean on = t.muscles.state.feet[i].air == 0 && sole.y - t.ground(sole.x, sole.z) < .02;
				if (age > 0) SINK.see(t.ground(sole.x, sole.z) - sole.y, at + String.format(Locale.ROOT, " air %.2f pitch %.2f spot %.3f sole %.3f", t.muscles.state.feet[i].air, t.muscles.state.feet[i].pitch, t.muscles.state.feet[i].y, sole.y));
				if (on && soles[i] != null) FEET.see(Math.hypot(sole.x - soles[i].x, sole.z - soles[i].z), at + (i == 0 ? " п" : " л"));
				soles[i] = on ? sole : null;
			}
			if (late != null && age > from + 1) {
				late.frame(k, age);
				if (age > Feast.GRAB && age < Feast.EMPTY) for (int part : new int[]{0, 2, 4, 6, 11})
					(part == 0 || part == 6 ? LATE : FREE).see(late.skeleton.parts[part].transformPosition(new Vector3f(0, 2, .2f)).distance(t.skeleton.parts[part].transformPosition(new Vector3f(0, 2, .2f))), at + " " + Skeleton.PARTS[part]);
			}
		}
	}

	public static void main(String[] args) {
		for (Case c : CASES) for (int rate = 0; rate < RATES.length; rate++) run(c, rate, rate == 0 ? 90 : rate == 1 ? 60 : 130);
		int bad = 0;
		for (Limit l : ALL) {
			boolean ok = l.worst <= l.most;
			bad += ok ? 0 : 1;
			System.out.printf(Locale.ROOT, "%-44s %8.3f из %-6.3f %s%n", l.name, l.worst, l.most, ok ? "хорошо" : "ПЛОХО " + l.where);
		}
		System.out.println("захватов: " + CASES.length * RATES.length + (bad == 0 ? ", сцена: всё в пределах" : ", сцена: вышло за предел: " + bad));
		System.exit(bad == 0 ? 0 : 1);
	}
}
