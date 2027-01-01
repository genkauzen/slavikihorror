package ru.slaviki.horror.client.intruder;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import ru.slaviki.horror.intruder.Gait;

/**
 * Поза Intruder: из нескольких чисел (фаза шага, скорость, пригнулся, выглядывает...) получает место каждой части тела.
 * Без классов игры, поэтому те же позы рендерит Blender: tools/poses.sh.
 * Единицы - блоки, Y вверх, лицо в +Z, части *_l лежат в -X.
 */
public final class Skeleton {
	public static final String[] PARTS = {"head", "jaw", "body", "coat", "arm_l", "forearm_l", "hand_l", "leg_l", "shin_l",
			"arm_r", "forearm_r", "hand_r", "leg_r", "shin_r", "boot_l", "paw_l", "boot_r", "paw_r", "neck"};
	/** Один шаг, как у игрока: ванильный звук шага раз в 1/0.6 блока */
	public static final float STEP = Gait.STEP;
	/** Плечо и предплечье */
	private static final float UPPER = .70f, FORE = 1.05f;
	public static final float ARM = UPPER + FORE;
	/** От запястья до кончиков ногтей */
	private static final float HAND = .76f;
	/** От запястья до середины ладони */
	public static final float PALM = .22f;
	/** Пределы запястья, радианы: сгиб к ладони, разгиб назад, увод вбок, поворот предплечья */
	private static final float FLEX = .75f, BACK = .85f, ASIDE = .35f, TWIST = 1.45f;
	/** На сколько блоков запястье сдвигается, чтобы пальцы легли куда надо */
	private static final float GIVE = .32f;
	private static final float TAP_HIT = .1f;
	/** Рост висящего, то же число, что Intruder.HUNG */
	private static final float HUNG = 3.7f;

	// точки вращения в покое, те же числа, что PIV в blender/build_intruder.py
	private static final Vector3f HIP = new Vector3f(0, 1.86f, -.03f);
	private static final Vector3f HEAD = new Vector3f(0, 3.11f, .30f);
	/** Где голова сидит на самом деле, пока он стоит: над плечами, а не перед грудью. Согнувшись, снова выносит её вперёд */
	private static final Vector3f SEAT = new Vector3f(0, 3.24f, .15f);
	/** Голова меньше, чем в модели: крупная читалась кукольной */
	private static final float HEAD_SIZE = .87f;
	/** Основание шеи между плечами: от него она и наклоняется */
	private static final Vector3f THROAT = new Vector3f(0, 3.02f, -.04f);
	/** Как наклон головы делят грудь и шея; остальное довершает сам череп */
	private static final float TILT_RIBS = .20f, TILT_NECK = .55f;
	private static final Vector3f JAW = new Vector3f(0, 3.04f, .36f);
	private static final Vector3f COAT = new Vector3f(0, 2.2f, -.03f);
	private static final Vector3f SHOULDER = new Vector3f(.435f, 3.13f, -.08f);
	private static final Vector3f ELBOW = new Vector3f(.458f, 2.43f, -.045f), WRIST = new Vector3f(.542f, 1.39f, .085f);
	private static final int BODY = index("body"), ARM_L = index("arm_l"), ARM_R = index("arm_r"), HAND_L = ARM_L + 2, HAND_R = ARM_R + 2, SHIN_L = index("shin_l"), SHIN_R = index("shin_r");
	/** Здесь гнётся спина: ниже таз и живот, выше грудь */
	private static final Vector3f SPINE = new Vector3f(0, 2.35f, -.05f);

	private static Vector3f side(int s, float x, float y, float z) {
		return new Vector3f(s * x, y, z);
	}

	/** Всё, от чего зависит поза. Значения уже сглажены по времени. */
	public static final class State {
		public float time;       // секунды
		public float breath;     // -1 выдохнул .. 1 вдохнул, уже с учётом глубины
		public float reach;      // тянет руки к жертве на бегу
		public float phase;      // радианы, пи на шаг
		public float speed;      // 0 - стоит, 1 - идёт, 2 - несётся
		public float bend;       // 0 - во весь рост, .5 - нагнулся под 3 блока, 1 - на корточках под 2 блока
		public float crawl;      // при полном сгибе: 0 - на двух ногах, 1 - на четвереньках
		public float moveX;      // куда идёт относительно лица: вбок...
		public float moveZ = 1;  // ...и вперёд
		public float turn;       // -1..1: встал за стволом боком, лицом к краю -X или +X
		public float peek;       // 0..1: высунул голову, .6 - виден один глаз
		public float grip;       // пальцы на краю ствола
		public float hold;       // держит человека перед лицом
		public float climb;      // лезет по стене
		public float hang;       // 1 - висит вниз головой, руки свисают
		public float gripY = 9;  // край, за который держится: высота над ступнями, 9 - края ещё нет
		public float gripZ = .6f; // и сколько до него вперёд
		public float wall = 9;   // сколько блоков до стены перед ним: руки в неё не заходят
		public float left = 9;   // сколько свободно слева и справа от середины тела: в проёме локти прижаты
		public float right = 9;

		public float pane = 1.55f; // сколько до двери или стекла, которого рука касается: помнится и пока рука опускается

	public Vector3f lens;
		public float knock;      // рука поднята к двери или стеклу
		public float tap;        // удар костяшками: 0..1..0
		public float knockY = 1.7f; // высота, куда стучит
		public float cross;      // 0..1: чучело, висит локтями на перекладине
		public float lean;       // 0..1: припал к окну, ладонь лежит на стекле
		public float sill = 1;   // нижний край стекла над ступнями
		public float yaw;        // взгляд относительно тела, радианы, плюс - вправо
		public float pitch;      // плюс - вниз
		public float tilt;       // голова набок
		public float jaw;        // 0..1, до 2 - вывихнута, так широко люди не открывают
		public float stretch;    // на сколько блоков голова вытянута вперёд на шее
		public float graspL = 1, graspR = 1;      // каждая рука хватает сама: доля от hold
		public float holdX, holdY = HOLD_Y, holdZ = HOLD_Z;     // запястья по бокам от этой точки
		/** Руки, которыми распоряжается сцена, и что она делает с телом: сколько таз ниже, правее и впереди обычного, насколько ссутулен и куда довёрнут плечами */
		public final Grip[] grips = {new Grip(), new Grip()};
		public float hipX, hipY, hipZ, hunch, arch, twist;
		/** Пальцы левой и правой модели: см. Fingers.shape */
		public final float[] curl = new float[2], spread = new float[2], thumb = new float[2];
		/** Рельеф под ногами: высота земли в точке относительно ступней. null - ровно */
		public Ground ground;
		public float slope;      // подъём впереди, блоков на блок, минус - спуск
		/** Ступни там, где они стоят на самом деле: 0 - левая модели, 1 - правая. Берёт их из Gait, plant - насколько им верить */
		public final Gait.Spot[] feet = {new Gait.Spot(), new Gait.Spot()};
		public float plant;
		/** Маятники рук, по одному на сторону: плечо, локоть, кисть. 1 - впереди, -1 - сзади */
		public final float[] swing = new float[2], late = new float[2], drag = new float[2];
		public final Arm[] arms = {new Arm(), new Arm()};
		public float weight;     // -1..1: стоя перенёс вес на левую или правую
		public float surge;      // радианы: корпус клонит разгон и торможение
		public float bank;       // радианы: на бегу валится внутрь поворота
		public float chest;      // радианы: грудь довернулась за взглядом, плюс - вправо
		public float sneak;      // 0..1: крадётся, голова едет ровно
		public float hunt;

	public float rear;

	public float flinch;

	public float study;

	public float work;

	public float workY = 1.0F;       // 0..1: решил, корпус вперёд, руки почти не качаются
		public float hurt;       // 0..1: закрывается плечом и предплечьем от того, на что смотрит
	}

	/** Рука по приказу сцены: сила 0..1, где середина ладони, куда пальцы, ладонь и локоть, на сколько плечо подано вперёд */
	public static final class Grip {
		public float k, far;
		public final Vector3f palm = new Vector3f(), along = new Vector3f(0, -1, 0), face = new Vector3f(0, 0, 1), pole = new Vector3f(0, 0, -1);
	}

	/** Как рука стояла в прошлый кадр: приказы сменяются за тик, а сустав живого не перескакивает */
	public static final class Arm {
		/** Быстрее этого не двигаются запястье (блоки в секунду), локоть вокруг руки и кисть (радианы в секунду) */
		private static final float FAST = 24, SWIVEL = 13, WRIST = 15;
		private final Vector3f at = new Vector3f(), atO = new Vector3f(), out = new Vector3f(), outO = new Vector3f();
		private float twist, twistO, flex, flexO, aside, asideO;
		/** Секунд с прошлого кадра. Больше секунды - всё разрешено */
		private float dt = 10;

		void next(float dt) {
			atO.set(at);
			outO.set(out);
			twistO = twist;
			flexO = flex;
			asideO = aside;
			this.dt = dt;
		}

		private float near(float now, float was) {
			return dt > 1 ? now : Math.max(was - WRIST * dt, Math.min(was + WRIST * dt, now));
		}

		private void reach(Vector3f target) {
			float far = target.distance(atO), most = FAST * dt;
			if (dt <= 1 && far > most) {
				target.set(new Vector3f(atO).lerp(target, most / far));
			}
			at.set(target);
		}

		/** Локоть обходит руку кругом, dir - от плеча к запястью */
		private void swivel(Vector3f elbow, Vector3f dir) {
			Vector3f was = across(outO, dir);
			if (dt <= 1 && was.lengthSquared() > .04f) {
				was.normalize();
				float angle = (float) Math.acos(Math.max(-1, Math.min(1, was.dot(elbow)))), most = SWIVEL * dt;
				if (angle > most) {
					elbow.set(was.rotateAxis(Math.copySign(most, was.cross(elbow, new Vector3f()).dot(dir)), dir.x, dir.y, dir.z));
				}
			}
			out.set(elbow);
		}
	}

	public final Matrix4f[] parts = new Matrix4f[PARTS.length];
	/** Тело гнётся: низ идёт за parts[body], верх за chest. Шея у плеч за chest, у черепа за parts[neck]. Доли - chestShare и neckShare. */
	public final Matrix4f chest = new Matrix4f();
	private final Vector3f hip = new Vector3f(), waist = new Vector3f();
	/** Рот и куда повёрнута голова: руки несут еду сюда */
	private static final Vector3f MOUTH = new Vector3f(0, 2.93f, .74f);
	public final Vector3f mouth = new Vector3f();
	/** Где шея держит голову, если её не вытягивать */
	public final Vector3f nape = new Vector3f();
	/** От затылка до зубов */
	public static final float TEETH = .44f * HEAD_SIZE;
	/** Где он держит голову человека, стоящего вплотную */
	public static final float HOLD_Y = 1.62f, HOLD_Z = 1.05f;

	/** Насколько голова сама держится выше взгляда */
	public static float nod(State s) {
		return .10f * clamp(s.speed - 1) + .10f * smooth(s.bend);
	}
	private final Quaternionf gaze = new Quaternionf();
	private final Quaternionf pelvis = new Quaternionf(), ribs = new Quaternionf();

	public Skeleton() {
		for (int i = 0; i < parts.length; i++) {
			parts[i] = new Matrix4f();
		}
	}

	/** Задняя сторона ствола: он стоит в 1.5 блока от середины дерева */
	private static final float BARK = 1;
	/** Голова чуть смещена к краю, чтобы спина не выглянула с другой стороны */
	private static final float HIDDEN = .19f;

	public interface Ground {
		float at(float x, float z);
	}

	public interface Contacts {
		void bind(Matrix4f root);
		void fit(Vector3f pivot, Vector3f offset, float radius);
	}

	private Contacts contacts;
	private final Vector3f probe = new Vector3f();

	public void pose(State s) {
		pose(s, null);
	}

	public void pose(State s, Contacts contacts) {
		this.contacts = contacts;
		float walk = Math.min(1.0F, s.speed);
		float run = clamp(s.speed - 1.0F);
		float bend = smooth(s.bend);
		float breath = s.breath;
		float hide = smooth(Math.abs(s.turn)) * (1.0F - bend);
		float side = Math.signum(s.turn);
		float lean = out(s.peek, -0.1F, 0.12F, 0.35F);
		float reach = out(s.peek, 0.19F, 0.47F, 0.95F) - headAhead(lean);
		float still = 0.19F - headAhead(-0.1F);
		Matrix4f root = new Matrix4f().translation(side * reach * hide, 0.0F, 0.0F).rotateY(side * hide * 1.4F);
		Matrix4f inverse = new Matrix4f(root).invert();
		if (s.hang > 0.0F) {
			float sway = s.hang * 0.05F * (float)Math.sin(s.time * 1.7F);
			root = new Matrix4f()
				.translation(0.0F, HUNG, 0.0F)
				.rotateX(sway)
				.rotateZ(sway * 0.6F)
				.translate(0.0F, -HUNG / 2, 0.0F)
				.rotateZ(smooth(s.hang) * (float) Math.PI)
				.translate(0.0F, -HUNG / 2, 0.0F)
				.mul(root);
		}
		if (contacts != null) contacts.bind(root);
		float turned = side * hide * 1.4F;
		Vector3f go = inverse.transformDirection(new Vector3f(s.moveX, 0.0F, s.moveZ));
		float low = smooth(s.bend * 2.0F - 1.0F);
		float crawl = low * s.crawl;
		float up = 1.0F - bend;
		float haul = s.climb * smooth((2.4F - s.gripY) / 1.6F);
		float bob = (1.0F - 0.85F * s.sneak)
			* ((float)Math.cos(s.phase * 2.0F) * -0.05F * (1.0F - run) - (float)Math.cos(s.phase * 2.0F - 2.2619468004663377) * 0.1F * run)
			* walk;
		float rest = s.weight * (1.0F - walk) * (1.0F - hide) * (1.0F - s.climb) * (1.0F - s.hold);
		this.hip
			.set(
				(float)Math.sin(s.phase - 0.3F) * -0.055F * walk + 0.062F * rest * up,
				lerp(key(s.bend, HIP.y - 0.02F - 0.25F * walk - 0.1F * run, 1.56F - 0.06F * walk, 1.43F - 0.04F * walk, 1.26F, 0.92F), 0.98F, crawl)
					+ bob * (1.0F - 0.8F * bend)
					- 0.018F * Math.abs(rest),
				lerp(key(s.bend, HIP.z - 0.1F * run, -0.21F, -0.3F, -0.39F, -0.48F), -0.62F, crawl)
			);
		float stoop = lerp(
			key(s.bend, 0.05F * walk + 0.4F * run + 0.006F * breath, 0.46F + 0.08F * run, 0.63F + 0.08F * run, 0.76F + 0.04F * run, 0.92F + 0.02F * breath),
			0.95F + 0.02F * breath,
			crawl
		);
		stoop += (s.surge + 0.15F * s.hunt * walk - 0.1F * s.hurt + 0.16F * smooth(s.rear) - 0.24F * smooth(s.flinch)) * (1.0F - low) * (1.0F - hide);
		stoop += s.slope * (s.slope > 0.0F ? 0.12F : 0.26F) * walk * (1.0F - crawl);
		// чучело: грудь провисла между плечами, вес на одной ноге, колени подломлены
		float sags = smooth(s.cross);
		this.hip.add(0.05F * sags + s.hipX, -0.13F * sags + s.hipY, 0.03F * sags + s.hipZ);
		stoop += 0.08F * sags + s.hunch;
		float curl = lerp(key(s.bend, -0.08F + 0.04F * walk + 0.16F * run + 0.008F * breath, 0.2F, 0.22F, 0.27F, 0.34F + 0.01F * breath), 0.3F, crawl);
		this.pelvis
			.identity()
			.rotateY((float)Math.cos(s.phase) * 0.15F * walk * (1.0F - low))
			.rotateZ((float)Math.sin(s.phase - 0.3F) * -0.055F * walk - 0.045F * rest - s.bank)
			.rotateX(-0.12F * s.climb + 0.55F * haul + 0.06F * s.hold * up + stoop * (1.0F - hide) + lean * hide);
		this.ribs
			.set(this.pelvis)
			.rotateY((float)Math.cos(s.phase - 0.25F) * -0.26F * walk * (1.0F - 0.5F * low) * (1.0F - 0.5F * s.hunt))
			.rotateZ((float)Math.sin(s.phase - 0.5F) * 0.07F * walk + 0.055F * rest + s.bank * 0.4F - 0.07F * sags)
			.rotateX(curl * (1.0F - hide) + 0.45F * haul + 0.08F * s.hold * up + 0.20F * sags + s.arch);
		float owl = clamp((Math.abs(s.yaw) - 1.5F) / 1.3F);
		float free = (1.0F - hide) * (1.0F - s.hold) * (1.0F - s.climb) * (1.0F - s.hang);
		float seat = 1.0F - bend;
		Quaternionf look = new Quaternionf().rotateY(-s.yaw - turned);
		Vector3f ahead = look.transform(new Vector3f(0.0F, 0.0F, 1.0F));
		Vector3f across = look.transform(new Vector3f(1.0F, 0.0F, 0.0F));
		this.ribs
			.premul(new Quaternionf().rotationAxis(s.tilt * 0.2F * free, ahead.x, ahead.y, ahead.z))
			.rotateY((s.twist - s.chest + 0.55F * Math.max(-1.0F, Math.min(1.0F, s.yaw * 1.8F)) * s.hurt) * free);
		this.drop(s, walk, run, low, crawl, hide, go, inverse, turned);
		this.set("body", this.hip, this.pelvis, HIP);
		this.waist.set(at2(this.hip, this.pelvis, SPINE, HIP));
		place(this.chest, this.waist, this.ribs, SPINE);
		this.chest.translate(0.0F, 2.78F, -0.04F).scale(1.0F + 0.04F * breath, 1.0F + 0.012F * breath, 1.0F + 0.085F * breath).translate(0.0F, -2.78F, 0.04F);
		Quaternionf cloth = new Quaternionf()
			.rotateX(lerp(lerp(0.02F + 0.1F * walk + 0.55F * run, 0.5F, bend), 0.78F, crawl) + 0.3F * haul + (float)Math.sin(s.phase * 2.0F) * 0.03F * walk);
		this.set("coat", at2(this.hip, this.pelvis, COAT, HIP), cloth, COAT);
		float tilt = s.tilt - side * hide * 0.16F * clamp(s.peek / 0.6F);
		float nod = s.pitch - 0.1F * run - 0.1F * bend - 0.25F * haul - 0.3F * owl;
		Quaternionf head = new Quaternionf(look).rotateX(nod).rotateZ(tilt * lerp(0.9F, 1.0F, hide));
		Vector3f throat = this.onChest(THROAT);
		Vector3f nape = this.onChest(new Vector3f(HEAD).lerp(SEAT, seat)).add(0.0F, (0.14F + 0.012F * breath) * (1.0F - hide) + 0.22F * owl, -0.02F).sub(throat);
		nape.rotate(
				new Quaternionf()
					.rotationAxis(tilt * 0.55F * (1.0F - 0.5F * hide), ahead.x, ahead.y, ahead.z)
					.rotateAxis(0.35F * Math.max(-0.6F, Math.min(0.9F, nod)) * seat * (1.0F - owl) * (1.0F - hide), across.x, across.y, across.z)
			)
			.add(throat);
		Vector3f stretch = head.transform(new Vector3f(0, 0, s.stretch + .26f * owl));
		nape.add(stretch);
		if (contacts != null) {
			// Втягивает шею вместе с челюстью, не меняя направления взгляда.
			contacts.fit(nape, head.transform(probe.set(0, .075f, .17f)), .395f);
			contacts.fit(nape, head.transform(probe.set(0, .37f, .19f)), .19f);
		}
		this.nape.set(nape).sub(stretch);
		this.mouth.set(onHead(nape, head, MOUTH));
		this.gaze.set(head);
		this.set("head", nape, head, HEAD);
		this.parts[index("head")].translate(HEAD).scale(0.87F).translate(-HEAD.x, -HEAD.y, -HEAD.z);
		Vector3f hinge = onHead(nape, head, JAW);
		this.set("jaw", hinge, new Quaternionf(head).rotateX(0.42F * s.jaw), JAW);
		this.parts[index("jaw")].translate(JAW).scale(0.87F).translate(-JAW.x, -JAW.y, -JAW.z);
		this.set("neck", nape, new Quaternionf(this.ribs).slerp(head, 0.6F), HEAD);

		for (int i = -1; i <= 1; i += 2) {
			String n = i < 0 ? "_l" : "_r";
			float phase = s.phase + (i < 0 ? 0.0F : (float) Math.PI);
			this.leg(i, n, s, low, crawl);
			this.arm(i, n, phase, s, walk, run, bend, low, crawl, breath, hide, side, inverse);
		}

		for (Matrix4f part : this.parts) {
			root.mul(part, part);
		}

		root.mul(this.chest, this.chest);
	}

	/** Плечо и запястье на стороне i (-1 или 1) в нынешней позе */
	public Vector3f shoulder(int i, Vector3f out) {
		return parts[i < 0 ? ARM_L : ARM_R].transformPosition(out.set(i * SHOULDER.x, SHOULDER.y, SHOULDER.z));
	}

	public Vector3f elbow(int i, Vector3f out) {
		return parts[i < 0 ? ARM_L : ARM_R].transformPosition(out.set(i * ELBOW.x, ELBOW.y, ELBOW.z));
	}

	public Vector3f knee(int i, Vector3f out) {
		return parts[i < 0 ? SHIN_L : SHIN_R].transformPosition(out.set(i * KNEE.x, KNEE.y, KNEE.z));
	}

	/** Середина ладони */
	public Vector3f palmOf(int i, Vector3f out) {
		return parts[i < 0 ? HAND_L : HAND_R].transformPosition(out.set(i * WRIST.x, WRIST.y, WRIST.z).fma(PALM, along(i)));
	}

	public Vector3f wrist(int i, Vector3f out) {
		return parts[i < 0 ? ARM_L + 1 : ARM_R + 1].transformPosition(out.set(i * WRIST.x, WRIST.y, WRIST.z));
	}

	/** Кисть в покое: куда смотрят пальцы и куда ладонь */
	static Vector3f along(int i) {
		return side(i, .50f, .75f, .10f).sub(side(i, WRIST)).normalize();
	}

	public static Vector3f palm(int i) {
		Vector3f along = along(i);
		return across(side(i, -.669f, 0, -.743f), along).normalize();
	}

	/** Доля груди в вершине тела на высоте y в покое */
	public static float chestShare(float y) {
		return smooth((y - 1.98f) / .74f);
	}

	/** Доля черепа в вершине шеи: у воротника она идёт за грудью */
	public static float neckShare(float z) {
		return smooth((z + .12f) / .40f);
	}

	/** Доля кисти в вершине её сетки: у манжеты кожа идёт за предплечьем, поэтому запястье гнётся плавно, а не ломается */
	public static float handShare(float y) {
		return 1 - smooth((y - 1.30f) / .26f);
	}

	/** Опорные осанки при сгибе 0, .35, .5, .7 и 1: стоит, подался вперёд, под 3 блока, низко крадётся, под 2 блока */
	private static float key(float bend, float stand, float lean, float stoop, float sneak, float squat) {
		return Gait.key(bend, stand, lean, stoop, sneak, squat);
	}

	/** За какими двумя частями идёт кожа части: ближней к телу и ею самой. -1 - грудь */
	private static final int[] NEAR = new int[PARTS.length];

	static {
		for (int i = 0; i < PARTS.length; i++) {
			String n = PARTS[i];
			NEAR[i] = n.equals("neck") ? -1 : n.startsWith("hand") ? i - 1 : n.startsWith("paw") || n.startsWith("boot") ? index("shin" + n.substring(n.length() - 2)) : i;
		}
	}

	/** Вершина части в нынешней позе. У суставов кожа идёт за обеими костями, поэтому они гнутся, а не ломаются. m - 8 чисел на вершину, from - её начало */
	public void skin(int part, float[] m, int from, Vector3f at, Vector3f normal) {
		float x = m[from], y = m[from + 1], z = m[from + 2], nx = m[from + 5], ny = m[from + 6], nz = m[from + 7];
		if (part != BODY && NEAR[part] == part) {
			parts[part].transformPosition(x, y, z, at);
			parts[part].transformDirection(nx, ny, nz, normal).normalize();
			return;
		}
		Matrix4f near = part == BODY ? parts[BODY] : NEAR[part] < 0 ? chest : parts[NEAR[part]], far = part == BODY ? chest : parts[part];
		float share = part == BODY ? chestShare(y) : NEAR[part] < 0 ? neckShare(z) : part == HAND_L || part == HAND_R ? handShare(y) : footShare(y);
		near.transformPosition(x, y, z, at).lerp(far.transformPosition(x, y, z, other), share);
		near.transformDirection(nx, ny, nz, normal).lerp(far.transformDirection(nx, ny, nz, other), share).normalize();
	}

	private final Vector3f other = new Vector3f();

	private Vector3f onChest(Vector3f rest) {
		return at2(waist, ribs, rest, SPINE);
	}

	private Vector3f onRibs(Vector3f way) {
		return ribs.transform(way);
	}

	/** Насколько шея впереди таза при таком наклоне спины */
	private static float headAhead(float lean) {
		return (SEAT.z - HIP.z) * (float) Math.cos(lean) + (SEAT.y - HIP.y) * (float) Math.sin(lean);
	}

	/** Три опорных положения головы: спрятана, один глаз, всё лицо */
	private static float out(float peek, float hidden, float eye, float face) {
		return peek < .6f ? lerp(hidden, eye, smooth(peek / .6f)) : lerp(eye, face, smooth((peek - .6f) / .4f));
	}

	/** Удар: быстрый подвод, контакт на TAP_HIT, медленный отвод. t в секундах от начала */
	public static float tap(float t) {
		if (t <= 0 || t >= .28f) {
			return 0;
		}
		return t < TAP_HIT ? (t / TAP_HIT) * (t / TAP_HIT) : 1 - smooth((t - TAP_HIT) / (.28f - TAP_HIT));
	}

	/** Длина шага: крадётся короткими шагами, на бегу несётся прыжками. Стопа отходит назад ровно на столько же, поэтому не скользит. */
	public static float stride(float speed, float bend) {
		return Gait.stride(speed, bend);
	}

	/** Высота глаз над землёй при таком сгибе */
	public static float eyeHeight(float bend) {
		return key(bend, 3.48f, 2.80f, 2.46f, 2.06f, 1.44f);
	}

	/** Какую часть цикла нога стоит: на ходу обе на земле дольше половины, на бегу есть полёт */
	private static final float DUTY_WALK = Gait.DUTY_WALK, DUTY_RUN = Gait.DUTY_RUN;

	/**
	 * Стопа стоит на земле, пока тело проезжает над ней, потом переносится вперёд. Пока стоит, она уходит назад ровно с той
	 * скоростью, с какой идёт тело, поэтому не скользит. stride - длина шага, duty - доля опоры.
	 */
	private static Vector3f step(float phase, float stride, float duty, float lift) {
		float p = (float) (phase / Math.PI) % 2;
		if (p < 0) {
			p += 2;
		}
		float stand = 2 * duty, far = stride * duty;
		if (p < stand) {
			return new Vector3f(0, 0, far - stride * p);
		}
		// сначала пятка подбирается вверх, потом голень выбрасывается вперёд
		float u = (p - stand) / (2 - stand);
		return new Vector3f(0, lift * (float) Math.sin(Math.PI * Math.pow(u, .72)), far * (2 * smooth((float) Math.pow(u, 1.12)) - 1));
	}

	/** Туда, куда смотрит, на столько блоков */
	private static Vector3f look(State s, float far) {
		return new Vector3f(0, 0, far).rotateX(s.pitch).rotateY(-s.yaw);
	}

	/** Щиколотка, середина подошвы под ней, подушечка пальцев и пятка в покое: ступня гнётся в щиколотке, а не торчит из голени */
	private static final Vector3f ANKLE = new Vector3f(.214f, .12f, -.005f), SOLE = new Vector3f(.225f, 0, .04f), BALL = new Vector3f(.25f, 0, .27f), HEEL = new Vector3f(.21f, 0, -.10f);
	private static final Vector3f JOINT = new Vector3f(.085f, 1.86f, -.03f), KNEE = new Vector3f(.165f, 1.18f, .04f);
	private static final float LEG = JOINT.distance(KNEE) + KNEE.distance(ANKLE);
	private final Vector3f[] ankles = {new Vector3f(), new Vector3f()};
	private final Quaternionf[] soles = {new Quaternionf(), new Quaternionf()};

	private static Vector3f side(int i, Vector3f v) {
		return new Vector3f(i * v.x, v.y, v.z);
	}

	/** Доля ступни в вершине лапы или ботинка: голенище идёт за голенью */
	public static float footShare(float y) {
		return 1 - smooth((y - .11f) / .22f);
	}

	/** Куда встанут ступни. Если нога до своего места не достаёт, таз опускается, а не едет ступня */
	private void drop(State s, float walk, float run, float low, float crawl, float hide, Vector3f go, Matrix4f inverse, float turned) {
		float side = Math.signum(s.turn), lean = out(s.peek, -.10f, .12f, .35f);
		float shift = (out(s.peek, HIDDEN, .47f, .95f) - headAhead(lean) - (HIDDEN - headAhead(-.10f))) * hide, down = 0;
		for (int i = -1; i <= 1; i += 2) {
			int k = i < 0 ? 0 : 1;
			sole(i, s.phase + (i < 0 ? 0 : (float) Math.PI), s, walk, run, low, crawl, go, shift, inverse, turned, ankles[k], soles[k]);
			if (s.climb > 0 || s.hang > 0) {
				continue;
			}
			Vector3f root = at2(hip, pelvis, side(i, JOINT), HIP);
			float flat = (float) Math.hypot(root.x - ankles[k].x, root.z - ankles[k].z), most = LEG * .985f;
			float reach = (float) Math.sqrt(Math.max(.2f, most * most - flat * flat));
			// мягкий предел: колено не щёлкает, когда нога почти выпрямилась
			float need = root.y - ankles[k].y - reach, soft = (need + (float) Math.sqrt(need * need + .0036f)) / 2 * (1 - s.feet[k].air * s.plant);
			down = (float) Math.cbrt(down * down * down + soft * soft * soft);
		}
		hip.y -= Math.min(.5f, down);
	}

	private void sole(int i, float phase, State s, float walk, float run, float low, float crawl, Vector3f go, float shift, Matrix4f inverse, float round, Vector3f ankle, Quaternionf turned) {
		// левая чуть выше правой: походка живая, а не заводная
		float lift = (.24f * walk + .46f * run * (1 - .6f * low)) * (1 - .10f * i);
		Vector3f swing = step(phase, stride(s.speed, s.bend) * clamp(s.speed * 5), lerp(DUTY_WALK, DUTY_RUN, run), lift);
		// встаёт с четверенек: ступня ждёт сзади, пока не придёт её черёд шагнуть, а не подползает
		float back = lerp(crawl, crawl > 0 ? 1 : 0, s.plant);
		Vector3f foot = new Vector3f(go.x * swing.z * .45f, swing.y + .14f * back, go.z * swing.z - shift);
		foot.add(i * lerp(Math.abs(Gait.side(i, s.bend, walk * Math.abs(go.z))), .40f, back), 0, lerp(Gait.ahead(i, s.bend, walk), -.62f, back));
		// встаёт из позы на свои ступни по очереди, левой и правой, приподнимая каждую: обе разом поехали бы по земле
		// Когда он прячется боком, носки тоже разворачиваются за ствол.
		float pitch = 0, yaw = -round * .45f, turn = clamp(s.plant * (1 - crawl) * (1 - s.climb) * (1 - s.hang) * 1.6f - (i < 0 ? 0 : .6f)), plant = smooth((turn - .1f) / .75f);
		if (s.ground != null && s.climb <= 0) {
			// нога заранее поднимается к месту, куда встанет, и стоит на своей ступеньке
			float ahead = walk * (swing.y > .01f ? .45f : .08f) * Math.max(0, go.z), sum = 0;
			for (int k = 0; k < 4; k++) {
				sum += s.ground.at(foot.x, foot.z - .10f + ahead * k / 3f);
			}
			foot.y += Math.max(-.95f, Math.min(1.1f, sum / 4)) * (1 - crawl);
		}
		if (turn > 0) {
			Gait.Spot spot = s.feet[i < 0 ? 0 : 1];
			Vector3f stands = inverse.transformPosition(new Vector3f(spot.x, spot.y, spot.z));
			float up = Math.min(1, foot.distance(stands) * 3) * .16f * (float) Math.sin(Math.PI * turn);
			foot.lerp(stands, plant).add(0, up, 0);
			pitch = spot.pitch * plant;
			yaw = (spot.yaw - round) * plant;
		}
		if (s.climb > 0) {
			// пока края нет, носки упираются в стену; повис - ноги тянутся следом; потом колено ложится на край
			Vector3f wall = new Vector3f(i * .30f, .42f + .30f * (float) Math.sin(phase), s.gripZ - .12f);
			Vector3f hang = new Vector3f(i * .17f, .12f + .10f * i, -.06f - .10f * i);
			Vector3f on = new Vector3f(i * .27f, s.gripY + .02f, s.gripZ + .22f);
			Vector3f to = wall.lerp(hang, smooth((5.7f - s.gripY) / .5f));
			to.lerp(on, i < 0 ? smooth((1.75f - s.gripY) / .75f) : smooth((.55f - s.gripY) / .5f));
			foot.lerp(to, s.climb);
			pitch = lerp(pitch, .35f, s.climb);
		}
		// носок держит, пятка отрывается; или наоборот, на землю ложится сперва пятка
		Vector3f pivot = side(i, pitch < 0 ? BALL : HEEL), flat = new Vector3f(pivot).sub(side(i, SOLE)).rotateY(yaw).add(foot);
		turned.identity().rotateY(yaw).rotateX(-pitch);
		ankle.set(turned.transform(side(i, ANKLE).sub(pivot))).add(flat);
	}

	private void leg(int i, String n, State s, float low, float crawl) {
		int k = i < 0 ? 0 : 1;
		Vector3f root0 = side(i, JOINT), knee0 = side(i, KNEE), ankle0 = side(i, ANKLE), root = at2(hip, pelvis, root0, HIP);
		// колени вперёд: разведённые в стороны делали из него лягушку
		if (contacts != null) contacts.fit(ankles[k], probe.zero(), .10f);
		Vector3f way = new Vector3f(ankles[k]).sub(root);
		float far = way.length(), air = s.feet[k].air * s.plant;
		// в воздухе нога не тянется дальше себя и не складывается вдвое
		way.normalize();
		float over = ankles[k].y;
		ankles[k].add(new Vector3f(way).mul((Math.min(LEG * .975f, far + Math.max(0, .92f - far) * .75f) - far) * air));
		ankles[k].y = Math.max(ankles[k].y, Math.min(over, ANKLE.y));      // в глубоком приседе она вытягивалась сквозь землю
		Vector3f pole = new Vector3f(0, way.z, -way.y).normalize().add(i * key(s.bend, .12f, .14f, .17f, .22f, .30f), 0, 0);      // колено поворачивается вместе с бедром
		pole.lerp(new Vector3f(i * .85f, .25f * low, 1), crawl);
		if (s.plant > 0) {
			pole.rotateY(limit(s.feet[k].yaw, 1.4f, 1.4f) * .55f * s.plant * (1 - crawl));      // колено смотрит туда же, куда носок
		}
		if (s.climb > 0) {
			pole.lerp(new Vector3f(i * .55f, .15f, 1), s.climb);
		}
		Quaternionf up = new Quaternionf(), shin = new Quaternionf();
		Vector3f knee = new Vector3f(), end = new Vector3f();
		bones(root, ankles[k], pole, root0, knee0, ankle0, new Vector3f(0, 0, 1), up, shin, knee, end, null);
		set("leg" + n, root, up, root0);
		set("shin" + n, knee, shin, knee0);
		// на четвереньках, на стене и в воздухе ступня просто продолжает голень
		Quaternionf foot = new Quaternionf(soles[k]).slerp(shin, Math.max(crawl, Math.max(s.climb * .8f, smooth(s.hang))));
		// ботинок и лапа - одно и то же место, рисуется что-то одно
		set("boot" + n, end, foot, ankle0);
		set("paw" + n, end, foot, ankle0);
	}

	private void arm(
		int i,
		String n,
		float phase,
		Skeleton.State s,
		float walk,
		float run,
		float bend,
		float low,
		float crawl,
		float breath,
		float hide,
		float side,
		Matrix4f inverse
	) {
		float room = i < 0 ? s.left : s.right;
		float narrow = s.climb > 0.0F ? 0.0F : clamp((1.1F - room) / 0.5F);
		Vector3f root = this.onChest(side(i, SHOULDER.x, SHOULDER.y, SHOULDER.z)).add(-i * 0.13F * narrow, 0.022F * breath, 0.0F);
		root.add(this.onRibs(new Vector3f(-i * 0.09F, -0.08F, 0.0F)).mul(Math.max(s.climb, smooth(s.hang))));
		int k0 = i < 0 ? 0 : 1;
		float calm = 1.0F - 0.72F * s.hunt;
		float swing = s.swing[k0] * (1.0F - 0.8F * hide) * calm;
		float late = s.late[k0] * calm;
		float drag = s.drag[k0] * calm;
		float tuck = 1.0F - hide;
		float still = 1.0F - walk;
		float drift = (float)Math.sin(s.time * 0.83F + i * 1.3F) * still * (1.0F - 0.75F * bend);
		float lifted = i < 0 ? still * (1.0F - smooth((s.bend - 0.35F) / 0.35F)) : 0.0F;
		float upper = lerp(
				key(s.bend, 0.02F, -0.34F, -0.54F, -0.76F, -1.02F) + key(s.bend, 0.2F, 0.2F, 0.19F, 0.17F, 0.14F) * 1.25F * swing,
				-0.22F + 0.62F * swing,
				run * (1.0F - low)
			)
			- 0.16F * lifted
			+ 0.018F * drift;
		float elbow = lerp(
				key(s.bend, 0.26F, 0.84F, 1.19F, 1.64F, 2.16F) + key(s.bend, 0.15F, 0.15F, 0.14F, 0.12F, 0.1F) * late, 1.02F + 0.32F * late, run * (1.0F - low)
			)
			+ 0.48F * lifted
			+ 0.03F * drift
			+ 0.02F * breath;
		float hang = lerp(key(s.bend, 0.06F, -0.25F, -0.3F, -0.35F, -0.28F) - 0.26F * drag, 0.1F - 0.2F * drag, run) - 0.3F * lifted + 0.05F * drift;
		float fore = upper + elbow;
		float palm = fore + hang;
		float spread = i * (key(s.bend, 0.13F, 0.12F, 0.1F, 0.07F, 0.03F) + 0.03F * walk - 0.08F * run - 0.1F * lifted);
		Vector3f wrist = new Vector3f(root)
			.add(spread, -0.7F * (float)Math.cos(upper) - 1.05F * (float)Math.cos(fore), 0.7F * (float)Math.sin(upper) + 1.05F * (float)Math.sin(fore));
		Vector3f to = new Vector3f(-i * (0.05F + 0.1F * lifted), -((float)Math.cos(palm)), (float)Math.sin(palm)).normalize();
		Vector3f pole = new Vector3f(i * key(s.bend, 0.22F, 0.38F, 0.45F, 0.52F, 0.6F), 0.1F, -1.0F);
		Vector3f face = new Vector3f(-i * 0.5F, -0.85F, 0.0F);
		float roll = 0.0F;
		float touch = 0.0F;
		float far = 0.76F;
		if (s.sneak > 0.0F) {
			float k = 0.55F * s.sneak * (1.0F - bend) * tuck;
			wrist.lerp(new Vector3f(root).add(-i * 0.06F, -1.02F, 0.74F), k);
			to.lerp(new Vector3f(-i * 0.22F, -0.72F, 0.68F), k);
		}

		if (s.hurt > 0.0F) {
			float k = smooth(s.hurt) * tuck * smooth((i * s.yaw - 0.1F) / 1.25F);
			Vector3f ahead = look(s, 1.0F).setComponent(1, 0.0F).normalize();
			Vector3f across = new Vector3f(0.0F, 1.0F, 0.0F).cross(ahead).mul(i);
			bring(root, wrist, new Vector3f(this.nape).fma(0.62F, ahead).fma(0.2F, across).add(0.0F, 0.16F, 0.0F), k);
			point(to, new Vector3f(across).mul(0.62F).fma(-0.28F, ahead).add(0.0F, -0.55F, 0.0F), k);
			point(pole, new Vector3f(across).mul(-0.9F).fma(0.55F, ahead).add(0.0F, -0.25F, 0.0F), k);
			point(face, new Vector3f(ahead).negate(), k);
			roll = Math.max(roll, 0.0F);
		}

		if (s.rear > 0.0F) {
			float k = smooth(s.rear) * tuck;
			float shiver = 0.025F * (float)Math.sin(s.time * 27.0F + i * 2) * k;
			bring(root, wrist, new Vector3f(root).add(i * 0.66F, 0.16F + 0.12F * i + shiver, 0.92F), k);
			point(to, new Vector3f(-i * 0.34F, -0.62F, 0.72F), k);
			point(pole, new Vector3f(i * 0.8F, 1.0F, -0.25F), k);
			point(face, new Vector3f(-i * 0.2F, -0.7F, -0.6F), k);
			roll = Math.max(roll, k);
		}

		if (s.flinch > 0.0F) {
			float k = smooth(s.flinch) * tuck;
			Vector3f ahead = look(s, 1.0F).setComponent(1, 0.0F).normalize();
			Vector3f across = new Vector3f(0.0F, 1.0F, 0.0F).cross(ahead).mul(i);
			bring(root, wrist, new Vector3f(this.nape).fma(0.66F + 0.1F * i, ahead).fma(0.13F, across).add(0.0F, 0.02F + 0.07F * i, 0.0F), k);
			point(to, new Vector3f(across).mul(-0.75F).fma(0.1F, ahead).add(0.0F, 0.8F, 0.0F), k);
			point(pole, new Vector3f(across).mul(0.75F).fma(0.25F, ahead).add(0.0F, -0.9F, 0.0F), k);
			point(face, new Vector3f(ahead), k);
			roll = Math.max(roll, k);
		}

		if (s.study > 0.0F && i > 0) {
			float k = smooth(s.study);
			float slow = (float)Math.sin(s.time * 1.1F);
			Vector3f aim = new Vector3f(-0.1F, -0.3F, 0.95F).normalize();
			Vector3f tip = new Vector3f(0.16F * slow * Math.abs(slow), s.workY + 0.05F + 0.06F * (float)Math.sin(s.time * 0.7F), Math.min(1.5F, s.wall));
			bring(root, wrist, tip.sub(new Vector3f(aim).mul(0.76F)), k);
			point(to, aim, k);
			point(pole, new Vector3f(0.6F, -0.8F, -0.35F), k);
			point(face, new Vector3f(0.0F, -1.0F, 0.1F), k);
			roll = Math.max(roll, k);
			touch = Math.max(touch, k);
		} else if (s.study > 0.0F) {
			float k = smooth(s.study) * smooth(s.bend * 2.0F);
			bring(root, wrist, new Vector3f(-0.26F, 1.02F, 0.42F), k);
			point(to, new Vector3f(0.1F, -0.55F, 0.8F), k);
		}

		if (s.work > 0.0F) {
			float k = smooth(s.work);
			float beat = s.time * 5.2F + i * 1.7F;
			float tug = (float)Math.max(0.0, Math.sin(beat)) * (0.5F + 0.5F * (float)Math.sin(s.time * 1.9F + i));
			Vector3f aim = new Vector3f(-i * 0.34F, 0.06F - 0.3F * tug, 0.92F).normalize();
			Vector3f grip = new Vector3f(
				i * (0.2F + 0.05F * (float)Math.sin(beat * 0.7F)), s.workY + 0.07F * i + 0.1F * tug, Math.min(1.25F, s.wall - 0.05F) - 0.16F * tug
			);
			bring(root, wrist, grip.sub(new Vector3f(aim).mul(0.22F)), k);
			point(to, aim, k);
			point(pole, new Vector3f(i * 0.85F, -0.55F, -0.3F), k);
			point(face, new Vector3f(-i, -0.35F, 0.1F), k);
			roll = Math.max(roll, k);
			touch = Math.max(touch, k);
			far = 0.22F;
		}

		if (tuck < 1.0F) {
			bring(root, wrist, new Vector3f(root).add(i * 0.1F, -1.7F, 0.1F), hide);
			point(to, new Vector3f(0.0F, -1.0F, 0.16F), hide);
			point(pole, new Vector3f(i * 0.3F, 0.0F, -1.0F), hide);
		}

		if (s.reach > 0.0F) {
			float r = smooth(clamp(s.reach * 1.5F - (i < 0 ? 0.0F : 0.5F)));
			bring(root, wrist, new Vector3f(root).add(-i * (0.1F + 0.1F * swing), lerp(-0.42F, -0.12F, low) + 0.24F * swing, 1.1F + 0.44F * swing), r);
			point(to, new Vector3f(-i * 0.1F, 0.08F - 0.38F * drag, 1.0F), r);
			point(pole, new Vector3f(i * 0.8F, -0.45F, -0.2F), r);
			point(face, new Vector3f(-i * 0.25F, -1.0F, 0.1F), r);
			roll = r;
		}

		if (crawl > 0.0F) {
			Vector3f paw = step(phase + (float) Math.PI, stride(s.speed, s.bend) * clamp(s.speed * 5.0F), 0.55F, 0.2F * walk);
			paw.add(i * .48f, .205f, root.z + .3f);
			bring(root, wrist, paw, crawl);
			point(to, new Vector3f(i * 0.1F, -0.12F, 1.0F), crawl);
			point(pole, new Vector3f(i * 1.0F, 0.35F, -0.45F), crawl);
			point(face, new Vector3f(0.0F, -1.0F, 0.0F), crawl);
			roll = Math.max(roll, crawl);
		}

		if (hide > 0.0F && i * side < 0.0F) {
			float g = smooth(s.grip / 0.5F);
			float curl = smooth((s.grip - 0.5F) / 0.5F);
			Vector3f palmAt = new Vector3f(0, 2.3f, .76f)
				.lerp(new Vector3f(side * 0.66F, 2.5F, 0.87F), g)
				.add(0.0F, 0.0F, 0.15F * curl - 0.6F * s.grip * (1.0F - s.grip));
			Vector3f palmTo = new Vector3f(side * .55f, .9f, -.12f).lerp(new Vector3f(side * 0.1F, 0.72F, 0.68F), curl);
			Vector3f palmFace = new Vector3f(0.0F, 0.0F, 1.0F).lerp(new Vector3f(-side, 0.0F, 0.25F), curl);
			palmTo.normalize();
			bring(root, wrist, inverse.transformPosition(palmAt.sub(new Vector3f(palmTo).mul(0.22F))), hide);
			point(to, inverse.transformDirection(palmTo), hide);
			point(pole, inverse.transformDirection(new Vector3f(side * 0.15F, -1.0F, -0.45F)), hide);
			point(face, inverse.transformDirection(palmFace), hide);
			roll = Math.max(roll, hide);
			touch = hide;
			far = 0.22F;
		}

		if (i < 0 && s.knock > 0.0F) {
			float k = smooth(s.knock);
			Vector3f aim = new Vector3f(0.04F, 0.2F, 0.95F).normalize();
			float wall = s.pane, close = clamp((1.45F - wall) / 0.55F);
			aim.add(0.0F, 0.75F * close, -0.55F * close).normalize();      // до двери меньше руки: пальцы вверх, локоть остаётся впереди плеча
			Vector3f tip = new Vector3f(-0.2F, s.knockY + 0.55F * close, wall - 0.035F - 0.25F * (1.0F - s.tap));
			if (s.lens != null) {
				aim.set(0.14F, -0.12F, 1.0F).normalize();
				tip.set(s.lens).add(-0.045F, 0.045F, -0.24F + 0.15F * s.tap);
			}

			bring(root, wrist, tip.sub(new Vector3f(aim).mul(0.76F)), k);
			point(to, aim, k);
			point(pole, new Vector3f(-0.45F, -1.0F, -0.35F), k);
			point(face, new Vector3f(0.25F, -1.0F, 0.0F), k);
			roll = Math.max(roll, k);
			touch = Math.max(touch, k);
		}

		if (s.cross > 0.0F) {
			// подвешен за локти на перекладине, которой нет: плечи задраны, предплечья болтаются вниз. Прямые руки в стороны читались сломанной Т-позой
			float k = smooth(s.cross), high = i < 0 ? 1.0F : 0.0F;
			float wind = (float)Math.sin(s.time * 1.15F + i * 0.9F) * 0.035F, gust = (float)Math.sin(s.time * 0.7F + i * 2.1F) * 0.05F;
			root.add(this.onRibs(new Vector3f(-i * 0.13F, -0.07F + 0.03F * high, 0.0F)).mul(k));
			bring(root, wrist, new Vector3f(root).add(i * (0.66F + 0.22F * high) + wind, -1.06F + 0.24F * high, 0.14F - 0.12F * high + gust), k);
			point(to, new Vector3f(-i * 0.10F + wind * 2.0F, -1.0F, 0.22F + gust * 1.5F), k);
			point(pole, new Vector3f(i, 0.55F, -0.25F), k);
			point(face, new Vector3f(-i * 0.45F, 0.0F, -1.0F), k);
			roll = lerp(roll, 1.0F, k);
		}

		if (i > 0 && s.lean > 0.0F) {
			float k = smooth(s.lean);
			Vector3f up = new Vector3f(-0.16F, 1.0F, 0.1F).normalize();
			bring(root, wrist, new Vector3f(0.44F, s.sill + 0.05F, s.pane - 0.05F).sub(new Vector3f(up).mul(0.22F)), k);
			point(to, up, k);
			point(pole, new Vector3f(0.75F, -0.65F, -0.35F), k);
			point(face, new Vector3f(0.0F, 0.0F, 1.0F), k);
			roll = Math.max(roll, k);
			touch = Math.max(touch, k);
			far = 0.22F;
		}

		if (s.climb > 0.0F) {
			float k = smooth(s.climb);
			float edge = smooth((6.0F - s.gripY) / 1.2F);
			bring(root, wrist, new Vector3f(i * 0.4F, lerp(3.55F + 0.5F * (float)Math.sin(phase), s.gripY + 0.09F, edge), s.gripZ - lerp(0.1F, 0.04F, edge)), k);
			point(to, new Vector3f(0.0F, 1.0F, 0.06F).lerp(new Vector3f(-i * 0.08F, -0.02F, 1.0F), edge), k);
			point(pole, new Vector3f(i, lerp(-0.3F, 0.15F, edge), -0.5F), k);
			point(face, new Vector3f(0.0F, 0.0F, 1.0F).lerp(new Vector3f(0.0F, -1.0F, 0.0F), edge), k);
			roll = Math.max(roll, k);
		}

		if (s.hang > 0.0F) {
			float k = smooth(s.hang);
			float loose = 0.07F * (float)Math.sin(s.time * 1.7F - 0.7F + i * 0.4F);
			Vector3f dangling = new Vector3f(root).add(i * .06f, 1.12f - .1f * (1 - i), .22f + loose);
			float tuckHand = 0;
			if (contacts != null) {
				float y = dangling.y;
				contacts.fit(dangling, probe.set(0, HAND, 0), .08f);
				tuckHand = smooth((y - dangling.y) / .85f);
				dangling.lerp(new Vector3f(root).add(i * .24f, .12f, .68f + loose), tuckHand);
			}
			bring(root, wrist, dangling, k);
			point(to, new Vector3f(-i * .06f, 1 - tuckHand, .12f + loose + tuckHand), k);
			point(pole, new Vector3f(i, 0.0F, -0.6F), k);
			point(face, new Vector3f(-i, 0.0F, 0.3F), k);
		}

		float grasp = s.hold * (i < 0 ? s.graspL : s.graspR);
		if (grasp > 0.0F) {
			float shiver = 0.02F * (float)Math.sin(s.time * 31.0F + i);
			bring(root, wrist, new Vector3f(s.holdX + i * (0.4F + shiver), s.holdY, s.holdZ), grasp);
			point(to, new Vector3f(-i * 0.16F, 0.14F, 0.9F), grasp);
			point(pole, new Vector3f(i, -0.5F, -0.3F), grasp);
			point(face, new Vector3f(-i, 0.0F, 0.1F), grasp);
			roll = Math.max(roll, grasp);
		}

		Grip held = s.grips[k0];
		if (held.k > 0.0F) {
			root.add(this.onRibs(new Vector3f(-i * 0.05F, 0.0F, held.far)).mul(held.k));
			bring(root, wrist, new Vector3f(held.palm).fma(-PALM, held.along), held.k);
			point(to, held.along, held.k);
			point(pole, held.pole, held.k);
			point(face, held.face, held.k);
			roll = lerp(roll, 1.0F, held.k);
			touch = lerp(touch, 1.0F, held.k);
			far = PALM;
		}

		if (narrow > 0.0F) {
			point(pole, new Vector3f(0.0F, -0.8F, -0.6F), narrow);
			if (i * wrist.x > room - 0.16F) {
				wrist.x = lerp(i * Math.max(0.05F, room - 0.16F), wrist.x, held.k);      // камера не в стене, значит, и рука на ней тоже
			}
		}

		this.hand(i, n, root, wrist, pole, to.normalize(), face.normalize(), smooth(roll), touch, far, s);
	}

	/**
	 * Рука до цели и кисть. Запястье гнётся только как живое: сгиб, разгиб и увод вбок ограничены, остальное добирает поворот предплечья.
	 * Если кисть так не повернуть, переезжает запястье, а не ломается сустав.
	 */
	private void hand(int i, String n, Vector3f root, Vector3f wrist, Vector3f pole, Vector3f to, Vector3f face, float roll, float touch, float far, State s) {
		Vector3f root0 = side(i, SHOULDER.x, SHOULDER.y, SHOULDER.z), elbow0 = side(i, ELBOW), wrist0 = side(i, WRIST);
		Vector3f along0 = along(i), palm0 = palm(i);
		Vector3f across0 = new Vector3f(along0).cross(palm0);
		Vector3f goal = new Vector3f(to).mul(far).add(wrist), target = new Vector3f(wrist), elbow = new Vector3f(), end = new Vector3f();
		Quaternionf upper = new Quaternionf(), lower = new Quaternionf(), tip = new Quaternionf();
		Arm arm = s.arms[i < 0 ? 0 : 1];
		arm.reach(target);
		for (int pass = 0; ; pass++) {
			bones(root, target, pole, root0, elbow0, wrist0, new Vector3f(0, 0, -1), upper, lower, elbow, end, arm);
			Vector3f fore = new Vector3f(end).sub(elbow).normalize();
			// сначала предплечье поворачивает ладонь
			Vector3f palm = lower.transform(new Vector3f(palm0));
			palm.sub(new Vector3f(fore).mul(palm.dot(fore))).normalize();
			Vector3f want = new Vector3f(face).sub(new Vector3f(fore).mul(face.dot(fore)));
			float twist = 0;
			float sure = smooth(want.length() / .4f);       // ладонь велено повернуть вдоль предплечья: некуда, и поворот плавно отпускает
			if (sure > 0) {
				want.normalize();
				twist = (float) Math.atan2(new Vector3f(palm).cross(want).dot(fore), palm.dot(want));
				twist = limit(twist, TWIST, TWIST) * roll * sure;
			}
			twist = arm.twist = arm.near(twist, arm.twistO);
			Quaternionf turned = new Quaternionf().rotationAxis(twist, fore.x, fore.y, fore.z).mul(lower);
			// потом сгибается запястье
			Vector3f local = new Quaternionf(turned).conjugate().transform(new Vector3f(to));
			float flex = (float) Math.atan2(local.dot(palm0), local.dot(along0));
			float aside = (float) Math.asin(Math.max(-1, Math.min(1, local.dot(across0))));
			flex = arm.flex = arm.near(limit(flex, BACK, FLEX), arm.flexO);
			aside = arm.aside = arm.near(Math.max(-ASIDE, Math.min(ASIDE, aside)), arm.asideO);
			Vector3f along = new Vector3f(along0).mul((float) Math.cos(flex)).add(new Vector3f(palm0).mul((float) Math.sin(flex)))
					.mul((float) Math.cos(aside)).add(new Vector3f(across0).mul((float) Math.sin(aside)));
			tip.set(turned).mul(new Quaternionf().rotationTo(along0, along));
			Vector3f points = tip.transform(new Vector3f(along0));
			lower.set(new Quaternionf().rotationAxis(twist * .5f, fore.x, fore.y, fore.z).mul(lower));
			if (pass == 5) {
				break;
			}
			// запястье уступает кисти, но недалеко: у самой двери поправка разгоняла сама себя и выворачивала руку в сторону
			Vector3f give = new Vector3f(goal).fma(-far, points).sub(wrist);
			float length = give.length();
			target.set(wrist).fma(touch * Math.min(1, GIVE / Math.max(GIVE, length)), give);
			// рука не заходит ни в пол, ни в стену перед ним
			target.y = Math.max(target.y, Math.max(.12f, .08f - points.y * .76f));
			if (s.climb == 0) {
				target.z = Math.min(target.z, s.wall + .01f - Math.max(.14f, points.z * HAND));
			}
			arm.reach(target);
			if (contacts != null) {
				// Решаем обе кости заново с учётом длины пальцев, даже во время переворота.
				// Кончики ногтей в intruder.obj смещены к большому пальцу относительно оси ладони.
				// Пока поднимает руку к подоконнику, тыльная сторона кисти может задеть раму.
				if (i > 0 && s.lean > 0) {
					float nail = tip.transform(probe.set(-.20f, -.83f, -.105f)).z;
					float thumb = tip.transform(probe.set(-.14f, -.81f, -.185f)).z;
					float edge = Math.max(Math.max(nail, thumb) + .05f, points.z * PALM + .145f);
					target.z = Math.min(target.z, s.pane - edge);
				}
				contacts.fit(target, probe.set(points).mul(HAND), .048f);
				contacts.fit(target, tip.transform(probe.set(-i * .20f, -.83f, -.105f)), .027f);
				contacts.fit(target, tip.transform(probe.set(-i * .14f, -.81f, -.185f)), .025f);
				contacts.fit(target, tip.transform(probe.set(-i * .055f, -.73f, .02f)), .025f);
				contacts.fit(target, probe.set(points).mul(PALM), .125f);
				contacts.fit(target, probe.zero(), .105f);
				arm.at.set(target);
			}
		}
		set("arm" + n, root, upper, root0);
		set("forearm" + n, elbow, lower, elbow0);
		set("hand" + n, end, tip, wrist0);
	}

	/** Предел сустава. Просят почти пол-оборота - к нулю: иначе через ±180° кисть перекидывало бы от предела к пределу за один кадр */
	private static float limit(float angle, float back, float most) {
		float far = Math.abs(angle);
		return Math.max(-back, Math.min(most, angle)) * (1 - smooth((far - 1.9f) / 1.2f));
	}

	/** Две кости до цели: сустав сгибается в сторону pole */
	private void limb(String upper, String lower, Vector3f root, Vector3f target, Vector3f pole, Vector3f root0, Vector3f mid0, Vector3f end0, Vector3f pole0) {
		Quaternionf up = new Quaternionf(), low = new Quaternionf();
		Vector3f mid = new Vector3f(), end = new Vector3f();
		bones(root, target, pole, root0, mid0, end0, pole0, up, low, mid, end, null);
		set(upper, root, up, root0);
		set(lower, mid, low, mid0);
	}

	private static void bones(Vector3f root, Vector3f target, Vector3f pole, Vector3f root0, Vector3f mid0, Vector3f end0, Vector3f pole0,
			Quaternionf upper, Quaternionf lower, Vector3f mid, Vector3f end, Arm arm) {
		float a = root0.distance(mid0), b = mid0.distance(end0);
		Vector3f dir = new Vector3f(target).sub(root);
		float far = dir.length(), d = Math.max(Math.abs(a - b) + .02f, Math.min(far, a + b - .002f));
		if (far > 1e-4f) {
			dir.div(far);
		} else {
			dir.set(0, -1, 0);
		}
		Vector3f out = across(pole, dir);
		float sure = clamp(out.length() / (.15f * Math.max(.1f, pole.length())));
		if (sure < 1) {
			// сустав велено согнуть вдоль самой кости: плавно берётся его обычная сторона, иначе он вертится от малейшего сдвига
			Vector3f usual = across(pole0, dir);
			out.normalize(sure).add((usual.lengthSquared() > .01f ? usual : across(new Vector3f(0, 1, 0), dir)).normalize(1 - sure));
			if (!(out.lengthSquared() > 1e-6f)) {
				out.set(across(new Vector3f(1, 0, 0), dir));
			}
		}
		out.normalize();
		if (arm != null) {
			arm.swivel(out, dir);
		}
		float along = (a * a - b * b + d * d) / (2 * d);
		float away = (float) Math.sqrt(Math.max(0, a * a - along * along));
		mid.set(root).fma(along, dir).fma(away, out);
		end.set(root).fma(d, dir);
		// ось сустава одна на обе кости: считать её по каждой отдельно нельзя, у сложенной руки кость смотрит назад и прокручивается на пол-оборота
		Vector3f hinge = out.cross(dir, new Vector3f());
		upper.set(turn(root0, mid0, pole0, root, mid, hinge));
		lower.set(turn(mid0, end0, pole0, mid, end, hinge));
	}

	/** Часть направления v поперёк dir */
	private static Vector3f across(Vector3f v, Vector3f dir) {
		return new Vector3f(v).fma(-v.dot(dir), dir);
	}

	/** Поворот, который переводит кость и ось её сустава из покоя в новое положение */
	private static Quaternionf turn(Vector3f from0, Vector3f to0, Vector3f back0, Vector3f from, Vector3f to, Vector3f hinge) {
		Vector3f bone0 = new Vector3f(to0).sub(from0).normalize();
		Matrix3f rest = basis(bone0, new Vector3f(back0).cross(bone0).normalize());
		return basis(new Vector3f(to).sub(from).normalize(), hinge).mul(rest.transpose()).getNormalizedRotation(new Quaternionf());
	}

	private static Matrix3f basis(Vector3f bone, Vector3f hinge) {
		return new Matrix3f(hinge, bone, new Vector3f(hinge).cross(bone));
	}

	/** Направление поворачивается к новому, а не проходит через ноль: из «вниз» в «вверх» на полпути получалось бы ничто, и кисть прокручивалась за кадр */
	private static void point(Vector3f from, Vector3f to, float k) {
		from.normalize();
		if (k <= 0) {
			return;
		}
		Vector3f want = new Vector3f(to).normalize(), axis = new Vector3f(from).cross(want);
		if (k >= 1) {
			from.set(want);
			return;
		}
		if (axis.lengthSquared() < 1e-6f) {
			if (from.dot(want) > 0) {
				return;
			}
			axis.set(Math.abs(from.x) < .9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 0, 1)).cross(from);
		}
		axis.normalize();
		from.rotateAxis((float) Math.acos(Math.max(-1, Math.min(1, from.dot(want)))) * k, axis.x, axis.y, axis.z).normalize();
	}

	/** Запястье едет к месту дугой вокруг плеча, чуть подобрав локоть. По прямой оно проходило бы сквозь плечо, а рука складывалась и выворачивалась */
	private static void bring(Vector3f root, Vector3f wrist, Vector3f to, float k) {
		if (k <= 0) {
			return;
		}
		if (k >= 1) {
			wrist.set(to);
			return;
		}
		Vector3f from = new Vector3f(wrist).sub(root), want = new Vector3f(to).sub(root);
		float a = Math.max(.01f, from.length()), b = Math.max(.01f, want.length()), dot = from.dot(want) / (a * b), way = (float) Math.sin(Math.PI * k);
		point(from, want, k);
		// снизу вверх - перед грудью, а не через сторону и не за спиной
		from.z += 1.2f * smooth((-dot - .1f) / .6f) * way;
		wrist.set(root).fma(lerp(a, b, k) * (1 - .16f * (1 - dot) * way), from.normalize());
	}

	private static Vector3f onHead(Vector3f nape, Quaternionf head, Vector3f rest) {
		return head.transform(new Vector3f(rest).sub(HEAD).mul(HEAD_SIZE)).add(nape);
	}

	private static Vector3f at2(Vector3f joint, Quaternionf rotation, Vector3f rest, Vector3f joint0) {
		return rotation.transform(new Vector3f(rest).sub(joint0)).add(joint);
	}

	private void set(String part, Vector3f joint, Quaternionf rotation, Vector3f pivot) {
		place(parts[index(part)], joint, rotation, pivot);
	}

	private static int index(String part) {
		for (int i = 0; i < PARTS.length; i++) {
			if (PARTS[i].equals(part)) {
				return i;
			}
		}
		throw new IllegalArgumentException(part);
	}

	private static void place(Matrix4f to, Vector3f joint, Quaternionf rotation, Vector3f pivot) {
		to.translationRotate(joint.x, joint.y, joint.z, rotation).translate(-pivot.x, -pivot.y, -pivot.z);
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	private static float clamp(float x) {
		return Math.max(0, Math.min(1, x));
	}

	private static float smooth(float x) {
		x = clamp(x);
		return x * x * (3 - 2 * x);
	}
}
