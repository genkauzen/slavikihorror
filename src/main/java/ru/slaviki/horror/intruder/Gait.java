package ru.slaviki.horror.intruder;

/**
 * Как он ставит ноги. Опорная ступня стоит в точке мира, а не едет вместе с телом, поэтому не скользит ни на повороте, ни боком, ни на ступенях.
 * Длина шага берётся из скорости. Встал на месте - доделывает шаг и переступает, пока ноги не окажутся под ним.
 * Тело поворачивается с разгоном и торможением и переступает, а не вращается, как фигурка. Без классов игры: то же самое меряет tools/gait.sh.
 */
public final class Gait {
	/** Один шаг, как у игрока: ванильный звук шага раз в 1/0.6 блока */
	public static final float STEP = 1 / .6f;
	/** Какую часть цикла нога стоит: на ходу обе на земле дольше половины, на бегу есть полёт */
	public static final float DUTY_WALK = .57f, DUTY_RUN = .36f;
	/** Дальше этого от места под бедром опорная нога не достаёт */
	private static final float REACH = 1.08f;
	/** Больше этого ступня за шаг не доворачивается, градусы */
	private static final float PIVOT = 100;
	private static final float TICK = .05f;

	/** Характер походки: по ней видно, что у него на уме */
	public enum Manner {
		/** Идёт по своему лесу */
		OWN,
		/** Крадётся: ступни почти не поднимает, голова на одной высоте */
		SNEAK,
		/** Шагает в такт с человеком */
		YOURS,
		/** Увидел и решил: корпус вперёд, руки почти не качаются */
		HUNT,
		/** Ослепили или ударили: уходит боком, закрываясь плечом */
		HURT
	}

	/** Высота пола в точке мира */
	public interface Ground {
		double at(double x, double z);
	}

	/** Что происходит с телом в этот тик. Углы как в игре, в градусах */
	public static final class In {
		/** Место, где рисуется тело, и высота его ступней */
		public double x, y, z;
		public float yaw;
		public float bend;
		/** Куда рвётся: схватил, бежит за жертвой. Поворачивается резко */
		public boolean sharp;
		/** Прячется за стволом, лезет, висит: ноги ставит сама поза */
		public boolean posed;
		public Manner manner = Manner.OWN;
		/** Сколько снега или листвы под ногами надо перешагивать, 0..1 */
		public float deep;
		/** Доля шага, на которой сейчас человек, за которым он идёт в такт, 0..1. Минус - не в такт */
		public float beat = -1;
		public Ground ground;
	}

	/** Одна ступня в мире */
	public static final class Foot {
		final int side;
		double x, y, z;
		float yaw;
		private double fromX, fromY, fromZ, toX, toY, toZ, oldX, oldY, oldZ;
		private float fromYaw, toYaw, oldYaw;
		float u = 1, uO = 1;
		private boolean air, timed, aimed;
		/** Насколько пятка отстала от земли в конце опоры, 0..1 */
		private float roll, rollO;
		private float lift = .1f, liftO = .1f;
		private boolean fresh;
		private int rest;
		private float pushed;
		/** На какой доле цикла оторвалась */
		private float left;
		/** На сколько продвинулась за тик */
		private float rate;

		private Foot(int side) {
			this.side = side;
		}

		public boolean air() {
			return air;
		}

		/** Осталась позади тела */
		private boolean behind(Gait g) {
			return (x - g.x) * g.goX + (z - g.z) * g.goZ < 0;
		}

		/** Сильно ли толкнулась носком, отрываясь */
		private float push() {
			return pushed;
		}
	}

	/** Место ступни относительно тела для позы: блоки и радианы */
	public static final class Spot {
		public float x, y, z, yaw;
		/** Плюс - носок вверх, минус - пятка вверх */
		public float pitch;
		/** 0 - держит тело, 1 - в воздухе: тогда за ней не тянется таз */
		public float air;
	}

	/** Левая модели (-X) и правая */
	public final Foot[] feet = {new Foot(-1), new Foot(1)};
	/** Радианы, пи на шаг: у левой опора начинается с нуля */
	public float phase, phaseO;
	/** 0 - стоит, 1 - идёт, 2 - несётся */
	public float speed, speedO;
	/** Куда повёрнут таз, градусы, без перескоков через 360 */
	public float yaw, yawO;
	private float yawSpeed;
	/** Направление движения в мире */
	public double goX, goZ = 1;
	/** Толчок и торможение: тело клонится против ускорения и доезжает */
	public float surge, surgeO;
	private float surgeSpeed;
	private double velocityX, velocityZ, x, y, z;
	private float pace, paceO;
	private boolean fresh = true;
	/** Сгибается за полсекунды, а не по приказу: иначе шаг укорачивается посреди маха */
	private float bend;
	/** Перенос веса стоя: -1 на левой, 1 на правой */
	public float weight, weightO;
	private int idle;
	/** Тормозит: доля от скорости, с какой только что шёл */
	private float brake = 1;
	/** Ступня встала на землю в этот тик: столько блоков в секунду было у тела. Минус - не встала */
	public float landed = -1;
	/** Плавно от одной манеры к другой */
	public final float[] manner = new float[Manner.values().length], mannerO = new float[Manner.values().length];

	/** Длина шага: крадётся короткими шагами, на бегу несётся прыжками */
	public static float stride(float speed, float bend) {
		return STEP * (.45f + .55f * clamp(speed) + .75f * clamp(speed - 1)) * key(bend, 1, .88f, .80f, .70f, .60f);
	}

	/** Опорные осанки при сгибе 0, .35, .5, .7 и 1: стоит, подался вперёд, под 3 блока, низко крадётся, под 2 блока */
	public static float key(float bend, float stand, float lean, float stoop, float sneak, float squat) {
		return bend < .35f ? lerp(stand, lean, bend / .35f) : bend < .5f ? lerp(lean, stoop, (bend - .35f) / .15f)
				: bend < .7f ? lerp(stoop, sneak, (bend - .5f) / .2f) : lerp(sneak, squat, Math.min(1, (bend - .7f) / .3f));
	}

	/** Где стоит ступня под телом: вбок и вперёд. walk - насколько идёт */
	public static float side(int i, float bend, float walk) {
		return i * key(bend, .225f - .07f * walk, .22f, .235f, .25f, .27f);
	}

	public static float ahead(int i, float bend, float walk) {
		return key(bend, .02f, .01f, -.01f, -.025f, -.05f) - i * key(bend, .16f, .18f, .21f, .265f, .33f) * (1 - walk);
	}

	private static float walk(float speed) {
		return clamp(speed * 1.5f);
	}

	/** Пропустил тики: тело двигали без него. Ступни не ищут место, где стояли, а встают под телом */
	public void forget() {
		fresh = true;
	}

	public void tick(In in) {
		landed = -1;
		phaseO = phase;
		speedO = speed;
		yawO = yaw;
		surgeO = surge;
		weightO = weight;
		System.arraycopy(manner, 0, mannerO, 0, manner.length);
		double dx = in.x - x, dz = in.z - z, moved = Math.sqrt(dx * dx + dz * dz);
		boolean jumped = fresh || moved > 2.5 || Math.abs(in.y - y) > 2.5;
		x = in.x;
		y = in.y;
		z = in.z;
		if (jumped) {
			place(in);
			return;
		}
		bend += clamp(in.bend - bend, -.07f, .07f);
		turn(in);
		for (int i = 0; i < manner.length; i++) {
			manner[i] += Math.max(-.06f, Math.min(.06f, (i == in.manner.ordinal() ? 1 : 0) - manner[i]));
		}
		// 0.2 блока за тик - шаг, 0.45 - бег
		double capped = Math.min(1.2, moved);
		float want = (float) (capped < .2 ? capped / .2 : 1 + (capped - .2) / .25);
		speed += (Math.min(2, want) - speed) * .3f;
		velocityX += (dx / TICK - velocityX) * .45;
		velocityZ += (dz / TICK - velocityZ) * .45;
		float used = speed < 1 ? speed * .2f : .2f + (speed - 1) * .25f;
		brake += (clamp((float) capped / Math.max(.02f, used)) - brake) * .7f;
		boolean goes = moved > .008 && !in.posed;
		if (moved > .008) {
			goX += (dx / moved - goX) * .4;
			goZ += (dz / moved - goZ) * .4;
		}
		surge(in);
		float stride = stride(speed, bend) * (1 - .12f * manner(Manner.SNEAK));
		if (goes && idle > 3 && speed < .35f) {
			begin(in);       // из позы выходит уже на ходу: шаг продолжается с того места, где был
		}
		idle = goes ? 0 : idle + 1;
		phase += (float) (capped * Math.PI / stride);
		follow(in, stride, goes);
		if (in.posed) {
			settle(in);
			return;
		}
		float duty = lerp(DUTY_WALK, DUTY_RUN, clamp(speed - 1));
		for (Foot foot : feet) {
			step(in, foot, goes, stride, duty);
		}
		if (!goes) {
			shift(in);
		}
		sway(in);
	}

	/** Таз идёт за ногами: разгоняется, доворачивается и мягко останавливается */
	private void turn(In in) {
		float gap = wrap(in.yaw - yaw), time = in.sharp ? .09f : in.posed ? .11f : speed > .25f ? .20f : .34f, most = in.sharp ? 900 : speed > .25f ? 330 : 200;
		float[] v = {yawSpeed};
		yaw = damp(yaw, yaw + gap, v, time, most, TICK);
		yawSpeed = v[0];
	}

	private void surge(In in) {
		double rad = Math.toRadians(yaw), ahead = velocityZ * Math.cos(rad) - velocityX * Math.sin(rad);
		paceO = pace;
		pace = (float) ahead;
		// тяжёлая пружина: пошёл - спина подалась вперёд, встал - качнулась и вернулась
		float push = clamp((pace - paceO) / TICK, -14, 14) * .013f;
		surgeSpeed += ((push - surge) * 60 - surgeSpeed * 8.5f) * TICK;
		surge += surgeSpeed * TICK;
	}

	/** Пошёл с места: первой шагает та нога, что сзади */
	private void begin(In in) {
		double rear = 9;
		Foot first = feet[0];
		if (feet[0].air || feet[1].air) {
			// одна уже в воздухе: с неё и продолжает
			Foot foot = feet[0].air ? feet[0] : feet[1];
			phase = (float) (Math.floor(phase / (2 * Math.PI)) * 2 * Math.PI + Math.PI * (2 * DUTY_WALK + foot.u * (2 - 2 * DUTY_WALK) - (foot.side < 0 ? 0 : 1)));
			phaseO = phase;
			return;
		}
		for (Foot foot : feet) {
			double along = (foot.x - x) * goX + (foot.z - z) * goZ;
			if (along < rear) {
				rear = along;
				first = foot;
			}
		}
		phase = (float) (Math.floor(phase / (2 * Math.PI)) * 2 * Math.PI + Math.PI * (2 * DUTY_WALK - .02 - (first.side < 0 ? 0 : 1)));
		phaseO = phase;
	}

	/** Подтягивает свой шаг к шагу человека, не больше чем на шестую часть */
	private void follow(In in, float stride, boolean goes) {
		if (in.beat < 0 || !goes) {
			return;
		}
		float off = in.beat - (float) (phase / Math.PI - Math.floor(phase / Math.PI));
		off -= Math.round(off);
		float room = (phase - phaseO) * .17f;
		phase += clamp(off * .25f, -room, room);
	}

	private void place(In in) {
		fresh = false;
		bend = in.bend;
		yaw = yawO = in.yaw;
		yawSpeed = surge = surgeO = surgeSpeed = 0;
		velocityX = velocityZ = pace = paceO = 0;
		speed = speedO = 0;
		idle = 9;
		for (int i = 0; i < manner.length; i++) {
			manner[i] = mannerO[i] = i == in.manner.ordinal() ? 1 : 0;
		}
		settle(in);
	}

	/** Обе ступни сразу под телом: пока ногами распоряжается сама поза */
	private void settle(In in) {
		for (Foot foot : feet) {
			home(in, foot, 0, in.x, in.z, yaw);
			foot.x = foot.toX;
			foot.y = foot.toY;
			foot.z = foot.toZ;
			foot.yaw = foot.toYaw;
			foot.air = foot.timed = false;
			foot.u = foot.uO = 1;
			foot.roll = foot.rollO = 0;
		}
	}

	/** Куда ей встать, если тело будет в этой точке и так повёрнуто */
	private void home(In in, Foot foot, float walk, double cx, double cz, float turned) {
		double rad = Math.toRadians(turned), cos = Math.cos(rad), sin = Math.sin(rad);
		float lx = side(foot.side, bend, walk), lz = ahead(foot.side, bend, walk);
		set(in, foot, cx + lx * cos - lz * sin, cz + lx * sin + lz * cos, turned + foot.side * -5);
	}

	/** Ступня ложится целиком: если попала на край ступеньки, сдвигается туда, где под всей подошвой ровно */
	private void set(In in, Foot foot, double tx, double tz, float turned) {
		if (foot.air && foot.aimed) {
			// передумал посреди шага: ступня меняет цель плавно
			tx = foot.toX + (tx - foot.toX) * .30;
			tz = foot.toZ + (tz - foot.toZ) * .30;
			turned = foot.toYaw + wrap(turned - foot.toYaw) * .35f;
		}
		if (foot.air) {
			// за один шаг ступня не проворачивается: развернулся кругом - переступит дважды
			float round = wrap(turned - foot.fromYaw), was = wrap(foot.toYaw - foot.fromYaw);
			if (Math.abs(round) > PIVOT) {
				turned = foot.fromYaw + Math.copySign(PIVOT, foot.aimed && Math.abs(was) > 20 ? was : round);
			}
		}
		foot.aimed = true;
		foot.toYaw = turned;
		foot.toX = tx;
		foot.toZ = tz;
		foot.toY = in.y;
		if (in.ground == null) {
			return;
		}
		double rad = Math.toRadians(turned), fx = -Math.sin(rad), fz = Math.cos(rad), best = 9;
		for (double by : new double[]{0, .12, -.12, .24, -.24}) {
			double low = 1e9, high = -1e9;
			for (double along = -.08; along < .4; along += .15) {
				double top = in.ground.at(tx + fx * (by + along), tz + fz * (by + along));
				low = Math.min(low, top);
				high = Math.max(high, top);
			}
			double cost = high - low + Math.abs(by) * .3;
			if (cost < best) {
				best = cost;
				foot.toX = tx + fx * by;
				foot.toZ = tz + fz * by;
				foot.toY = high;
			}
		}
	}

	private void step(In in, Foot foot, boolean goes, float stride, float duty) {
		foot.oldX = foot.toX;
		foot.oldY = foot.toY;
		foot.oldZ = foot.toZ;
		foot.oldYaw = foot.toYaw;
		foot.uO = foot.u;
		foot.rollO = foot.roll;
		float walk = walk(speed);
		float p = (float) (phase / Math.PI + (foot.side < 0 ? 0 : 1)) % 2;
		if (p < 0) {
			p += 2;
		}
		boolean swings = p >= 2 * duty;
		if (!foot.air) {
			foot.rest++;
			double gap = gap(in, foot);
			// тело уже уезжает от опоры: отрывает её, не дожидаясь своей очереди
			boolean far = goes && gap + Math.hypot(velocityX, velocityZ) * TICK * .8 > REACH;
			if (goes && (swings && foot.rest > 1 || far)) {
				lift(foot, false);
				foot.left = Math.min(p, 1.9f);
			} else {
				// в конце опоры пятка отрывается, носок ещё держит
				float late = goes ? Math.max(clamp((p / (2 * duty) - .68f) / .32f), foot.behind(this) ? clamp((float) (gap - .62) / .4f) : 0) : 0;
				foot.roll += (late * walk - foot.roll) * .6f;
				return;
			}
		}
		if (goes) {
			if (foot.timed) {
				foot.timed = false;      // снова пошёл, не доделав шаг
				foot.left = Math.min(1.9f, (p - 2 * foot.u) / Math.max(.05f, 1 - foot.u));
			}
			// нога не ждёт тела: место уточняется, пока она в воздухе
			boolean due = p >= foot.left;
			float was = foot.u;
			foot.u = Math.max(foot.u, due ? (p - foot.left) / (2 - foot.left) : 1);
			foot.rate = Math.min(.3f, foot.u - was);
			double rem = due ? stride * (2 - p) : 0, len = Math.max(.001, Math.sqrt(goX * goX + goZ * goZ)), far = (rem + stride * duty * Math.min(1, .55f + speed)) * brake * brake;
			double seconds = Math.min(.5, rem / Math.max(1, Math.hypot(velocityX, velocityZ)));
			if (foot.u < .9f) {
				home(in, foot, walk, x + goX / len * far, z + goZ / len * far, yaw + clamp(yawSpeed * (float) seconds, -50, 50));
			}
		} else {
			foot.timed = true;
			foot.rate += (TICK / (.34f + .10f * manner(Manner.SNEAK)) - foot.rate) * .35f;
			foot.u += foot.rate;
			if (foot.u < .85f) {
				float lead = clamp(yawSpeed * .2f, -30, 30);
				home(in, foot, 0, x + velocityX * .12, z + velocityZ * .12, yaw + lead);
			}
		}
		float run = clamp(speed - 1);
		// в глубоком снегу поднимает высоко, крадучись - еле отрывает
		float high = foot.timed ? .09f + .20f * in.deep : (.17f * walk + .31f * run) * (1 - .45f * manner(Manner.SNEAK)) * (1 - .10f * foot.side) + .34f * in.deep * (1 - run);
		foot.liftO = foot.fresh ? high : foot.lift;
		foot.lift = foot.fresh ? high : foot.lift + clamp(high - foot.lift, -.03f, .03f);
		foot.fresh = false;
		if (foot.u >= 1) {
			foot.u = 1;
			foot.air = foot.timed = false;
			foot.rest = 0;
			foot.x = foot.toX;
			foot.y = foot.toY;
			foot.z = foot.toZ;
			foot.yaw = foot.toYaw;
			foot.roll = 0;
			landed = Math.max(landed, (float) Math.hypot(velocityX, velocityZ));
		}
	}

	private void lift(Foot foot, boolean timed) {
		foot.air = true;
		foot.timed = false;
		foot.u = foot.uO = 0;
		foot.fromX = foot.toX = foot.oldX = foot.x;
		foot.fromY = foot.toY = foot.oldY = foot.y;
		foot.fromZ = foot.toZ = foot.oldZ = foot.z;
		foot.fromYaw = foot.toYaw = foot.oldYaw = foot.yaw;
		foot.timed = timed;
		foot.pushed = smooth(foot.roll);
		foot.aimed = false;
		foot.fresh = true;
		foot.rate = .04f;
	}

	/** Насколько ступня далеко от места под своим бедром */
	private double gap(In in, Foot foot) {
		double rad = Math.toRadians(yaw), lx = side(foot.side, bend, 1);
		return Math.hypot(foot.x - x - lx * Math.cos(rad), foot.z - z - lx * Math.sin(rad));
	}

	/** Стоит: если ноги остались не под ним или таз отвернулся от стоп, переступает по одной */
	private void shift(In in) {
		if (idle < 2 || feet[0].air || feet[1].air) {
			return;
		}
		Foot worst = null;
		double most = 1;
		for (Foot foot : feet) {
			double tx = foot.toX, ty = foot.toY, tz = foot.toZ;
			float tyaw = foot.toYaw;
			home(in, foot, 0, x, z, yaw);
			double off = Math.hypot(foot.toX - foot.x, foot.toZ - foot.z) / .17 + Math.abs(wrap(foot.toYaw - foot.yaw)) / 26;
			foot.toX = tx;
			foot.toY = ty;
			foot.toZ = tz;
			foot.toYaw = tyaw;
			if (off > most && foot.rest > 2) {
				most = off;
				worst = foot;
			}
		}
		if (worst != null) {
			lift(worst, true);
		}
	}

	/** Живой не стоит столбом: раз в несколько секунд медленно переносит вес */
	private void sway(In in) {
		float want = 0;
		if (feet[0].air != feet[1].air) {
			want = feet[0].air ? 1 : -1;      // вес на той, что на земле
		} else if (idle > 20) {
			long slot = idle / 140;
			want = (float) Math.sin(slot * 12.9898 + 1) > 0 ? .75f : -.75f;
		}
		weight += (want - weight) * (idle > 20 && !feet[0].air && !feet[1].air ? .035f : .28f);
	}

	public float manner(Manner one) {
		float x = clamp(manner[one.ordinal()]);
		return x * x * (3 - 2 * x);
	}

	public float manner(Manner one, float partial) {
		return smooth(lerp(mannerO[one.ordinal()], manner[one.ordinal()], partial));
	}

	/** Где ступня в этот миг относительно тела: at - место тела на экране, turned - как повёрнут таз */
	public Spot spot(int i, float partial, double atX, double atY, double atZ, float turned, Spot out) {
		Foot foot = feet[i];
		double wx, wy, wz;
		float fy;
		boolean swings = foot.air || foot.uO < 1;
		if (swings) {
			float u = lerp(foot.uO, foot.u, partial), raise = lerp(foot.liftO, foot.lift, partial), high = clamp((raise - .08f) * 12), from = lerp(.15f, .06f, high), way = smooth((u - from) / (lerp(.93f, .975f, high) - from));
			// место приземления уточняется плавно, без рывка на границе тика
			double toX = foot.oldX + (foot.toX - foot.oldX) * partial, toY = foot.oldY + (foot.toY - foot.oldY) * partial, toZ = foot.oldZ + (foot.toZ - foot.oldZ) * partial;
			float toYaw = foot.oldYaw + wrap(foot.toYaw - foot.oldYaw) * partial;
			wx = foot.fromX + (toX - foot.fromX) * way;
			wz = foot.fromZ + (toZ - foot.fromZ) * way;
			// ступеньку перешагивает сверху, а не сквозь неё
			double rise = toY - foot.fromY;
			wy = foot.fromY + rise * smooth(u * (rise > 0 ? 1.45f : .9f)) + raise * hump(u);
			fy = foot.fromYaw + wrap(toYaw - foot.fromYaw) * smooth(u);
			float strong = clamp(raise * 4);
			// оторвался с носка, к земле идёт пяткой
			out.pitch = u < .45f ? lerp(-.62f * foot.push(), -.35f * strong, u / .45f) : lerp(-.35f * strong, .26f * strong, smooth((u - .45f) / .4f)) * (1 - smooth((u - .9f) / .1f) * .4f);
			out.air = smooth(Math.min(u * 5, (1 - u) * 5));
			if (foot.timed) {
				out.pitch *= .5f;
			}
		} else {
			out.air = 0;
			wx = foot.x;
			wy = foot.y;
			wz = foot.z;
			fy = foot.yaw;
			out.pitch = -.62f * smooth(lerp(foot.rollO, foot.roll, partial));
		}
		double dx = wx - atX, dz = wz - atZ, rad = Math.toRadians(turned), cos = Math.cos(rad), sin = Math.sin(rad);
		out.x = (float) (dx * cos + dz * sin);
		out.z = (float) (dz * cos - dx * sin);
		out.y = (float) (wy - atY);
		out.yaw = (float) Math.toRadians(-wrap(fy - turned));
		return out;
	}

	/** Ступня сперва отрывается, потом едет вперёд, и опускается почти отвесно: у самой земли она уже не движется */
	private static float hump(float u) {
		return u < .38f ? smooth(u / .38f) : 1 - (float) Math.pow((u - .38f) / .62f, 2.4);
	}

	static float wrap(float a) {
		a %= 360;
		return a >= 180 ? a - 360 : a < -180 ? a + 360 : a;
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	private static float clamp(float v) {
		return Math.max(0, Math.min(1, v));
	}

	private static float clamp(float v, float a, float b) {
		return Math.max(a, Math.min(b, v));
	}

	private static float smooth(float v) {
		v = clamp(v);
		return v * v * (3 - 2 * v);
	}

	/** Тяжёлое тело: разгоняется, не быстрее most в секунду, и останавливается без отскока. v[0] - скорость */
	public static float damp(float now, float want, float[] v, float time, float most, float dt) {
		float omega = 2 / Math.max(.0001f, time), x = omega * dt, fade = 1 / (1 + x + .48f * x * x + .235f * x * x * x);
		float change = clamp(now - want, -most * time, most * time), to = now - change;
		float push = (v[0] + omega * change) * dt;
		v[0] = (v[0] - omega * push) * fade;
		float out = to + (change + push) * fade;
		if (want - now > 0 == out > want) {
			out = want;
			v[0] = 0;
		}
		return out;
	}
}
