package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.story.StoryInit;

/**
 * Засада на тёмной вышке. Свет не горит - он тихо забирается и ждёт, пока человек сам себя выдаст: под крышкой люка,
 * на крыше кабины или за её углом. Спасает свет и закрытый люк: сам он крышку не открывает, при свете не нападает.
 */
public final class LurkAct extends Act {
	public static final String ID = "lurk";
	/** Предел всей сцены */
	private static final int LONGEST = 20 * 60 * 4;
	/** Столько показывается над краем проёма */
	private static final int SHOWS = 56;
	/** Ближе этого вышедший на мостик его поднимает */
	private static final double WAKES = 6;
	/** Шагом, но не крадучись: ползущий под взглядом кажется ему самому застрявшим и бросает сцену */
	private static final double PACE = Intruder.WALK * .85;

	enum Spot { UNDER, ROOF, CORNER }

	enum Step { COME, CLIMB, OUT, TO_ROOF, SWING, HAUL, TO_CORNER, WAIT, DROP, MEET, STAND, CHASE, RATTLE, WINDOW, SINK, SHOW, RISE, TURN, BACK, DOWN, OVER }

	private final List<BlockPos> steps;
	private final BlockPos hatch;
	/** От верхней ступени под крышкой до досок мостика */
	private final List<BlockPos> up = new ArrayList<>();
	private final House house;
	/** Середина кабины */
	private final Vec3 middle;
	/** Где он встаёт на мостике, выйдя из люка */
	private final Vec3 landing;
	private final int phase, ground;
	private Step step = Step.COME;
	private Spot spot;
	/** Что выбрать на мостике: null - случайно */
	private Spot wanted;
	private Ledge eave;
	/** Точка на мостике, с которой лезет на крышу, и точка за углом */
	private Vec3 below, corner;
	private int patience = 20 * 25 + random.nextInt(20 * 35 + 1);
	/** Дорога по воздуху: через перила, с крыши, за борт */
	private final List<Vec3> way = new ArrayList<>();
	private Step then;
	private double speed;
	private boolean lit, entered, hurries, thud, stung, there;
	/** Сколько тиков дёргает ручку */
	private int tries;
	private int ticks;

	private LurkAct(Stage s, StairsAct stairs, Vec3 landing) {
		super(ID, s.level(), s.target());
		steps = stairs.steps();
		hatch = stairs.hatch();
		house = s.house();
		phase = s.phase();
		ground = StairsAct.ground(s);
		middle = new Vec3(house.bounds.getCenter().x, hatch.getY() + 1, house.bounds.getCenter().z);
		this.landing = landing;
		BlockPos last = steps.getLast();
		Direction climbs = Direction.getNearest(last.getX() - steps.get(steps.size() - 2).getX(), 0, last.getZ() - steps.get(steps.size() - 2).getZ());
		for (BlockPos pos = last; up.isEmpty() || pos.getY() <= hatch.getY() + 1; pos = pos.relative(climbs).above()) {
			up.add(pos);
		}
	}

	/** null - не вышка, нет лестницы или в доме горит свет */
	static LurkAct plan(Stage s) {
		StairsAct stairs = s.house() == null ? null : StairsAct.plan(s);
		if (stairs == null || !s.force() && s.house().glow(s.level()) > 0) {
			return null;
		}
		BlockPos at = stairs.hatch();
		Vec3 landing = BlockPos.betweenClosedStream(at.offset(-3, 1, -3), at.offset(3, 1, 3)).filter(p -> Sight.standable(s.level(), p) && !s.house().contains(p))
				.map(Vec3::atBottomCenterOf).filter(p -> p.distanceTo(Vec3.atCenterOf(at)) > 1.2)
				.min(Comparator.comparingDouble(p -> p.distanceTo(Vec3.atCenterOf(at)))).orElse(null);
		return landing == null ? null : new LurkAct(s, stairs, landing);
	}

	@Override
	public Vec3 stage() {
		return Vec3.atBottomCenterOf(steps.getFirst());
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	protected boolean shared() {
		return true;
	}

	Step now() {
		return step;
	}

	Spot spot() {
		return spot;
	}

	BlockPos hatch() {
		return hatch;
	}

	/** Для тестов: где ждать наверху и сколько */
	void choose(Spot where) {
		wanted = where;
	}

	void patience(int wait) {
		patience = wait;
	}

	String state() {
		return step + " " + at + ", место " + spot + (lit ? ", свет" : "") + (me == null ? "" : ", стоит " + me.blockPosition().toShortString());
	}

	@Override
	protected void undo() {
		HatchBlock.setAjar(level, hatch, false);
		if (me != null) {
			me.letGo();
			me.reach(false);
			me.bend(0);
			me.raiseHand(0);
		}
	}

	/** Наверху уходить по прямой нельзя: шагнул бы с вышки. Сперва к люку и по лестнице */
	@Override
	protected void leave(double pace) {
		if (me == null || leaves() || me.getY() < stage().y + 3) {
			super.leave(pace);
			return;
		}
		hurries = pace >= Intruder.RUN;
		retreat();
	}

	// ---------- люди ----------

	private boolean open() {
		BlockState state = level.getBlockState(hatch);
		return state.getBlock() instanceof HatchBlock && state.getValue(TrapDoorBlock.OPEN);
	}

	private boolean onDeck(ServerPlayer p) {
		return p.getY() > hatch.getY() - .6 && flat(p.position(), middle) < 10;
	}

	private boolean outdoors(ServerPlayer p) {
		return onDeck(p) && !house.contains(p.blockPosition());
	}

	/** Ближайший живой на вышке, а не только тот, ради кого пришёл */
	private ServerPlayer near(Predicate<ServerPlayer> who) {
		return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && who.test(p)).min(Comparator.comparingDouble(me::distanceToSqr)).orElse(null);
	}

	private boolean angry() {
		return phase >= 3 && !Memory.of(level).peaceful(level);
	}

	private static double flat(Vec3 a, Vec3 b) {
		return Math.hypot(a.x - b.x, a.z - b.z);
	}

	// ---------- сцена ----------

	@Override
	protected void run() {
		// свет обходит всю комнату: раз в полсекунды
		if (ticks % 10 == 0) {
			lit = house.glow(level) > 0;
		}
		if (++ticks == LONGEST) {
			leave(Intruder.WALK);
		} else if (ticks > LONGEST + 600) {
			super.leave(Intruder.WALK);
			return;
		}
		if (step != Step.COME && step != Step.CLIMB && step.ordinal() < Step.BACK.ordinal()) {
			if (near(this::onDeck) == null) {
				retreat();
			} else if (lit) {
				light();
			}
		}
		switch (step) {
			case COME -> {
				if (lit || cornered(8) || near(p -> p.distanceToSqr(middle) < 90 * 90) == null) {
					super.leave(lit ? Intruder.CREEP : Intruder.RUN);
				} else if (sneak(stage(), Intruder.WALK, 1)) {
					to(Step.CLIMB);
				} else if (at > 20 * 60) {
					fail();
				}
			}
			case CLIMB -> {
				if (lit || near(p -> p.getY() < hatch.getY() - .6 && me.distanceTo(p) < 3.5) != null) {
					hurries = !lit;
					to(Step.DOWN);
				} else if (StairsAct.walk(me, steps, true, 1, at)) {
					entered = open();
					spot = entered ? null : Spot.UNDER;
					to(entered ? Step.OUT : Step.WAIT);
				} else if (at > 900) {
					fail();
				}
			}
			case OUT -> {
				if (slammed()) {
					bang();
				} else if (rise()) {
					pick();
				} else if (at > 200) {
					to(Step.DOWN);
				}
			}
			case TO_ROOF -> {
				if (arriveSoft(below, PACE, .7)) {
					fly(Step.SWING, Step.HAUL, .12, eave.foot());
				} else if (at > 200) {
					to(Step.TO_CORNER);
				}
			}
			case SWING -> {
				if (glide() || at > 200) {
					to(then);
					me.perch(true);
				}
			}
			case HAUL -> {
				if (me.haul(eave)) {
					spot = Spot.ROOF;
					to(Step.WAIT);
				} else if (at > 200) {
					// не влез: вниз и за угол
					me.letGo();
					drop(below, Step.TO_CORNER, .2);
					corner = corner();
				}
			}
			case TO_CORNER -> {
				if (arriveSoft(corner, PACE, .7) || at > 240) {
					spot = Spot.CORNER;
					to(Step.WAIT);
				}
			}
			case WAIT -> await();
			case DROP -> {
				if (glide() || at > 300) {
					me.letGo();
					sound(IntruderSounds.STEP_FLOOR, me.position(), 1, .7f);
					to(then);
				}
			}
			case MEET -> {
				ServerPlayer who = near(this::onDeck);
				if (who != null) {
					me.look(who.getEyePosition(), 16);
				}
				if (who == null || arriveSoft(who.position(), Intruder.WALK * .8, 3.5) || at > 60) {
					to(Step.STAND);
				}
			}
			case STAND -> {
				hold(me.position());
				ServerPlayer who = near(this::onDeck);
				if (who != null) {
					me.turnTo(who.position(), 12);
					me.look(who.getEyePosition(), 14);
				}
				if (at > 24) {
					to(Step.BACK);
				}
			}
			case CHASE -> chase();
			case RATTLE -> rattle();
			case WINDOW -> window();
			case SINK -> sink();
			case SHOW -> show();
			case RISE -> {
				if (slammed()) {
					bang();
				} else if (rise()) {
					if (angry()) {
						wake();
						to(Step.CHASE);
					} else {
						to(Step.STAND);
					}
				} else if (at > 200) {
					to(Step.DOWN);
				}
			}
			case TURN -> {
				hold(me.position());
				me.reach(false);
				me.look(me.position().add(me.position().subtract(middle).multiply(1, 0, 1).add(0, 1.5, 0)), 14);
				me.turnTo(me.position().add(me.position().subtract(middle)), 9);
				if (at > 30) {
					to(Step.BACK);
				}
			}
			case BACK -> {
				if (!open() && me.getY() > hatch.getY()) {
					overboard();
				} else if (arriveSoft(landing, hurries ? Intruder.RUN : Intruder.WALK, 1)) {
					to(Step.DOWN);
				} else if (at > 240) {
					overboard();
				}
			}
			case DOWN -> down();
			case OVER -> {
				if (glide() || at > 300) {
					me.letGo();
					super.leave(hurries ? Intruder.RUN : Intruder.CREEP);
				}
			}
		}
	}

	/**
	 * Из проёма по тем же ступеням, медленно. Ведёт тело сам: шагом под взглядом он с места трогается так долго,
	 * что принимает это за «застрял» и бросает сцену. true - стоит на мостике
	 */
	private boolean rise() {
		if (at == 1 && me.getY() < hatch.getY() + .5) {
			up.stream().skip(1).forEach(pos -> way.add(Vec3.atBottomCenterOf(pos)));
			speed = .11;
		}
		if (way.isEmpty()) {
			return arriveSoft(landing, PACE, .9);
		}
		glide();
		if (way.isEmpty()) {
			me.letGo();
		}
		return false;
	}

	/** Выбирает, где ждать наверху */
	private void pick() {
		corner = corner();
		boolean roof = wanted == null ? random.nextBoolean() : wanted == Spot.ROOF;
		if (roof && (eave = eave()) != null) {
			to(Step.TO_ROOF);
		} else {
			to(Step.TO_CORNER);
		}
	}

	/**
	 * Край крыши над дверью. Ledge.find здесь не годится: свес накрывает весь мостик, и снизу он видит только крышу.
	 * Поэтому он перелезает перила и подтягивается за край свеса снаружи.
	 */
	private Ledge eave() {
		House.Opening door = door();
		Direction out = door != null ? door.out() : Direction.WEST;
		Vec3 along = door != null ? door.center() : middle;
		double z = out.getAxis() == Direction.Axis.X ? along.z : middle.z, x = out.getAxis() == Direction.Axis.Z ? along.x : middle.x;
		BlockPos gallery = null;
		for (int far = 4; far <= 7 && gallery == null; far++) {
			BlockPos at = BlockPos.containing(x + out.getStepX() * far, hatch.getY() + 1, z + out.getStepZ() * far);
			gallery = Sight.standable(level, at) && !house.contains(at) ? at : null;
		}
		for (int far = 10; gallery != null && far > 3; far--) {
			BlockPos column = BlockPos.containing(x + out.getStepX() * far, hatch.getY() + 1, z + out.getStepZ() * far);
			BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (top.getY() > hatch.getY() + 3 && top.getY() < hatch.getY() + 8 && Sight.standable(level, top)) {
				Vec3 step = Vec3.atLowerCornerOf(out.getNormal());
				Vec3 grip = Vec3.atBottomCenterOf(top).add(step.scale(.5));
				Vec3 foot = new Vec3(grip.x, hatch.getY() + 1, grip.z).add(step.scale(Ledge.OUT));
				if (!level.noCollision(new AABB(foot.x - .3, foot.y + .1, foot.z - .3, foot.x + .3, foot.y + 1.9, foot.z + .3))) {
					return null;
				}
				below = Vec3.atBottomCenterOf(gallery);
				return new Ledge(foot, grip, Vec3.atBottomCenterOf(top), out.getOpposite());
			}
		}
		return null;
	}

	private House.Opening door() {
		return house.openings.stream().filter(o -> o.kind() == House.Kind.DOOR).findFirst().orElse(null);
	}

	/** Угол мостика, который видно из меньшего числа окон. Стекло сплошное, поэтому совсем слепых мест может не быть */
	private Vec3 corner() {
		Vec3 best = landing;
		double top = -1000;
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				for (int a = 5; a <= 6; a++) {
					for (int b = 5; b <= 6; b++) {
						BlockPos pos = BlockPos.containing(middle.x + sx * a, middle.y, middle.z + sz * b);
						if (!Sight.standable(level, pos) || house.contains(pos)) {
							continue;
						}
						Vec3 feet = Vec3.atBottomCenterOf(pos);
						double score = random.nextDouble() * .5 + (a + b) * .1;
						for (House.Opening one : house.openings) {
							Vec3 eye = one.center().subtract(Vec3.atLowerCornerOf(one.out().getNormal())).with(Direction.Axis.Y, middle.y + 1.62);
							if (Sight.clear(level, eye, feet.add(0, .6, 0)) || Sight.clear(level, eye, feet.add(0, 1.6, 0))) {
								score -= one.kind() == House.Kind.DOOR ? 10 : 1;
							}
						}
						if (score > top) {
							top = score;
							best = feet;
						}
					}
				}
			}
		}
		return best;
	}

	/** Ждёт, почти замерев */
	private void await() {
		ServerPlayer who = near(spot == Spot.UNDER ? this::onDeck : p -> outdoors(p) && flat(p.position(), me.position()) < WAKES);
		if (spot == Spot.UNDER) {
			hold(top());
			me.bend(.6f);
			me.look(Vec3.atCenterOf(hatch), 10);
			if (open()) {
				to(Step.SHOW);
				return;
			}
		} else {
			hold(me.position());
			me.bend(spot == Spot.ROOF ? .9f : .7f);
			Vec3 face = door() != null ? door().center() : middle;
			if (spot == Spot.ROOF) {
				face = face.add(0, -1, 0);
			}
			me.turnTo(face, 6);
			me.look(face, 6);
			if (who != null && at > 10) {
				emerge(who);
				return;
			}
		}
		// один-два тихих знака
		if (at == patience * 3 / 10 || at == patience * 7 / 10 && random.nextBoolean()) {
			sign();
		}
		if (spot == Spot.UNDER && level.getBlockState(hatch).getBlock() instanceof HatchBlock && level.getBlockState(hatch).getValue(HatchBlock.AJAR) && at % 40 == 0) {
			HatchBlock.setAjar(level, hatch, false);
		}
		if (at >= patience) {
			HatchBlock.setAjar(level, hatch, false);
			if (!open()) {
				thud = true;
				to(spot == Spot.UNDER ? Step.DOWN : Step.BACK);
			} else {
				// главный испуг через вход: вниз под проём и оттуда
				entered = true;
				if (spot == Spot.ROOF) {
					drop(landing, Step.SINK, .2);
				} else {
					to(Step.SINK);
				}
			}
		}
	}

	private void sign() {
		if (spot == Spot.UNDER) {
			HatchBlock.setAjar(level, hatch, true);
		} else if (spot == Spot.ROOF) {
			me.tap();
			sound(IntruderSounds.STEP_FLOOR, me.position(), 1, .7f);
		} else {
			level.playSound(null, me.blockPosition(), StoryInit.MAST, SoundSource.BLOCKS, .5f, .9f + random.nextFloat() * .1f);
		}
		scared(.1f + random.nextFloat() * .1f);
	}

	/** Человек вышел на мостик */
	private void emerge(ServerPlayer who) {
		me.steps(Intruder.Steps.HEAVY);
		sting(who);
		scared(.3f);
		wake();
		Step next = angry() ? Step.CHASE : spot == Spot.ROOF ? Step.STAND : Step.MEET;
		if (spot == Spot.ROOF) {
			drop(behindOf(who), next, .45);
		} else {
			to(next);
		}
	}

	/** Место на мостике за спиной или сбоку, не ближе трёх блоков */
	private Vec3 behindOf(ServerPlayer who) {
		Vec3 view = Vec3.directionFromRotation(0, who.getYRot()), best = landing;
		double top = -1000;
		BlockPos around = BlockPos.containing(who.getX(), middle.y, who.getZ());
		for (BlockPos pos : BlockPos.betweenClosed(around.offset(-6, 0, -6), around.offset(6, 0, 6))) {
			Vec3 feet = Vec3.atBottomCenterOf(pos);
			Vec3 off = feet.subtract(who.position()).multiply(1, 0, 1);
			if (off.length() < 3 || flat(feet, middle) > 9 || !Sight.standable(level, pos) || house.contains(pos)) {
				continue;
			}
			double score = -view.dot(off.normalize()) * 4 - off.length();
			if (score > top) {
				top = score;
				best = feet;
			}
		}
		return best;
	}

	/** Зажгли свет: спасение. Здесь он больше не нападает */
	private void light() {
		me.reach(false);
		if (step == Step.WINDOW || step == Step.TURN || step == Step.DROP && then == Step.WINDOW) {
			return;
		}
		foiled("зажгли свет");
		HatchBlock.setAjar(level, hatch, false);
		if (spot == Spot.UNDER && step == Step.WAIT) {
			to(Step.DOWN);
		} else if (step == Step.SHOW || step == Step.RISE || step == Step.STAND || step == Step.CHASE || step == Step.RATTLE || step == Step.MEET) {
			if (me.getY() < hatch.getY()) {
				to(Step.DOWN);
			} else {
				to(Step.TURN);
			}
		} else if (step == Step.SINK) {
			to(me.getY() < hatch.getY() ? Step.DOWN : Step.BACK);
		} else if (me.getY() < hatch.getY()) {
			to(Step.DOWN);      // ещё на лестнице
		} else if (window(near(this::onDeck)) == null) {
			retreat();
		} else if (me.getY() > hatch.getY() + 2 || me.isNoGravity()) {
			ServerPlayer who = near(this::onDeck);
			drop(window(who).stand(level, .9), Step.WINDOW, .3);
		} else {
			to(Step.WINDOW);
		}
	}

	/** Незакрытое окно, ближайшее к человеку */
	private House.Opening window(ServerPlayer who) {
		return who == null ? null : house.openings.stream().filter(o -> o.kind() == House.Kind.WINDOW && !o.shut(level))
				.min(Comparator.comparingDouble(o -> o.center().distanceTo(who.position()))).orElse(null);
	}

	private void window() {
		ServerPlayer who = near(this::onDeck);
		House.Opening now = window(who);
		if (now == null || at > 240) {
			to(Step.BACK);
			return;
		}
		if (!there) {
			if (!arriveSoft(now.stand(level, .9), Intruder.WALK, .9) && at < 160) {
				return;
			}
			there = true;
			at = 160;
		}
		hold(me.position());
		me.bend(.15f);
		me.turnTo(now.center(), 20);
		me.look(who.getEyePosition(), 16);
		if (at == 175) {
			sting(who);
			scared(.3f);
		}
		if (at > 200) {
			me.bend(0);
			to(Step.BACK);
		}
	}

	/** С мостика в проём, на верхние ступени */
	private void sink() {
		if (!open() && me.getY() > hatch.getY() - 1) {
			if (me.getY() < hatch.getY() + .9 && flat(me.position(), Vec3.atCenterOf(hatch)) < .8) {
				bang();
			} else {
				to(Step.BACK);
			}
			return;
		}
		boolean in = me.getY() < hatch.getY() - 1.4;
		if (!in && flat(me.position(), landing) > 2.6) {
			arriveSoft(landing, PACE, .9);
		} else if (!in) {
			me.getNavigation().stop();
			me.shuffle(Vec3.atBottomCenterOf(hatch), .15);
		} else {
			hold(top());
			me.bend(1);
			if (flat(me.position(), top()) < .3 || at > 80) {
				to(Step.SHOW);
				return;
			}
		}
		if (at > 240) {
			to(Step.DOWN);
		}
	}

	/** Сначала только голова над краем: медленно распрямляется и смотрит */
	private void show() {
		if (!open()) {
			bang();
			return;
		}
		ServerPlayer who = near(this::onDeck);
		hold(top());
		me.bend(at < 10 ? 1 : .08f);
		if (who != null) {
			me.turnTo(who.position(), 9);
			me.look(who.getEyePosition(), 12);
			if (!stung && at > 20 && Sight.looks(who, me.eyes(), 35)) {
				stung = true;
				sting(who);
				scared(.4f);
			}
		}
		if (at > SHOWS) {
			me.steps(angry() ? Intruder.Steps.HEAVY : Intruder.Steps.SILENT);
			to(Step.RISE);
		}
	}

	/** Крышку захлопнули, а он ещё в проёме */
	private boolean slammed() {
		return !open() && me.getY() < hatch.getY() + .9 && (me.getY() < hatch.getY() - .2 || flat(me.position(), Vec3.atCenterOf(hatch)) < .8);
	}

	private void bang() {
		Vec3 top = top();
		me.getNavigation().stop();
		me.letGo();
		me.teleportTo(top.x, top.y, top.z);      // под закрытой крышкой этого не видно
		me.setDeltaMovement(Vec3.ZERO);
		me.bend(.7f);
		sound(IntruderSounds.KNOCK_WOOD, Vec3.atCenterOf(hatch), 1.4f, .7f);
		foiled("захлопнули люк");
		scared(.3f);
		to(Step.DOWN);
	}

	private void chase() {
		ServerPlayer who = near(this::onDeck);
		if (who == null || at > 200) {
			me.reach(false);
			to(Step.BACK);
			return;
		}
		prey = who;
		House.Opening door = door();
		if (house.contains(who.blockPosition()) && door != null && level.getBlockState(door.pos()).getBlock() instanceof DoorBlock && !level.getBlockState(door.pos()).getValue(DoorBlock.OPEN)) {
			me.reach(false);
			to(Step.RATTLE);
			return;
		}
		me.look(who.getEyePosition(), 20);
		me.reach(me.distanceTo(who) < 4);
		// сквозь стекло не хватают
		if (level.clip(new ClipContext(me.position().add(0, 1.2, 0), who.position().add(0, 1.2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me)).getType() == HitResult.Type.MISS
				&& catchIfClose(who)) {
			return;
		}
		arriveSoft(who.position(), Intruder.WALK * 1.15, 1.2);
	}

	/** Дверь закрыта: только дёргает ручку */
	private void rattle() {
		House.Opening door = door();
		if (at < 100 && me.position().distanceTo(door.stand(level, .7)) > 1.1 && !arriveSoft(door.stand(level, .7), Intruder.WALK, .9)) {
			return;
		}
		hold(door.stand(level, .7));
		me.turnTo(door.center(), 16);
		me.look(door.center(), 16);
		if (tries % 10 == 5) {
			me.tap();
			sound(IntruderSounds.HANDLE, door.center(), 1.1f, .95f + random.nextFloat() * .1f);
		}
		if (++tries > 40 || at > 160) {
			to(Step.BACK);
		}
	}

	private void down() {
		if (me.getY() > hatch.getY() - .6) {
			if (!open() || at > 120) {
				overboard();
			} else {
				me.getNavigation().stop();
				me.shuffle(Vec3.atBottomCenterOf(hatch), .15);
			}
			return;
		}
		if (entered && me.getY() < hatch.getY() - 2.2 && open()) {
			HatchBlock.shut(level, hatch);
		}
		if (StairsAct.walk(me, steps, false, hurries ? Intruder.RUN : Intruder.WALK, at) || at > 900) {
			if (thud) {
				level.playSound(null, steps.getFirst(), StoryInit.MAST, SoundSource.BLOCKS, 1.2f, .8f);
			}
			super.leave(hurries ? Intruder.RUN : Intruder.CREEP);
		}
	}

	// ---------- дорога ----------

	/** Всё кончено: к люку и вниз тем же путём */
	private void retreat() {
		HatchBlock.setAjar(level, hatch, false);
		me.reach(false);
		me.bend(0);
		if (step == Step.BACK || step == Step.DOWN || step == Step.OVER) {
			return;
		}
		if (step == Step.DROP) {
			then = Step.BACK;
		} else if (me.getY() < hatch.getY() - .6) {
			to(Step.DOWN);
		} else if (me.getY() > hatch.getY() + 1.6 || me.isNoGravity()) {
			drop(landing, Step.BACK, .3);     // с крыши сперва на мостик, а не с вышки на землю
		} else {
			to(Step.BACK);
		}
	}

	/** С крыши на мостик: за край свеса, вниз и под него */
	private void drop(Vec3 to, Step next, double pace) {
		me.letGo();
		double reach = 8.1;
		Vec3 out = outer(to, reach), from = me.position();
		if (me.getY() > hatch.getY() + 2) {
			boolean same = Direction.getNearest(from.x - middle.x, 0, from.z - middle.z) == Direction.getNearest(to.x - middle.x, 0, to.z - middle.z);
			double high = same ? from.y + .3 : hatch.getY() + 9.5;
			Vec3 edge = same ? outer(from, reach) : from;
			fly(Step.DROP, next, pace, new Vec3(edge.x, high, edge.z), new Vec3(out.x, high, out.z), out, to);
		} else {
			fly(Step.DROP, next, pace, out, to);
		}
	}

	/** Та же точка, вынесенная за край свеса */
	private Vec3 outer(Vec3 at, double reach) {
		Direction side = Direction.getNearest(at.x - middle.x, 0, at.z - middle.z);
		double x = side.getAxis() == Direction.Axis.X ? middle.x + side.getStepX() * reach : at.x;
		double z = side.getAxis() == Direction.Axis.Z ? middle.z + side.getStepZ() * reach : at.z;
		return new Vec3(x, hatch.getY() + 1, z);
	}

	/** Люк закрыт, а он наверху: через перила и по опоре вниз */
	private void overboard() {
		Vec3 out = outer(me.position(), 9);
		fly(Step.OVER, null, .3, out, new Vec3(out.x, ground, out.z));
	}

	private void fly(Step during, Step after, double pace, Vec3... points) {
		to(during);
		way.addAll(List.of(points));
		speed = pace;
		then = after;
	}

	/** Без столкновений по точкам. true - на месте */
	private boolean glide() {
		me.getNavigation().stop();
		if (way.isEmpty()) {
			me.setDeltaMovement(Vec3.ZERO);
			me.letGo();
			return true;
		}
		me.noPhysics = true;
		me.setNoGravity(true);
		Vec3 left = way.getFirst().subtract(me.position());
		if (left.length() <= speed) {
			me.setDeltaMovement(left);
			way.removeFirst();
		} else {
			me.setDeltaMovement(left.normalize().scale(speed));
		}
		return false;
	}

	/** Под самым люком */
	private Vec3 top() {
		return Vec3.atBottomCenterOf(steps.getLast());
	}

	private void to(Step next) {
		if (me != null && !way.isEmpty()) {
			way.clear();
			me.letGo();      // прервали на полдороге
		}
		step = next;
		next();
	}
}
