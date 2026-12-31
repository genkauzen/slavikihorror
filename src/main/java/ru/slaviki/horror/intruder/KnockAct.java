package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.SlowDoors;

/** Т66: стучит в окно или дверь. Дальше тишина, лицо в стекле, дыхание или приоткрытая дверь. */
public final class KnockAct extends Act {
	public static final String ID = "knock";

	private enum Stage { GO, WAIT, KNOCK, AFTER, FACE, DOOR, LURK, POUNCE, GONE }

	private final House.Opening place;
	private final boolean bold;
	private final float bend;
	private final Vec3 stand;
	private Stage stage = Stage.GO;
	private int wait;
	private int taps;
	private int nextTap;
	private int looked;
	private int gaze;
	private boolean ajar;
	/** Сколько тиков подряд человек вглядывается в пустое окно */
	private int peered;
	/** У стены сбоку от окна, null - там не встать */
	private final Vec3 beside;
	private boolean aside;
	/** Дверь открывается почти три секунды */
	private static final int SLOW = 56;

	private KnockAct(ServerLevel level, ServerPlayer target, House.Opening place, boolean bold) {
		super(ID, level, target);
		this.place = place;
		this.bold = bold;
		gaze = 22 + random.nextInt(34);
		double eye = place.pos().getY() + (place.kind() == House.Kind.DOOR ? 1.5 : .5) - place.floor();
		// у окна нагибается, чтобы заглянуть, у двери стоит почти в полный рост
		bend = place.kind() == House.Kind.DOOR ? .2f : Intruder.EyeHeight.bendFor(eye);
		stand = place.stand(level, Mth.lerp(Math.min(1, bend / .35), 1.15, 1.5));
		beside = place.kind() == House.Kind.WINDOW ? place.beside(level, 1.5) : null;
	}

	/** null - у дома нет окон и дверей, к которым можно подойти */
	public static KnockAct plan(ServerLevel level, ServerPlayer target, House house, boolean bold, boolean watched) {
		List<House.Opening> places = new ArrayList<>(house.open(level));
		if (places.isEmpty()) {
			return null;
		}
		// ближе к человеку, но не всегда к одному и тому же окну
		places.sort((a, b) -> Double.compare(a.center().distanceTo(target.position()), b.center().distanceTo(target.position())));
		if (watched) {
			// по команде - туда, куда человек смотрит
			places.sort((a, b) -> Double.compare(aside(target, b), aside(target, a)));
		}
		Plot.Scheme scheme = Memory.of(level).scheme;
		if (!watched && scheme.plot == Plot.WINDOW && scheme.on(target.getUUID())) {
			// приучает: всегда одно и то же окно
			House.Opening same = places.stream().filter(p -> p.pos().equals(scheme.spot)).findFirst()
					.orElseGet(() -> places.stream().filter(p -> p.kind() == House.Kind.WINDOW).findFirst().orElse(null));
			if (same != null) {
				scheme.spot = same.pos();
				return new KnockAct(level, target, same, bold);
			}
		}
		int i = watched ? 0 : Math.min(places.size() - 1, (int) Math.abs(level.random.nextGaussian() * 2));
		return new KnockAct(level, target, places.get(i), bold);
	}

	private static double aside(ServerPlayer player, House.Opening place) {
		return player.getViewVector(1).dot(place.center().subtract(player.getEyePosition()).normalize());
	}

	@Override
	protected boolean listens() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return stand;
	}

	@Override
	protected void run() {
		if (outside()) {
			foiled("вышли к нему");
			scared(.35f);
			leave(Intruder.RUN);
			return;
		}
		if (target.position().distanceTo(place.center()) > 48 && Sight.nearest(level, me.position()) > 42 && !Sight.anyoneSees(level, me.position())) {
			leave(Intruder.CREEP);
			return;
		}
		if (place.shut(level)) {
			// ставни захлопнули перед ним: если уже стоял рядом, один глухой удар по дереву - и уходит
			if (stage != Stage.GO) {
				foiled("закрыли ставни");
				sound(IntruderSounds.KNOCK_WOOD, place.center().add(Vec3.atLowerCornerOf(place.out().getNormal())), 1.3f, .7f);
				wake();
				scared(.35f);
				if (random.nextInt(5) < 3) {
					follow(random.nextBoolean() ? RoofAct.ID : ID);      // не пустили здесь - пробует другое окно или крышу
					return;
				}
			}
			leave(Intruder.CREEP);
			return;
		}
		// закрытая дверь не даёт ничего увидеть, поэтому у двери ждёт только приоткрытой
		if ((stage == Stage.LURK || stage == Stage.DOOR && ajar) && bait()) {
			return;
		}
		switch (stage) {
			case LURK -> {
				// стукнул и пропал: прижался к стене сбоку. В стекле пусто, тихо - человек сам идёт смотреть
				me.turnTo(place.facing(me.position()), 30);
				me.look(place.center(), 30);
				me.bend(.85f);
				me.face(0, 0);
				me.shuffle(beside, .8);
				if (at > 20 * 14) {
					leave(Intruder.CREEP);
				}
			}
			case POUNCE -> {
				// не выглянул, а ударил в стекло всем лицом сбоку
				me.turnTo(target.position(), 90);
				me.look(target.getEyePosition(), 90);
				me.shuffle(stand, 1.2);
				me.bend(place.kind() == House.Kind.DOOR ? Intruder.EyeHeight.bendFor(target.getEyeY() - place.floor()) : bend);
				me.face(1, at < 8 ? .35f : -.35f);
				if (at > 22) {       // исчезает, пока у человека темно в глазах
					to(Stage.GONE, 0);
				}
			}
			case GONE -> {
				// и так же рывком нет: пустое окно страшнее лица в нём
				me.face(0, 0);
				me.bend(.85f);
				me.shuffle(beside != null ? beside : stand, 1.2);
				if (at > 10) {
					if (Memory.of(level).phase(level) >= 2) {
						follow(BurstAct.ID);      // секунда тишины - и дверь с грохотом настежь
					} else {
						leave(Intruder.RUN);
					}
				}
			}
			case GO -> {
				me.look(place.center(), 10);
				boolean close = me.position().distanceTo(stand) < 14;
				if (close) {
					me.getNavigation().setSpeedModifier(Intruder.CREEP);
				}
				if (sneak(stand, close ? Intruder.CREEP : Intruder.WALK, .9)) {
					to(Stage.WAIT, 30 + random.nextInt(80));
				}
			}
			case WAIT -> {
				// пока в окно смотрят, стоит за стеной сбоку от него; потом слушает, приложив ухо
				boolean seen = place.kind() == House.Kind.WINDOW && watched();
				aside = seen && looked < gaze;
				hold();
				me.bend(seen && beside == null ? 1 : bend);
				listen(!seen && at > 12 && at < wait - 8);
				if (seen && looked == 3) {
					sting(watcher(18));
				}
				if (seen && ++looked > gaze) {
					// насмотрелся в ответ и ускользает
					scared(.45f);
					leave(random.nextInt(3) == 0 ? Intruder.RUN : Intruder.CREEP);
				} else if (!seen && at > wait && flat() < .3) {
					// у двери место - её нижняя половина, а стучат по верхней
					me.raiseHand((float) (place.pos().getY() + (place.kind() == House.Kind.DOOR ? 1.55 : .5) - me.getY()));
					taps = glass() ? 3 + random.nextInt(3) : 2 + random.nextInt(3);
					nextTap = 17;
					to(Stage.KNOCK, 0);
				}
				if (at > 500) {
					fail();
				}
			}
			case KNOCK -> {
				hold();
				if (at == nextTap - 2 && taps > 0) {
					me.tap();       // замах: ногти коснутся стекла через две десятых секунды, вместе со звуком
				}
				if (at < nextTap) {
					return;
				}
				if (taps > 0) {
					knock();
				}
				if (--taps > 0) {
					nextTap = at + (glass() ? 4 : 5 + random.nextInt(9));      // в окно стучит дробно, как в записи
				} else if (taps == 0) {
					nextTap = at + 9;
				} else {
					me.raiseHand(0);
					scared(.25f);
					after();
				}
			}
			case AFTER -> {
				aside = beside != null && at > 8;
				hold();
				// отнял руку, замер, отошёл за край окна, слушает и только потом уходит
				if (at == 14) {
					me.face(0, 0);
				}
				if (place.kind() == House.Kind.WINDOW && beside == null && at > 8) {
					me.bend(1);
				} else {
					listen(at > 16 && at < wait - 10);
				}
				if (at % 10 == 0) {
					me.breathe(level);
				}
				if (at > wait) {
					leave(Intruder.CREEP);
				}
			}
			case FACE -> {
				aside = false;
				hold();
				me.press(flat() < .3 ? (float) (place.pos().getY() - me.getY()) : 0);
				me.bend(bend);
				me.look(eyesOf(), 5);
				me.face(Math.min(.5f, at * .01f), at > 26 ? .18f : 0);
				if (at % 14 == 0) {
					me.breathe(level);
				}
				if (watcher(16) != null) {
					looked++;
				}
				if (looked > wait) {
					scared(.45f);
					// увидели: ещё миг смотрит в ответ и проваливается вниз
					to(Stage.AFTER, 50);
				} else if (at > 260) {
					leave(Intruder.CREEP);
				}
			}
			case DOOR -> {
				hold();
				if (at == 20 || at == 34) {
					me.tap();
					sound(IntruderSounds.HANDLE, place.center(), .8f, .7f + random.nextFloat() * .15f);
				}
				if (at == 44) {
					me.raiseHand(0);
				}
				if (at == 70) {
					boolean near = target.position().distanceTo(place.center()) < 4;
					if (!near && !watched() && SlowDoors.open(level, place.pos(), me, SLOW)) {
						scared(.3f);
						ajar = true;
					}
				}
				if (ajar) {
					// дверь ползёт сама, а он стоит в проёме и слушает темноту
					me.look(eyesOf(), 4);
					me.face(0, at > 90 ? .2f : 0);
					if (at > 100 && watched()) {
						scared(.4f);
						leave(Intruder.CREEP);
						return;
					}
				}
				if (at == (ajar ? 190 : 104)) {
					leave(Intruder.CREEP);
				}
			}
		}
	}

	/**
	 * Затих, а человек сам подошёл и смотрит в это окно или щель двери - тут он и бьёт в лицо. Ждёт этого, а не выскакивает по таймеру.
	 */
	private boolean bait() {
		double reach = place.kind() == House.Kind.DOOR ? 3.2 : 3.4;
		if (!fresh(target) || target.position().distanceTo(place.center()) > reach || me.position().distanceTo(stand) > 2.4
				|| !Sight.looks(target, place.center().add(0, place.kind() == House.Kind.DOOR ? .5 : 0, 0), 42)) {
			peered = 0;
			return false;
		}
		if (++peered < 14) {
			return false;      // даёт убедиться, что там пусто
		}
		to(Stage.POUNCE, 0);
		me.raiseHand(0);
		me.press(0);
		me.face(1, .15f);
		sound(glass() ? IntruderSounds.KNOCK_GLASS : IntruderSounds.KNOCK_WOOD, place.center(), 1.6f, .8f);
		jumpscare(target, 0);
		scared(.6f);
		return true;
	}

	private void after() {
		int roll = random.nextInt(100);
		looked = 0;
		if (place.kind() == House.Kind.DOOR && roll < 45) {
			me.raiseHand(1.1f);
			to(Stage.DOOR, 0);
		} else if (place.kind() == House.Kind.WINDOW && beside != null && fresh(target) && (bold || roll < 70)) {
			to(Stage.LURK, 0);
		} else if (place.kind() == House.Kind.WINDOW && bold && roll < 55) {
			to(Stage.FACE, 10 + random.nextInt(16));
		} else {
			to(Stage.AFTER, 60 + random.nextInt(120));
		}
	}

	private void knock() {
		wake();
		SoundType type = level.getBlockState(place.pos()).getSoundType();
		var sound = glass() ? IntruderSounds.KNOCK_GLASS : type == SoundType.METAL ? IntruderSounds.KNOCK_IRON : IntruderSounds.KNOCK_WOOD;
		sound(sound, place.center(), 1.2f, .96f + random.nextFloat() * .08f);
	}

	private boolean glass() {
		return level.getBlockState(place.pos()).getSoundType() == SoundType.GLASS;
	}

	private void hold() {
		if (aside && beside != null) {
			me.turnTo(place.facing(me.position()), 10);
			me.look(place.center(), 8);
			me.shuffle(beside, .08);
			return;
		}
		me.turnTo(beside == null ? place.center() : place.facing(me.position()), 8);
		me.look(place.center(), 8);
		me.shuffle(stand, .09);
	}

	private double flat() {
		return me.position().subtract(stand).horizontalDistance();
	}

	/** Голова набок, ухом к двери */
	private void listen(boolean on) {
		me.face(0, on ? .38f : 0);
		if (on) {
			me.look(place.center().add(Vec3.atLowerCornerOf(place.out().getClockWise().getNormal()).scale(1.1)), 5);
		}
	}

	private Vec3 eyesOf() {
		Vec3 where = me.senses().of(target).where;
		return where == null ? place.center() : where.add(0, 1.5, 0);
	}

	private boolean watched() {
		for (Player player : level.players()) {
			if (Sight.looks(player, place.center().add(Vec3.atLowerCornerOf(place.out().getNormal()).scale(.6)), 28)) {
				return true;
			}
		}
		return false;
	}

	/** Кто-то вышел на улицу и он это заметил */
	private boolean outside() {
		for (Player player : level.players()) {
			Senses.Trace trace = me.senses().of(player);
			if (trace.where != null && level.getGameTime() - trace.when < 20 && trace.where.distanceTo(me.position()) < 14) {
				Vec3 out = trace.where.subtract(place.center());
				if (out.x * place.out().getStepX() + out.z * place.out().getStepZ() > .6) {
					return true;
				}
			}
		}
		return false;
	}

	private void to(Stage stage, int wait) {
		if (stage != Stage.FACE) {
			me.press(0);
		}
		this.stage = stage;
		this.wait = wait;
		next();
	}
}
