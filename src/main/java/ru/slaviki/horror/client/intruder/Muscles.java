package ru.slaviki.horror.client.intruder;

import ru.slaviki.horror.intruder.Gait;
import ru.slaviki.horror.intruder.Gesture;

/** Переводит приказы сервера в плавную позу: у каждого движения своя скорость. Общий для игры и для рендера в Blender. */
public final class Muscles {
	/** Чего хочет сервер прямо сейчас */
	public static final class Orders {
		public float bend;
		public boolean hide;
		/** Знак - с какой стороны ствола, величина - насколько высунуться */
		public float peek;
		/** 0 - рука опущена */
		public float knockY;
		/** Нижний край стекла, к которому припал. 0 - не у окна */
		public float sill;
		/** Чучело */
		public boolean cross;
		public float jaw;

	public Gesture gesture = Gesture.NONE;

	public float gestureY = 1.0F;
		public float tilt;
		public float moveX;
		public float moveZ = 1;
		public float wall = 9;
		public float left = 9;
		public float right = 9;
		public boolean hold;
		public boolean climb;
		/** Висит вниз головой */
		public boolean hang;
		public float slope;
		public boolean reach;
		/** На четвереньках, когда сложился */
		public boolean crawl;
		/** Край, за который держится: над ступнями и вперёд. 9 - нет */
		public float gripY = 9;
		public float gripZ = .6f;
		/** Куда повёрнуты таз и голова в мире, градусы, и наклон головы, радианы: голова догоняет приказ с разгоном */
		public float body, head, pitch;
		/** Насколько голова может отвернуться от таза, градусы */
		public float neck = 88;
		/** Схватил, кричит, несётся: без плавности */
		public boolean sharp;
		/** Ступни из Gait: null - ноги ставит сама поза */
		public Gait gait;
		/** Доля тика и место, где тело сейчас нарисовано */
		public float partial;
		public double x, y, z;

		/** Ничего особенного не велено: стоит и живёт */
		public void calm() {
			hide = cross = hold = climb = hang = reach = crawl = sharp = false;
			peek = knockY = sill = jaw = tilt = slope = 0;
			gesture = Gesture.NONE;
			gestureY = 1;
			gripY = wall = left = right = 9;
			gripZ = .6f;
		}
	}

	/** Дальше этого до стены рукам всё равно, блоки */
	private static final float EDGE = 2.6f;

	public final Skeleton.State state = new Skeleton.State();
	private float side = 1;
	private float peekSpeed, tiltSpeed;
	/** На сколько голова отвёрнута от таза, градусы, и где таз был в прошлый кадр */
	private float aside, body;
	private final float[] headSpeed = new float[1], pitchSpeed = new float[1], chestSpeed = new float[1], bendSpeed = new float[1], bankSpeed = new float[1];
	private final float[] swingSpeed = new float[2], lateSpeed = new float[2], dragSpeed = new float[2];

	/** dt в секундах; большой dt ставит позу сразу */
	public void tick(Muscles.Orders o, float dt) {
		Skeleton.State s = this.state;
		for (Skeleton.Arm arm : s.arms) {
			arm.next(dt);
		}

		s.bend = dt > 1.0F ? o.bend : Gait.damp(s.bend, o.bend, this.bendSpeed, !o.climb && !o.hold ? 0.3F : 0.1F, !o.climb && !o.hold ? 1.9F : 6.0F, dt);
		this.look(o, dt);
		this.walk(o, dt);
		if (o.peek != 0.0F) {
			this.side = Math.signum(o.peek);
		}

		s.turn = ease(s.turn, o.hide ? this.side : 0.0F, dt, 5.0F);
		float want = Math.abs(o.peek) < 0.05F ? 0.0F : Math.abs(o.peek);
		float limit = want < s.peek ? 5.0F : (want > 0.8F ? 1.35F : 0.75F);
		this.peekSpeed = to(this.peekSpeed, Math.max(-limit, Math.min(limit, (want - s.peek) * 5.0F)), dt * (want > s.peek ? 2.5F : 60.0F));
		s.peek = dt > 1.0F ? want : Math.max(0.0F, Math.min(1.0F, s.peek + this.peekSpeed * dt));
		s.grip = to(s.grip, want > 0.0F ? 1.0F : 0.0F, dt * (want > 0.0F ? 3.2F : 4.0F));
		if (o.knockY > 0.0F || o.sill > 0.0F) {
			// дальше руки ничего нет: стучит перед собой
			float pane = o.wall < 1.9F ? o.wall : Math.max(1.55F, 3.8F - o.wall);
			s.pane = Math.max(s.knock, s.lean) < 0.05F || dt > 1.0F ? pane : ease(s.pane, pane, dt, 12.0F);
		}

		if (o.knockY > 0.0F) {
			s.knockY = settle(s.knock, s.knockY, Math.max(0.9F, Math.min(3.2F, o.knockY)), dt);
		}

		s.knock = to(s.knock, o.knockY > 0.0F ? 1.0F : 0.0F, dt * (o.knockY > 0.0F ? 1.7F : 1.3F));
		s.cross = to(s.cross, o.cross ? 1.0F : 0.0F, dt * (o.cross ? 3.0F : 5.5F));
		if (o.gesture != Gesture.NONE) {
			s.workY = settle(Math.max(s.study, s.work), s.workY, o.gestureY, dt);
		}

		s.rear = to(s.rear, o.gesture == Gesture.REAR ? 1.0F : 0.0F, dt * (o.gesture == Gesture.REAR ? 3.4F : 5.0F));
		s.flinch = to(s.flinch, o.gesture == Gesture.FLINCH ? 1.0F : 0.0F, dt * (o.gesture == Gesture.FLINCH ? 6.0F : 2.6F));
		s.study = to(s.study, o.gesture == Gesture.STUDY ? 1.0F : 0.0F, dt * 1.3F);
		s.work = to(s.work, o.gesture == Gesture.WORK ? 1.0F : 0.0F, dt * 1.8F);
		if (o.sill > 0.0F) {
			s.sill = settle(s.lean, s.sill, o.sill, dt);
		}

		s.lean = to(s.lean, o.sill > 0.0F ? 1.0F : 0.0F, dt * (o.sill > 0.0F ? 1.3F : 2.2F));
		s.jaw = ease(s.jaw, o.jaw, dt, o.hold ? 16.0F : (o.jaw > s.jaw ? 14.0F : 7.0F));
		s.hold = to(s.hold, o.hold ? 1.0F : 0.0F, dt * (o.hold ? 6 : 3));
		s.climb = to(s.climb, o.climb ? 1.0F : 0.0F, dt * (o.climb ? 3.0F : 2.4F));
		s.hang = to(s.hang, o.hang ? 1.0F : 0.0F, dt * 3.4F);
		s.reach = to(s.reach, o.reach && !o.hold && !o.climb && s.cross < 0.1F ? 1.0F : 0.0F, dt * (o.reach ? 3.2F : 2.0F));
		s.crawl = to(s.crawl, o.crawl ? 1.0F : 0.0F, dt * 2.0F);
		if (o.climb) {
			// ухватился за край уже на стене: руки туда идут, а не оказываются там
			boolean at = dt > 1 || s.climb < .1f;
			s.gripY = at ? Math.min(o.gripY, 6.5f) : to(s.gripY, Math.min(o.gripY, 6.5f), dt * 14);
			s.gripZ = at ? o.gripZ : to(s.gripZ, o.gripZ, dt * 9);
		}

		s.slope = ease(s.slope, o.slope, dt, 6.0F);
		if (dt > 1.0F) {
			s.tilt = o.tilt;
			this.tiltSpeed = 0.0F;
		} else {
			float gap = s.tilt - o.tilt;
			float push = this.tiltSpeed + 7.0F * gap;
			float fade = (float)Math.exp(-7.0F * dt);
			s.tilt = o.tilt + (gap + push * dt) * fade;
			this.tiltSpeed = (this.tiltSpeed - 7.0F * push * dt) * fade;
		}

		s.moveX = ease(s.moveX, o.moveX, dt, 9.0F);
		s.moveZ = ease(s.moveZ, o.moveZ, dt, 9.0F);
		s.left = ease(Math.min(s.left, 1.4F), Math.min(o.left, 1.4F), dt, 9.0F);
		s.right = ease(Math.min(s.right, 1.4F), Math.min(o.right, 1.4F), dt, 9.0F);
		// стена появляется и пропадает на краю досягаемости: иначе у косяка руку отбрасывало за кадр
		s.wall = o.wall >= 4.0F && s.wall > EDGE - 0.1F ? 9.0F : ease(Math.min(s.wall, EDGE), Math.min(o.wall, EDGE), dt, o.wall > s.wall ? 4.0F : 12.0F);
	}

	/** Взгляд ведёт: сперва голова, за ней грудь, таз поворачивает Gait, последними переступают ноги */
	private void look(Orders o, float dt) {
		Skeleton.State s = state;
		float want = wrap(o.head - o.body), most = o.neck + 6;
		// тело разворачивается под головой, а она помнит, с какой стороны осталась: через затылок с плеча на плечо не перескакивает
		aside = Math.max(-most, Math.min(most, aside - wrap(o.body - body)));
		body = o.body;
		if (Math.abs(want) > 130 && want * aside < 0) {
			want = -want;
		}
		want = Math.max(-o.neck, Math.min(o.neck, want));
		if (dt > 1) {
			aside = want;
			s.pitch = o.pitch;
			headSpeed[0] = pitchSpeed[0] = chestSpeed[0] = bankSpeed[0] = 0;
		} else {
			float time = o.sharp ? .07f : o.hide ? .15f : .25f;
			aside = Math.max(-most, Math.min(most, Gait.damp(aside, want, headSpeed, time, o.sharp ? 1300 : 290, dt)));
			s.pitch = Gait.damp(s.pitch, o.pitch, pitchSpeed, time, o.sharp ? 20 : 3.2f, dt);
		}
		s.yaw = (float) Math.toRadians(aside);
		float turned = Math.max(-1.25f, Math.min(1.25f, s.yaw)) * lerp(.36f, .22f, Math.min(1, s.speed));
		s.chest = dt > 1 ? turned : Gait.damp(s.chest, turned, chestSpeed, .34f, 3, dt);
	}

	/** Ноги из Gait, руки - маятники: догоняют ноги, а когда он встал, ещё качаются и затихают */
	private void walk(Orders o, float dt) {
		Skeleton.State s = state;
		Gait gait = o.gait;
		float walk = Math.min(1, s.speed), run = Math.max(0, Math.min(1, s.speed - 1));
		s.plant = dt > 1 ? gait == null ? 0 : 1 : to(s.plant, gait == null ? 0 : 1, dt * 6);
		if (gait != null) {
			for (int i = 0; i < 2; i++) {
				gait.spot(i, o.partial, o.x, o.y, o.z, o.body, s.feet[i]);
			}
			s.weight = lerp(gait.weightO, gait.weight, o.partial);
			s.surge = lerp(gait.surgeO, gait.surge, o.partial);
			s.sneak = gait.manner(Gait.Manner.SNEAK, o.partial);
			s.hunt = gait.manner(Gait.Manner.HUNT, o.partial);
			s.hurt = gait.manner(Gait.Manner.HURT, o.partial);
			float spin = (gait.yaw - gait.yawO) / .05f, bank = Math.max(-.13f, Math.min(.13f, spin * .0009f * walk * (1 + run)));
			s.bank = dt > 1 ? 0 : Gait.damp(s.bank, bank, bankSpeed, .22f, 2, dt);
		}
		float far = Math.max(.5f, Gait.stride(s.speed, s.bend) * lerp(Gait.DUTY_WALK, Gait.DUTY_RUN, run));
		for (int i = 0; i < 2; i++) {
			float cycle = (float) -Math.cos(s.phase + i * Math.PI);
			float legs = s.plant < .5f ? cycle : Math.max(-1.15f, Math.min(1.15f, (s.feet[1 - i].z - s.feet[i].z) / (2 * far)));
			float want = legs * walk;
			if (dt > 1) {
				s.swing[i] = s.late[i] = s.drag[i] = 0;
				swingSpeed[i] = lateSpeed[i] = dragSpeed[i] = 0;
				continue;
			}
			// плечо ведёт, локоть и кисть запаздывают
			for (float left = dt; left > 0; left -= 1 / 120f) {
				float h = Math.min(left, 1 / 120f);
				spring(s.swing, swingSpeed, i, want, 12, .55f, h);
				spring(s.late, lateSpeed, i, s.swing[i], 13, .55f, h);
				spring(s.drag, dragSpeed, i, (s.swing[i] - s.late[i]) * 1.85f, 14, .6f, h);
			}
		}
	}

	private static void spring(float[] at, float[] speed, int i, float want, float strength, float calm, float dt) {
		speed[i] += ((want - at[i]) * strength * strength - 2 * calm * strength * speed[i]) * dt;
		at[i] += speed[i] * dt;
	}

	private static float wrap(float a) {
		a %= 360;
		return a >= 180 ? a - 360 : a < -180 ? a + 360 : a;
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	private static float ease(float now, float want, float dt, float speed) {
		return want + (now - want) * (float) Math.exp(-dt * speed);
	}

	/** Высота, на которой рука работает: пока рука не поднята, ставится сразу, поднятая переезжает */
	private static float settle(float raised, float now, float want, float dt) {
		return raised < .05f || dt > 1 ? want : to(now, want, dt * 4);
	}

	private static float to(float now, float want, float step) {
		return now < want ? Math.min(want, now + step) : Math.max(want, now - step);
	}
}
