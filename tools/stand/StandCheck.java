import java.nio.file.*;
import java.util.*;
import java.util.function.BiConsumer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import ru.slaviki.horror.client.intruder.*;
import ru.slaviki.horror.intruder.*;

/**
 * Ломает тело всеми переходами подряд: каждый приказ сервера сменяется каждым на входе, в середине и на выходе, при 30 и 60 к/с, рваных кадрах, паузах,
 * лишних проходах за кадр и пропущенных тиках (EntityCulling). Ищет Т-позу, вывихи, нечисла, скачки и скольжение. Запуск: tools/stand.sh [old]
 */
public class StandCheck {
	/** Приказы сервера на этот тик */
	static final class Cue {
		double ahead, up;      // блоков в тик: вперёд и вверх
		float yaw, head = Float.NaN, pitch, bend;
		boolean posed;
		Gait.Manner manner = Gait.Manner.OWN;
	}

	/** t - секунд от начала приказа */
	interface Order { void at(float t, Cue c, Flesh f); }

	static final String REACHES = "рука к камере";
	static final Map<String, Order> ORDERS = new LinkedHashMap<>();
	static void add(String name, Order order) { ORDERS.put(name, order); }

	static {
		add("покой", (t, c, f) -> { });
		add("шаг", (t, c, f) -> c.ahead = .19);
		add("крадётся", (t, c, f) -> { c.ahead = .08; c.manner = Gait.Manner.SNEAK; });
		add("бег", (t, c, f) -> c.ahead = .42);
		add("бег и стоп", (t, c, f) -> c.ahead = t < .45f ? .42 : Math.max(0, .42 - (t - .45f) * 1.6));
		add("разворот", (t, c, f) -> c.yaw += 170);
		add("присед", (t, c, f) -> c.bend = 1);
		add("четвереньки", (t, c, f) -> { c.bend = 1; f.o.crawl = c.posed = true; c.ahead = .13; });
		add("лезет", (t, c, f) -> { f.o.climb = c.posed = true; c.up = .13; });
		add("на край", (t, c, f) -> { f.o.climb = c.posed = true; f.o.gripY = Math.max(.05f, 4 - t * 2.6f); f.o.gripZ = t < 1.2f ? .6f : .6f - (t - 1.2f); c.up = .1; c.bend = t > 1.3f ? .7f : 0; });
		add("окно", (t, c, f) -> { c.bend = .9f; f.o.wall = 1.5f; f.o.sill = 1.15f; f.o.jaw = .5f; });
		add("дверь", (t, c, f) -> { c.bend = .69f; f.o.left = f.o.right = .5f; f.o.wall = .9f; f.o.knockY = 1.3f; c.ahead = t > .7f ? .1 : 0; });
		add("люк", (t, c, f) -> { c.bend = 1; f.o.gesture = Gesture.WORK; f.o.gestureY = .35f; c.pitch = 50; });
		add("стук", (t, c, f) -> { f.o.wall = 1.5f; f.o.knockY = 1.75f; f.tap = Skeleton.tap(t % .5f); f.o.tilt = .35f; });
		add("испуг", (t, c, f) -> { f.o.gesture = Gesture.FLINCH; f.o.jaw = .35f; f.o.tilt = .2f; });
		add("замах", (t, c, f) -> { f.o.gesture = Gesture.REAR; f.o.jaw = .8f; f.o.tilt = .3f; });
		add("изучает", (t, c, f) -> { f.o.gesture = Gesture.STUDY; f.o.gestureY = 1.3f; f.o.wall = 1.4f; });
		add("возится", (t, c, f) -> { f.o.gesture = Gesture.WORK; f.o.gestureY = 1.5f; f.o.wall = 1.2f; });
		add("выпад", (t, c, f) -> { c.ahead = .45; f.o.reach = f.o.sharp = true; f.o.jaw = 1; c.manner = Gait.Manner.HUNT; });
		add("захват", (t, c, f) -> { f.o.hold = f.o.sharp = true; f.o.jaw = 1; c.bend = .42f; });
		add("чучело", (t, c, f) -> { f.o.cross = true; f.o.tilt = .22f; c.pitch = 55; });
		add("поедание", (t, c, f) -> f.eats(t * 20, c));
		add(REACHES, (t, c, f) -> f.eats(50 + t * 20, c));
		add("прячется", (t, c, f) -> { f.o.hide = c.posed = true; f.o.peek = t < .5f ? .01f : -.6f; });
		add("висит", (t, c, f) -> { f.o.hang = c.posed = true; c.head = 40; });
		add("ранен", (t, c, f) -> { c.ahead = .2; c.manner = Gait.Manner.HURT; c.head = 160; c.yaw = 48; });
		add("уход", (t, c, f) -> { c.yaw += 180; c.ahead = t < .1f ? 0 : .42; });
	}

	/** Как идут кадры: сколько секунд до следующего. n - номер кадра */
	record Rate(String name, java.util.function.IntToDoubleFunction dt) {}
	static final Rate[] RATES = {new Rate("60", n -> 1 / 60.), new Rate("30", n -> 1 / 30.),
			new Rate("рваные", n -> new double[]{.008, .05, .017, .11, .02, .24, .009, .033}[n % 8])};

	static final String[] PARTS = Skeleton.PARTS;
	static int part(String name) { return Arrays.asList(PARTS).indexOf(name); }

	/** Что насчитали: вид беды - сколько кадров, худшее число и где */
	static final class Fault { int frames; double worst; String where = ""; final Map<String, Integer> pairs = new TreeMap<>(); }
	static final Map<String, Fault> FAULTS = new LinkedHashMap<>();
	static long total;
	/** Второй аргумент: переход, о котором печатать каждый плохой кадр */
	static String WATCH;
	static int shown;

	static void fault(String kind, double value, String where, String pair) {
		Fault f = FAULTS.computeIfAbsent(kind, k -> new Fault());
		f.frames++;
		f.pairs.merge(pair, 1, Integer::sum);
		if (WATCH != null && pair.startsWith(WATCH) && shown++ < 40) System.out.printf(Locale.ROOT, "    %s %.2f %s%n", kind, value, where);
		if (value > f.worst || Double.isNaN(f.worst)) { f.worst = value; f.where = where; }
	}

	/** Пределы */
	static final double T = .80, SCALE = .15, POP = .30, POP_ANGLE = 38, FAST = 26, SLIDE = .012;
	/** Скачок - это ещё и быстро: за длинный рваный кадр тело вправе пройти много */
	static final double POP_FAST = 13, SPIN = 1000;

	/** Наблюдатель одной съёмки */
	static final class Eye {
		final String pair;
		Quaternionf[] was;
		Vector3f[] hands;
		double[] step = new double[2], turn = new double[PARTS.length];
		double[] stepWas = new double[2], turnWas = new double[PARTS.length];
		double dtWas = 1;
		Vector3d[] soles = new Vector3d[2];
		String name;
		Eye(String pair) { this.pair = pair; }

		/** calm - между кадрами была пауза, скачок законен */
		void look(Flesh f, float k, double dt, boolean cut, String at) {
			total++;
			Matrix4f[] p = f.skeleton.parts;
			for (int i = 0; i <= p.length; i++) {
				Matrix4f m = i < p.length ? p[i] : f.skeleton.chest;
				float[] v = m.get(new float[16]);
				for (float x : v) if (!Float.isFinite(x)) { fault("нечисло", 1, at + " " + (i < p.length ? PARTS[i] : "chest"), pair); was = null; return; }
				double want = i < 2 ? .87 : 1;
				for (int c = 0; c < 3; c++) {
					double len = Math.sqrt(v[c * 4] * v[c * 4] + v[c * 4 + 1] * v[c * 4 + 1] + v[c * 4 + 2] * v[c * 4 + 2]);
					if (Math.abs(len - want) > SCALE) fault("масштаб", Math.abs(len - want), at + " " + (i < p.length ? PARTS[i] : "chest"), pair);
				}
			}
			// Т-ность: обе руки вбок от груди и почти прямые
			Vector3f across = f.skeleton.chest.transformDirection(new Vector3f(1, 0, 0)).normalize(), front = f.skeleton.chest.transformDirection(new Vector3f(0, 0, 1)).normalize(), spine = f.skeleton.chest.transformDirection(new Vector3f(0, 1, 0)).normalize();
			double t = 1;
			Vector3f[] palms = new Vector3f[2];
			for (int i = 0; i < 2; i++) {
				String side = i == 0 ? "_l" : "_r";
				int s = i == 0 ? -1 : 1;
				Vector3f shoulder = p[part("arm" + side)].transformPosition(new Vector3f(s * .435f, 3.13f, -.08f)), elbow = p[part("arm" + side)].transformPosition(new Vector3f(s * .458f, 2.43f, -.045f)),
						wrist = p[part("forearm" + side)].transformPosition(new Vector3f(s * .542f, 1.39f, .085f));
				palms[i] = p[part("hand" + side)].transformPosition(new Vector3f(s * .52f, 1.17f, .09f));
				Vector3f arm = new Vector3f(wrist).sub(shoulder);
				double long_ = arm.length() / 1.75;
				arm.normalize();
				double aside = arm.dot(across) * s;
				t = Math.min(t, Math.max(0, aside) * Math.max(0, Math.min(1, (long_ - .72) / .2)));
				// рука висит, а локоть торчит вперёд; рука впереди, а локоть вывернут вверх к лицу
				Vector3f mid = new Vector3f(shoulder).lerp(wrist, .4f), bow = new Vector3f(elbow).sub(mid);
				double down = -arm.dot(spine);
				if (down > .75 && bow.dot(front) > .10) fault("локоть", bow.dot(front), at + side, pair);
				Vector3f hip = p[part("leg" + side)].transformPosition(new Vector3f(s * .085f, 1.86f, -.03f)), knee = p[part("leg" + side)].transformPosition(new Vector3f(s * .165f, 1.18f, .04f)),
						ankle = p[part("shin" + side)].transformPosition(new Vector3f(s * .214f, .12f, -.005f));
				Vector3f ahead = f.o.hang || f.muscles.state.hang > 0 ? p[2].transformDirection(new Vector3f(0, 0, 1)).normalize() : new Vector3f(0, 0, 1);
				mid = new Vector3f(hip).lerp(ankle, .39f);
				Vector3f bend = new Vector3f(knee).sub(mid), leg = new Vector3f(ankle).sub(hip).normalize();
				// вперёд для колена - поперёк ноги, в сторону живота
				Vector3f fore = new Vector3f(ahead).fma(-ahead.dot(leg), leg);
				if (fore.length() > .35 && bend.dot(fore.normalize()) < -.05) fault("колено", -bend.dot(fore), at + side, pair);
			}
			if (t > T) { fault("Т-поза", t, at, pair); }
			// скачки в осях тела: один кадр быстрее обоих соседей
			Quaternionf[] now = new Quaternionf[PARTS.length];
			for (int i = 0; i < PARTS.length; i++) now[i] = p[i].getUnnormalizedRotation(new Quaternionf()).normalize();
			if (was != null) {
				double[] turnNow = new double[PARTS.length], stepNow = new double[2];
				for (int i = 0; i < PARTS.length; i++) {
					double dot = Math.min(1, Math.abs(was[i].dot(now[i])));
					turnNow[i] = Math.toDegrees(2 * Math.acos(dot));
				}
				for (int i = 0; i < 2; i++) stepNow[i] = hands[i].distance(palms[i]);
				boolean flips = f.muscles.state.hang > 0 && f.muscles.state.hang < 1;      // переворот всего тела, а не руки
				if (!cut && dtWas > 0) {
					for (int i = 0; i < 2; i++) {
						// соседние кадры приводятся к той же длине
						double pop = step[i] - Math.max(stepWas[i] / dtWas, stepNow[i] / dt) * dtStep;
						if (!cutWas && !cut2 && pop > POP && step[i] / dtStep > POP_FAST && !flips) fault("скачок кисти", pop, nameWas + " рука " + i, pair);
						if (stepNow[i] / dt > FAST && stepNow[i] > .25 && !flips) fault("кисть быстрее " + (int) FAST + " бл/с", stepNow[i] / dt, at + " рука " + i, pair);
					}
					for (int i = 0; i < PARTS.length; i++) {
						double pop = turn[i] - Math.max(turnWas[i] / dtWas, turnNow[i] / dt) * dtStep;
						if (!cutWas && !cut2 && pop > POP_ANGLE && turn[i] / dtStep > SPIN) fault("скачок сустава", pop, nameWas + " " + PARTS[i], pair + " " + PARTS[i]);
					}
				}
				stepWas = step; turnWas = turn; step = stepNow; turn = turnNow; dtWas = dtStep > 0 ? dtStep : dt; dtStep = dt; cutWas = cut2; cut2 = cut; nameWas = at;
			}
			was = now;
			hands = palms;
			// опорная ступня стоит в мире
			for (int i = 0; i < 2; i++) {
				Vector3d sole = f.sole(i, k);
				boolean on = !f.gait.feet[i].air() && f.muscles.state.plant > .999f && f.muscles.state.climb == 0 && f.muscles.state.hang == 0 && !f.in.posed && f.planted(i, k) && sole.y < .02;
				if (on && soles[i] != null && !cut) {
					double slid = Math.hypot(sole.x - soles[i].x, sole.z - soles[i].z);
					if (slid > SLIDE) fault("скольжение", slid, at + (i == 0 ? " л" : " п"), pair);
				}
				soles[i] = on ? sole : null;
			}
		}
		double dtStep;
		boolean cutWas = true, cut2 = true;
		String nameWas = "";
	}

	/** Необычное за кадр: повторный проход, пропуск кадров, пропуск тиков */
	enum Odd { NONE, TWICE, HIDDEN, CULLED }

	static void play(String a, String b, float cut, Rate rate, Odd odd, float gap) {
		// рука тянется к камере на 50-м тике сцены: всё, что до этого, проигрывается заранее
		float lead = a.equals(REACHES) ? 2.5f : 0;
		if (lead > 0 && cut > 1.1f) cut = 1.1f;       // после захвата сцену уже не сорвать
		String pair = a + " -> " + b;
		Flesh f = new Flesh();
		Eye eye = new Eye(pair);
		Cue c = new Cue();
		double time = 0, x = 0, y = 0, z = 0;
		float yaw = 0, headYaw = 0, base = 0, bend = 0;
		double pace = 0;
		int ticks = 0, n = 0;
		float all = cut + 1.3f + gap;
		double hideFrom = odd == Odd.HIDDEN || odd == Odd.CULLED ? cut - .05 : 1e9, hideTo = hideFrom + gap, seen = -1;
		// полсекунды покоя, чтобы тело встало
		while (time < .5 + lead + all) {
			double dt = rate.dt.applyAsDouble(n++);
			time += dt;
			while (ticks * .05 <= time) {
				double t = ticks * .05 - .5 - lead;
				boolean second = t >= cut;
				c.ahead = c.up = 0; c.yaw = base; c.head = Float.NaN; c.pitch = c.bend = 0; c.posed = false; c.manner = Gait.Manner.OWN;
				f.calm();
				if (t >= -lead) ORDERS.get(second ? b : a).at((float) (second ? t - cut : t), c, f);
				if (Float.isNaN(c.head)) c.head = c.yaw;
				bend += Math.max(-.06f, Math.min(.25f, c.bend - bend));
				yaw += Math.max(-24, Math.min(24, Flesh.wrap(c.yaw - yaw)));
				headYaw += Math.max(-20, Math.min(20, Flesh.wrap(c.head - headYaw)));
				double r = Math.toRadians(yaw);
				pace = c.ahead > pace ? Math.min(c.ahead, pace + .07) : Math.max(c.ahead, pace * .6);      // разгон и трение, как у моба на земле
				x -= Math.sin(r) * pace; z += Math.cos(r) * pace; y = Math.max(0, c.up > 0 ? y + c.up : y - .4);
				f.o.bend = bend;
				f.in.posed = c.posed || y > .01;
				f.in.manner = c.manner;
				boolean culled = odd == Odd.CULLED && t >= hideFrom && t < hideTo;
				f.tick(x, y, z, yaw, headYaw, c.pitch, culled);
				ticks++;
			}
			double t = time - .5 - lead;
			if (t >= hideFrom && t < hideTo) continue;       // не рисуют
			float k = (float) (time / .05 - (ticks - 1));
			boolean jump = seen < 0 || time - seen > rate.dt.applyAsDouble(n - 1) * 1.5 + .001;
			f.frame(k);
			String at = String.format(Locale.ROOT, "%s [%s%s%s] %.2f", pair, rate.name, odd == Odd.NONE ? "" : " " + odd, gap > 0 ? " " + gap : "", t);
			if (t > -.2) eye.look(f, k, jump ? time - Math.max(0, seen) : dt, jump, at);
			seen = time;
			if (odd == Odd.TWICE && n % 3 == 0) {
				// тень, стекло или планшет рисуют его ещё раз с меньшей долей тика
				f.frame(k * .6f);
				Eye other = new Eye(pair);
				other.look(f, k * .6f, dt, true, at + " второй проход");
			}
		}
	}

	public static void main(String[] args) throws Exception {
		WATCH = args.length > 1 ? args[1] : null;
		List<String> names = new ArrayList<>(ORDERS.keySet());
		float[] cuts = {.10f, .55f, 1.5f};
		for (String a : names) for (String b : names) {
			if (a.equals(b) || b.equals(REACHES)) continue;
			for (float cut : cuts) {
				for (Rate rate : RATES) play(a, b, cut, rate, Odd.NONE, 0);
				play(a, b, cut, RATES[0], Odd.TWICE, 0);
			}
			for (float gap : new float[]{.3f, .9f, 3}) {
				play(a, b, .55f, RATES[0], Odd.HIDDEN, gap);
				play(a, b, .55f, RATES[0], Odd.CULLED, gap);
			}
		}
		System.out.printf("кадров %d, переходов %d%n", total, (names.size() - 1) * (names.size() - 1));
		String[] kinds = {"нечисло", "масштаб", "Т-поза", "локоть", "колено", "скачок кисти", "кисть быстрее " + (int) FAST + " бл/с", "скачок сустава", "скольжение"};
		int bad = 0;
		for (String kind : kinds) {
			Fault fault = FAULTS.getOrDefault(kind, new Fault());
			System.out.printf(Locale.ROOT, "%-22s кадров %6d, переходов %3d, худшее %7.2f  %s%n", kind, fault.frames, fault.pairs.size(), fault.worst, fault.where);
			// Т-позы, нечисел и вывихов не бывает вовсе; редкий быстрый кадр на невозможной паре приказов допустим, но не чаще 150 на миллион
			boolean ok = fault.frames <= (kind.startsWith("скач") || kind.startsWith("кисть") || kind.equals("скольжение") || kind.equals("локоть") ? total * 150 / 1000000 : 0);
			bad += ok ? 0 : 1;
		}
		if (args.length > 0) for (var e : FAULTS.entrySet()) if (e.getKey().startsWith(args[0]))
			e.getValue().pairs.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(60).forEach(p -> System.out.println("  " + p.getKey() + ": " + p.getValue()));
		System.out.println(bad == 0 ? "тело: всё в пределах" : "тело: вышло за предел: " + bad);
		System.exit(bad == 0 ? 0 : 1);
	}
}
