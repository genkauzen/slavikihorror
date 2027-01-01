package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.intruder.path.Reach;

/**
 * Охота в духе Alien: Isolation. Знает район, а не человека: идёт туда, где в последний раз видел или слышал, прикидывает, куда тот побежал,
 * осматривает углы и укрытия. Спрятался незаметно и молчишь - постоит у шкафа, притворится, что ушёл, и уйдёт на самом деле.
 * Шумишь или залез туда у него на глазах - вытащит. Режиссёр знает, где человек, но говорит ему только район, и только в самом начале.
 * По счётчику угрозы (menace) отходит подальше, даёт выдохнуть и возвращается туда, где сам видел или слышал в последний раз.
 */
public final class HuntAct extends Act {
	public static final String ID = "hunt";
	/** Дальше этого не гонится: погоня должна быть короткой */
	private static final int CHASE = 20 * 14;

	private enum Mode { STALK, CHASE, SHORE, BREACH, CLIMB, SEARCH, LISTEN, FAKE, AWAY }

	private final Vec3 start;
	/** Под землёй и в замке с улицы дороги может не быть: он уже там, в темноте */
	private final boolean deep;
	private Mode mode = Mode.STALK;
	private Vec3 goal;
	private int chase;
	private int looks;
	private int patience;
	private boolean faked;
	private Hiding.Spot suspect;
	/** Услышал из шкафа вплотную или видел, как туда залез: знает, что там, и вытащит без второго звука */
	private boolean found;
	/** Видел своими глазами: не крадётся к дверце, а несётся */
	private boolean saw;
	/** Тиков у самой дверцы */
	private int beat;
	/** Укрытия, куда уже заглянул за эту охоту */
	private final java.util.Set<BlockPos> checked = new java.util.HashSet<>();
	/** 0..1: сколько давит на человека. Полный - режиссёр отзывает, пустой - подсказывает район и возвращает */
	private float menace;
	private int returns;
	/** Сколько всего простоял под недоступным человеком: погоня между этим счёт не обнуляет */
	private int ashore;
	/** Когда человек последний раз сидел в укрытии */
	private long hidden = -1000;

	public HuntAct(Stage s, Vec3 start) {
		this(s, start, false);
	}

	private HuntAct(Stage s, Vec3 start, boolean deep) {
		super(ID, s.level(), s.target());
		this.deep = deep;
		this.start = start;
		patience = 4 + random.nextInt(4);
	}

	static HuntAct plan(Stage s) {
		// выходит туда, куда человек скорее всего идёт, и чуть в стороне
		Vec3 base = s.target().position();
		boolean deep = s.depth() > 5;
		if (!deep && s.house() != null && StairsAct.tower(s)) {
			base = new Vec3(base.x, StairsAct.ground(s), base.z);
		}
		Vec3 ahead = base.add(s.person().heading(s.target()).scale(10));
		Vec3 at = deep ? deepSpot(s)
				: Stage.spot(s.level(), ahead, 10, 22, p -> Sight.anyoneSees(s.level(), p) ? 0 : 1 + s.random().nextDouble());
		return at == null ? null : new HuntAct(s, at, deep);
	}

	/** Достижимая пещера или коридор рядом с человеком, вне чужих глаз */
	private static Vec3 deepSpot(Stage s) {
		Vec3 origin = s.target().position();
		List<Reach.Spot> spots = new ArrayList<>(Reach.around(s.level(), s.target().blockPosition(), 44));
		Util.shuffle(spots, s.random());
		Vec3 best = null;
		double top = 0;
		int looks = 0;
		for (Reach.Spot spot : spots) {
			if (looks >= 120) {
				break;
			}
			double dist = spot.at().distanceTo(origin);
			BlockPos feet = BlockPos.containing(spot.at());
			if (dist < 12 || dist > 40 || !s.level().isPositionEntityTicking(feet) || !Sight.standable(s.level(), feet)) {
				continue;
			}
			looks++;
			if (Sight.nearest(s.level(), spot.at()) < 10 || Sight.anyoneSees(s.level(), spot.at())) {
				continue;
			}
			double value = (s.level().canSeeSky(feet) ? .5 : 1.5) + s.random().nextDouble();
			if (value > top) {
				top = value;
				best = spot.at();
			}
		}
		return best;
	}

	@Override
	public Vec3 stage() {
		return start;
	}

	@Override
	public Vec3 entry() {
		return deep ? start : null;
	}

	@Override
	protected double rough() {
		return 6;
	}

	@Override
	public boolean attack() {
		return true;
	}

	@Override
	boolean strikes() {
		return super.strikes() || !leaves() && (mode == Mode.CHASE || mode == Mode.BREACH || mode == Mode.CLIMB);
	}

	@Override
	protected void run() {
		Senses.Trace trace = me.senses().of(target);
		boolean sees = me.senses().sees(target);
		long since = level.getGameTime() - trace.when;
		if (sees) {
			ran = target.getKnownMovement().multiply(1, 0, 1);
		}
		if (mode != Mode.CHASE && crowd() > (Memory.of(level).phase(level) > 3 ? 2 : 1)) {
			// трое против одного: пробегает мимо так, чтобы увидели все
			scared(.3f);
			ends("толпа");
			leave(Intruder.RUN);
			return;
		}
		if (sees && catchIfClose(target)) {
			return;
		}
		// заговорил в шкафу при нём или залез туда у него на глазах
		Hiding.Spot near = Hiding.of(target);
		if (near != null && !found && (trace.hid != null || talking(near))) {
			found = true;
			saw = trace.hid != null;
			suspect = near;
			to(Mode.LISTEN);
		}
		learn(near, sees);
		wonders(sees);
		if (backsOff(sees) || glared(sees)) {
			to(Mode.AWAY);
		}
		boolean idle = mode == Mode.STALK || mode == Mode.SHORE || mode == Mode.SEARCH;
		if (idle && !sees && (trace.where == null || since > 60) && listensTo()) {
			return;
		}
		switch (mode) {
			case STALK -> {
				Vec3 where = trace.where == null ? start : trace.where;
				double distance = me.position().distanceTo(where);
				me.look(where.add(0, 1.5, 0), 14);
				// крадётся, пока на него не смотрят; рывок - когда близко или заметили
				if (sees && (distance < 9 || watcher(12) != null && distance < 18)) {
					to(Mode.CHASE);
					me.face(.7f, 0);
					sound(IntruderSounds.RUSH, me.position(), 1.4f, .8f);
				} else {
					// уже подошёл - досматривает место до конца, а не разворачивается в пяти шагах
					Vec3 to = sees || since < 100 || distance < 20 ? where : start;
					if (me.position().distanceTo(to) < 1.8) {
						search(where);
					} else if (at % 10 == 0) {
						stalked = to;      // цель ходит, укрытия под каждый её шаг не меняет
					}
					if (stalked != null) {
						sneak(stalked, distance < 20 ? Intruder.CREEP : Intruder.WALK, 1.6, true);
					}
				}
				if (stands(50) && !me.go(where, Intruder.WALK)) {
					noWay(where);
				} else if (at > 20 * 40) {
					ends("не нашёл");
					leave(Intruder.WALK);
				}
			}
			case CHASE -> {
				chase++;
				// руки тянет, только когда почти достал; до этого они работают на бег
				double gap = me.distanceTo(target);
				me.reach(sees && gap < (me.reaches() ? 5.2 : 3.8));
				if (blockedWay(sees || since < 40 ? trace.where : null)) {
					return;
				}
				me.steps(Intruder.Steps.HEAVY);
				me.look(sees || trace.where == null ? target.getEyePosition() : trace.where.add(0, 1.5, 0), 30);
				if (sees || since < 12) {
					if (at % 5 == 1) {
						// срезает угол: бежит не в спину, а туда, где человек сейчас окажется
						Vec3 lead = trace.where.add(target.getKnownMovement().multiply(1, 0, 1).scale(Math.min(12, me.distanceTo(target))));
						lost = me.go(lead, Intruder.RUN) || me.go(trace.where, Intruder.RUN) ? 0 : lost + 1;
					}
				} else if (me.getNavigation().isDone() || since > 60) {
					// куда он бежал, когда скрылся, и куда обычно отсюда ходит. Свернул не как всегда - выиграл время
					search(trace.where.add(Memory.of(level).person(target).heading(trace.where, ran.lengthSqr() < .002 ? me.getViewVector(1).multiply(1, 0, 1).normalize() : ran.normalize()).scale(5)));
				}
				if (stands(30) && lost > 4) {
					noWay(trace.where);
				} else if (chase > CHASE) {
					scared(.6f);
					ends("убежал");
					leave(Intruder.RUN);
				}
			}
			case BREACH -> {
				// пока ломает, человек может уйти: шум на весь лес, а он занят
				if (breach == null || breach.tick()) {
					breach = null;
					to(sees ? Mode.CHASE : Mode.STALK);
				} else if (trace.where != null && since < 5 && at % 20 == 0 && me.go(trace.where, Intruder.RUN)) {
					breach.stop();      // вышел сам
					breach = null;
					to(Mode.CHASE);
				}
			}
			case SHORE -> {
				// человек там, куда дороги нет: вода, остров, столб. Идёт за ним вдоль края и смотрит. Уплыть можно, спрятаться нельзя
				Vec3 where = trace.where == null ? start : trace.where;
				me.look(where.add(0, 1.4, 0), 9);
				if (at % 30 == 1) {
					if (me.go(where, Intruder.WALK)) {
						to(sees ? Mode.CHASE : Mode.STALK);
						return;
					}
					// издалека пролома не видно: подходит и примеряется снова
					if (breaks(where)) {
						return;
					}
					me.approach(where, Intruder.WALK);
				}
				if (me.getNavigation().isDone()) {
					me.turnTo(where, 6);
					me.face(at > 160 ? .35f : 0, at % 150 < 75 ? .2f : -.12f);
				}
				if (at == 40 && sees) {
					scared(.3f);
				}
				shut = me.getNavigation().isDone() ? shut + 1 : 0;
				// дошёл и постоял: раньше этого не сдаётся, иначе уйдёт от стены, даже не примерившись
				if (++ashore > 20 * 14 || !sees && since > 20 * 6 && shut > 40) {
					ends("не достать");
					leave(Intruder.CREEP);
				}
			}
			case CLIMB -> {
				chase++;
				me.look(ledge.top().add(0, 1.4, 0), 20);
				if (at > 100 || chase > CHASE + 60) {
					me.letGo();
					to(Mode.CHASE);
				} else if (me.climbs() || me.position().distanceTo(ledge.foot()) < 1.1) {
					if (me.haul(ledge)) {
						ledge = null;
						to(Mode.CHASE);
					}
				} else if (me.getNavigation().isDone() && !me.go(ledge.foot(), Intruder.RUN)) {
					me.shuffle(ledge.foot(), .2);
				}
			}
			case SEARCH -> {
				me.steps(Intruder.Steps.HEAVY);
				if (sees) {
					to(Mode.CHASE);
					return;
				}
				suspect(trace, since);
				if (mode == Mode.SEARCH && at > 30 && trace.heard > believed && trace.error < 7 && Hiding.of(target) == null) {
					// пока осматривал угол, что-то скрипнуло: голова туда, и сразу следом он сам
					me.look(trace.where.add(0, 1.2, 0), 26);
					search(trace.where);
					return;
				}
				if (trace.where != null && since < 20 * 15 && trace.error < 5 && breaches == 0 && stands(40) && !me.go(trace.where, Intruder.WALK)) {
					noWay(trace.where);      // слышал его за этой стеной
					return;
				}
				if (arriveSoft(goal, Intruder.WALK * .85, 1.4)) {
					// встал и проверяет проходы один за другим: резко повернулся, замер, слушает
					if (corners.isEmpty() && check == 0) {
						corners();
					}
					if (--check <= 0 && !corners.isEmpty()) {
						gazing = corners.removeFirst();
						check = 14 + random.nextInt(20);
					}
					if (gazing != null) {
						me.look(gazing, 16);
						me.turnTo(gazing, 6);
					}
					me.face(0, check < 8 ? .2f : 0);
					if (corners.isEmpty() && check <= 0) {
						if (--patience <= 0) {
							tires();
							return;
						}
						search(trace.where == null ? me.position() : since < 200 ? trace.where : me.position());
					}
				} else if (at > 200) {
					if (--patience <= 0) {
						tires();      // до этого угла не дойти, а терпение не бесконечное
						return;
					}
					search(me.position());
				}
			}
			case LISTEN -> {
				// стоит у самой дверцы. Любой звук внутри - конец.
				if (found && Hiding.of(target) == null || sees) {
					found = saw = false;      // сам вылез или уже вытащен
					to(Mode.CHASE);
					return;
				}
				Vec3 doors = Vec3.atCenterOf(suspect.block()).add(0, .6, 0);
				if (me.position().distanceTo(suspect.front()) > (beat > 0 ? 3 : 2.4)) {
					// сначала дойти по-настоящему: через стену он из шкафа не достанет
					me.look(doors, saw ? 30 : 10);
					me.steps(saw ? Intruder.Steps.HEAVY : Intruder.Steps.PLAYER);
					arriveSoft(suspect.front(), saw ? Intruder.RUN : Intruder.WALK, 1.8);
					if (at > 20 * 10) {
						if (found || inside(suspect)) {
							ends("не дошёл до укрытия");
							leave(Intruder.CREEP);
						} else {
							search(me.position());
						}
					}
					return;
				}
				beat++;
				if (found) {
					// он знает. Полсекунды тишины у самой щели - и дверцы настежь
					me.shuffle(outside(suspect), .3);
					me.look(doors, 30);
					me.bend(.6f);
					me.face(0, .5f);
					if (beat > 10) {
						dragOut(target);
						grab(target);
					}
					return;
				}
				if (!inside(suspect)) {
					// никого, но узнает он об этом, только когда заглянет
					hold(suspect.front());
					me.look(doors, 14);
					me.bend(.6f);
					me.face(0, beat % 40 < 20 ? .3f : -.3f);
					if (beat == 34) {
						rip(suspect.block());
					} else if (beat > 56) {
						search(me.position());
					}
					return;
				}
				hold(suspect.front());
				me.look(Vec3.atCenterOf(suspect.block()).add(0, .6, 0), 10);
				me.bend(.55f);
				me.face(0, at % 90 < 45 ? .35f : -.35f);
				// в этом доме он уже вытаскивал отсюда людей: может и проверить
				boolean checks = beat == 44 && random.nextInt(10) < 2 * (Memory.of(level).person(target).nooks - 1);
				if (at > 25 && since < 5 || checks) {
					dragOut(target);
					grab(target);
				} else if (at > patience * 22) {
					if (faked || random.nextInt(3) == 0) {
						ends("отсиделся");
						leave(Intruder.WALK);
					} else {
						faked = true;
						goal = me.position().add(me.position().subtract(Vec3.atCenterOf(suspect.block())).multiply(1, 0, 1).normalize().scale(9));
						to(Mode.FAKE);
					}
				}
			}
			case AWAY -> away(trace, sees);
			case FAKE -> {
				// громко ушёл и замолчал: проверяет, не вылезут ли
				me.bend(0);
				me.face(0, 0);
				if (at < 60) {
					me.steps(Intruder.Steps.HEAVY);
					arriveSoft(goal, Intruder.WALK, 1.5);
				} else {
					me.steps(Intruder.Steps.SILENT);
					me.getNavigation().stop();
					me.look(suspect.front().add(0, 1.2, 0), 12);
					if (sees) {
						to(Mode.CHASE);
					} else if (since < 5 && trace.error < 5 && inside(suspect)) {
						// притворялся ради этого: там шевельнулись
						found = true;
						to(Mode.LISTEN);
					} else if (at > 60 + 160 + patience * 20) {
						if (random.nextInt(3) == 0) {
							to(Mode.LISTEN);
						} else {
							ends("отсиделся");
							leave(Intruder.CREEP);
						}
					}
				}
			}
		}
	}

	/** Человека не слышно, а где-то играет музыка или стучит нота: сначала туда. true - занят этим */
	private boolean listensTo() {
		BlockPos tune = me.senses().tune();
		if (tune == null) {
			return false;
		}
		me.look(Vec3.atCenterOf(tune), 14);
		if (me.position().distanceTo(Vec3.atCenterOf(tune)) > 2.6) {
			if (at % 10 == 0 && !me.go(Vec3.atBottomCenterOf(tune), Intruder.WALK) && !me.approach(Vec3.atBottomCenterOf(tune), Intruder.WALK) || stands(60)) {
				me.senses().bored(tune);
			}
			return true;
		}
		me.getNavigation().stop();
		me.turnTo(Vec3.atCenterOf(tune), 12);
		me.bend(.6f);
		if (++beat == 30) {
			me.tap();
			// пластинку вынимает: музыка оборвалась - значит, он там
			if (level.getBlockEntity(tune) instanceof net.minecraft.world.level.block.entity.JukeboxBlockEntity box) {
				box.popOutTheItem();
			}
		} else if (beat > 50) {
			me.senses().bored(tune);
			search(me.position());
		}
		return true;
	}

	/** Для тестов */
	public String state() {
		return mode + " " + at + ", пробивался " + breaches + ", уходит " + leaves();
	}

	private Breach breach;
	private int breaches, shut;

	/** Дороги к нему нет. Сначала думает, где её проще сделать, и только потом стоит и смотрит */
	private void noWay(Vec3 where) {
		if (!breaks(where)) {
			to(Mode.SHORE);
		}
	}

	/** true - нашёл, через что пробиться, и взялся */
	private boolean breaks(Vec3 where) {
		// в низкий лаз не полезет и не раскопает его: это честное укрытие
		boolean burrow = !level.getBlockState(target.blockPosition().above()).getCollisionShape(level, target.blockPosition().above()).isEmpty();
		breach = breaches < 3 && where != null && !burrow ? Breach.plan(level, me, where) : null;
		if (breach == null) {
			return false;
		}
		breaches++;
		to(Mode.BREACH);
		return true;
	}

	/** Далеко ли отходит, когда режиссёр его отзывает */
	private Vec3 off;

	/** Счётчик угрозы. true - хватит, пора дать человеку выдохнуть */
	private boolean backsOff(boolean sees) {
		double gap = me.distanceTo(target);
		menace = net.minecraft.util.Mth.clamp(menace + (sees ? .006f : gap < 6 ? .0035f : gap < 14 ? .0015f : -.004f), 0, 1);
		return menace >= 1 && !sees && !found && (mode == Mode.SEARCH || mode == Mode.LISTEN || mode == Mode.STALK) && !target.isDeadOrDying();
	}

	/** Не нашёл. Уйти насовсем или отойти и вернуться: человек этого не знает */
	private void tires() {
		if (returns < (Memory.of(level).evening(level) == Evening.HUNT ? 2 : 1)) {
			to(Mode.AWAY);
		} else {
			ends("не нашёл");
			leave(Intruder.CREEP);
		}
	}

	/** Отошёл в темноту и слушает. Шумно - вернётся на шум, тихо - туда, где потерял: никто ему не подскажет, что человек уже ушёл */
	private void away(Senses.Trace trace, boolean sees) {
		if (off == null) {
			returns++;
			menace = Math.min(menace, .8f);
			Vec3 from = trace.where == null ? me.position() : trace.where;
			Vec3 trap = waylay(from);
			// не просто в темноту, а туда, где человек пойдёт домой: перехватить проще, чем найти
			off = deep ? Stage.cave(level, me.position(), 10, 24, p -> p.distanceTo(from))
					: Stage.spot(level, me.position(), 12, 26, p -> Math.max(0, p.distanceTo(from) - 8) * (1 + (trap == null ? 0 : 2 * Math.max(0, 1 - p.distanceTo(trap) / 14))));
			if (off == null || returns > 2) {
				ends("не нашёл");
				leave(Intruder.CREEP);
				return;
			}
		}
		if (sees) {
			to(Mode.CHASE);
		} else if (at > 30 && level.getGameTime() - trace.heard < 10) {
			to(Mode.STALK);
		} else {
			me.steps(Intruder.Steps.HEAVY);
			if (arriveSoft(off, Intruder.WALK, 2)) {
				count(null);
			}
			if (menace < .3f && at > 20 * 7 || at > 20 * 25) {
				patience = 2 + random.nextInt(3);
				me.steps(Intruder.Steps.SILENT);
				search(trace.where == null ? me.position() : trace.where);
			}
		}
	}

	private int glare;

	/** Попал в луч прожектора: закрывается рукой и уходит в темноту. Гонится или держит дверь - луч его уже не остановит */
	private boolean glared(boolean sees) {
		if (mode == Mode.CHASE || mode == Mode.BREACH || mode == Mode.CLIMB || mode == Mode.AWAY || mode == Mode.LISTEN || at % 5 != 0) {
			return false;
		}
		glare = ru.slaviki.horror.gear.SearchlightBlock.lit(level, me.position().add(0, 2, 0)) ? glare + 1 : 0;
		if (glare < 3) {
			return false;
		}
		glare = 0;
		scared(.25f);
		return true;
	}

	/** Место на дороге домой, где человека можно подождать. null - дома нет или он совсем рядом */
	private Vec3 waylay(Vec3 from) {
		BlockPos home = Memory.of(level).home(target);
		if (home == null) {
			return null;
		}
		Vec3 way = Vec3.atBottomCenterOf(home).subtract(from).multiply(1, 0, 1);
		double far = way.length();
		return far < 16 || far > 120 ? null : from.add(way.scale(Math.min(22, far * .5) / far));
	}

	/** Вылез из укрытия у него на глазах: запомнит, что этот человек прячется */
	private void learn(Hiding.Spot now, boolean sees) {
		if (now != null) {
			hidden = level.getGameTime();
		} else if (sees && level.getGameTime() - hidden < 60) {
			hidden = -1000;
			Memory.Person person = Memory.of(level).person(target);
			person.nooks = Math.min(6, person.nooks + 1);
		}
	}

	/** Сидит ли человек именно здесь. Сам он этого не знает, это для сцены */
	private boolean inside(Hiding.Spot spot) {
		Hiding.Spot real = Hiding.of(target);
		return real != null && real.block().distManhattan(spot.block()) <= 2;
	}

	/** Распахнуть пустой шкаф; у кровати только заглядывает */
	private void rip(BlockPos pos) {
		var state = level.getBlockState(pos);
		if (state.getBlock() instanceof ru.slaviki.horror.home.WardrobeBlock
				&& level.getBlockEntity(ru.slaviki.horror.home.WardrobeBlock.controller(pos, state)) instanceof ru.slaviki.horror.home.WardrobeEntity wardrobe) {
			wardrobe.burst();
			sound(IntruderSounds.KNOCK_WOOD, Vec3.atCenterOf(pos), 1.6f, .65f);
		}
	}

	/** Шкаф или кровать рядом, куда ещё не заглядывал. Чем чаще этот человек прятался, тем вероятнее. null - не сейчас */
	private Hiding.Spot nook(Vec3 around) {
		// ушёл бы - уже нашёлся бы: чем меньше мест осталось, тем вернее человек где-то спрятался
		float sure = belief == null ? 0 : .5f * (1 - Math.min(1, belief.left()));
		if (random.nextFloat() > .35f + sure + .15f * Memory.of(level).person(target).nooks) {
			return null;
		}
		BlockPos from = BlockPos.containing(around);
		Hiding.Spot best = null;
		double near = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-7, -1, -7), from.offset(7, 2, 7))) {
			var state = level.getBlockState(pos);
			boolean wardrobe = state.getBlock() instanceof ru.slaviki.horror.home.WardrobeBlock;
			if (!wardrobe && !(state.getBlock() instanceof net.minecraft.world.level.block.BedBlock) || pos.distToCenterSqr(around) > near) {
				continue;
			}
			BlockPos base = wardrobe ? ru.slaviki.horror.home.WardrobeBlock.controller(pos, state) : pos.immutable();
			if (checked.stream().anyMatch(one -> one.distManhattan(base) <= 1)) {
				continue;
			}
			for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				BlockPos feet = pos.relative(side);
				if (Sight.standable(level, feet)) {
					near = pos.distToCenterSqr(around);
					best = new Hiding.Spot(base, Vec3.atBottomCenterOf(feet), 1, who -> {
					});
					break;
				}
			}
		}
		return best;
	}

	private Vec3 stood = Vec3.ZERO;
	private int standing;

	/** Столько тиков подряд не сдвинулся с места */
	private boolean stands(int ticks) {
		if (me.position().distanceTo(stood) > .4) {
			stood = me.position();
			standing = 0;
		}
		return ++standing > ticks;
	}

	private Vec3 stalked;
	/** Как человек двигался, пока его было видно */
	private Vec3 ran = Vec3.ZERO;
	private int lost;
	private int slow;
	private Vec3 was = Vec3.ZERO;
	private Ledge ledge;
	/** Куда посмотреть с этого места: проходы, а не стена перед носом */
	private final java.util.ArrayList<Vec3> corners = new java.util.ArrayList<>();
	private Vec3 gazing;
	private int check;

	/** Человек залез выше или дорога кончилась: берётся за ближайший край в его сторону. true - полез */
	private boolean blockedWay(Vec3 where) {
		if (at % 10 == 0) {
			slow = me.position().distanceTo(was) < .6 ? slow + 1 : 0;
			was = me.position();
		}
		if (where == null || !me.onGround() || lost < 2 && slow < 2 && !(lost > 0 && where.y - me.getY() >= 2)) {
			return false;
		}
		lost = slow = 0;
		// человек под крышей: сперва дверь, а уже потом стены и крыша
		if (!level.canSeeSky(BlockPos.containing(where).above()) && breaks(where)) {
			return true;
		}
		Vec3 way = where.subtract(me.position());
		Ledge best = null;
		double worth = Double.MAX_VALUE;
		for (int i = 0; i < 40; i++) {
			BlockPos from = i == 0 ? me.blockPosition() : BlockPos.containing(me.position().add(random.nextGaussian() * 3, 0, random.nextGaussian() * 3));
			for (net.minecraft.core.Direction in : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				if (way.x * in.getStepX() + way.z * in.getStepZ() < -.5) {
					continue;
				}
				Ledge one = Ledge.find(level, from, in, 4);
				// наверху должно стать ближе к нему, а не дальше
				if (one == null || one.top().y > where.y + 3 || one.top().distanceTo(where) > me.position().distanceTo(where) + 1) {
					continue;
				}
				double cost = one.foot().distanceTo(me.position()) + one.top().distanceTo(where) * 1.5;
				if (cost < worth) {
					worth = cost;
					best = one;
				}
			}
		}
		if (best == null) {
			return false;
		}
		ledge = best;
		to(Mode.CLIMB);
		me.go(ledge.foot(), Intruder.RUN);
		return true;
	}

	/** Два-три самых длинных просвета вокруг: туда человек и мог уйти */
	private void corners() {
		record Way(Vec3 to, double far, double angle) {
		}
		java.util.List<Way> ways = new java.util.ArrayList<>();
		double turn = random.nextDouble();
		for (int i = 0; i < 12; i++) {
			double angle = (i + turn) * Math.PI / 6;
			Vec3 eye = me.position().add(0, 1.5, 0), to = eye.add(Math.cos(angle) * 14, 0, Math.sin(angle) * 14);
			Vec3 hit = level.clip(new net.minecraft.world.level.ClipContext(eye, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
					net.minecraft.world.level.ClipContext.Fluid.NONE, me)).getLocation();
			ways.add(new Way(hit, hit.distanceTo(eye) + random.nextDouble() * 3, angle));
		}
		ways.sort(java.util.Comparator.comparingDouble(way -> -way.far));
		java.util.List<Way> chosen = new java.util.ArrayList<>();
		for (Way way : ways) {
			if (chosen.size() < 3 && chosen.stream().allMatch(one -> Math.cos(one.angle - way.angle) < .7)) {
				chosen.add(way);
			}
		}
		chosen.forEach(way -> corners.add(way.to));
	}

	/** Шум из укрытия рядом: идёт к нему */
	private void suspect(Senses.Trace trace, long since) {
		Hiding.Spot spot = Hiding.of(target);
		if (spot != null && since < 30 && trace.where != null && spot.front().distanceTo(me.position()) < 14) {
			suspect = spot;
			goal = spot.front();
			if (me.position().distanceTo(goal) < 1.8) {
				to(Mode.LISTEN);
			}
		}
	}

	private int crowd() {
		int near = 0;
		for (ServerPlayer player : level.players()) {
			if (player != target && !player.isSpectator() && player.isAlive() && player.distanceToSqr(target) < 9 * 9) {
				near++;
			}
		}
		return near;
	}

	/** Где человек может быть, по его мнению. Начинается заново с каждой новой улики */
	private Belief belief;
	/** Какой уликой догадка уже учтена и сколько секунд прожила */
	private long believed = -1;
	/** Дальше стольких шагов от последней улики не думает: столько за время поисков и проходят */
	private static final int THINKS = 46;

	/** Время идёт, человек уходит дальше, а осмотренные места отпадают */
	private void wonders(boolean sees) {
		if (belief == null || sees) {
			return;
		}
		if (at % 20 == 0) {
			belief.second();
		}
		if (at % 4 == 0) {
			Vec3 eyes = me.eyes(), gaze = me.gaze();
			belief.looked(i -> empty(eyes, gaze, i), 14);
		}
	}

	/** Видит это место и видит, что там пусто. В темноте далеко не разглядит, за спиной не видит ничего */
	private boolean empty(Vec3 eyes, Vec3 gaze, int cell) {
		Vec3 spot = new Vec3(belief.x(cell), belief.y(cell) + .9, belief.z(cell)), to = spot.subtract(eyes);
		double far = to.length();
		int light = level.getMaxLocalRawBrightness(BlockPos.containing(spot));
		return far < (light >= 8 ? 30 : 7 + light * 2) && (far < 2.5 || gaze.dot(to) / far > .35) && Sight.clear(level, eyes, spot);
	}

	/** Последняя улика: отсюда догадка и расходится, туда, куда человек бежал и куда обычно ходит */
	private void think(Vec3 around) {
		Senses.Trace trace = me.senses().of(target);
		if (belief != null && trace.when <= believed) {
			return;
		}
		Vec3 where = trace.where == null ? around : trace.where;
		Vec3 way = ran.lengthSqr() < .002 ? Vec3.ZERO : Memory.of(level).person(target).heading(where, ran.normalize());
		double error = trace.where == null ? 6 : Math.max(1.2, trace.error);
		if (belief == null || !belief.seed(where.x, where.y, where.z, error, way.x, way.z)) {
			Reach.Web web = Reach.web(level, BlockPos.containing(where), THINKS);
			int n = web.spots().size();
			double[] x = new double[n], y = new double[n], z = new double[n];
			for (int i = 0; i < n; i++) {
				Vec3 spot = web.spots().get(i).at();
				x[i] = spot.x;
				y[i] = spot.y;
				z[i] = spot.z;
			}
			belief = new Belief(x, y, z, web.rests(), web.near());
			if (!belief.seed(where.x, where.y, where.z, error, way.x, way.z)) {
				belief = null;      // в воде, на столбе или в стене: думать не о чем, осматривается вокруг
				return;
			}
		}
		believed = level.getGameTime();
		ran = Vec3.ZERO;
		for (long gone = Math.min(12, (believed - trace.when) / 20); trace.where != null && gone > 0; gone--) {
			belief.second();
		}
	}

	/** Следующее место для осмотра: где человек вероятнее всего сейчас, а не где его видели минуту назад */
	private void search(Vec3 around) {
		looks++;
		think(around);
		if (belief != null && belief.left() < .1f) {
			patience = Math.min(patience, 1);      // обошёл всё, куда можно уйти ногами
		}
		Hiding.Spot nook = nook(around);
		if (nook != null) {
			checked.add(nook.block());
			suspect = nook;
			to(Mode.LISTEN);
			return;
		}
		int cell = belief == null ? -1 : belief.best(me.getX(), me.getY(), me.getZ());
		goal = cell < 0 ? corner(around) : new Vec3(belief.x(cell), belief.y(cell), belief.z(cell));
		if (cell >= 0 && me.position().distanceTo(goal) < 1.4) {
			goal = corner(goal);      // самое вероятное место - это где он стоит: заглядывает рядом
		}
		corners.clear();
		gazing = null;
		check = 0;
		to(Mode.SEARCH);
	}

	/** Угол поблизости, которого отсюда не видно */
	private Vec3 corner(Vec3 around) {
		Vec3 best = null;
		double top = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < 24; i++) {
			BlockPos feet = BlockPos.containing(around.add(random.nextGaussian() * (2 + looks), random.nextInt(3) - 1, random.nextGaussian() * (2 + looks)));
			for (int down = 0; down < 3 && !Sight.standable(level, feet); down++) {
				feet = feet.below();
			}
			if (!Sight.standable(level, feet)) {
				continue;
			}
			// проверяет то, чего отсюда не видно: за углом, за стеной, за дверью
			Vec3 at = Vec3.atBottomCenterOf(feet);
			double value = random.nextDouble() * 1.5 - at.distanceTo(around) * .15 + (Sight.clear(level, me.eyes(), at.add(0, .8, 0)) ? 0 : 2);
			if (value > top) {
				top = value;
				best = at;
			}
		}
		return best == null ? around : best;
	}

	private void to(Mode next) {
		mode = next;
		beat = 0;
		off = null;
		standing = 0;
		me.reach(false);
		me.bend(0);
		me.face(0, 0);
		next();
	}
}
