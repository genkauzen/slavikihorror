package ru.slaviki.horror.intruder;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Общее у сцен за стеклом: подошёл вдоль стены, выждал, сыграл, уплыл за край окна.
 * Человек всегда может вмешаться: закрыть ставни, погасить свет, подойти вплотную, выйти на улицу. На каждое у него есть ответ.
 */
abstract class WindowAct extends Act {
	private enum Phase { COME, WAIT, PLAY, FACE, DARK, OFF }

	protected final House house;
	protected final House.Opening place;
	/** Перед стеклом и у стены сбоку, где изнутри его не видно */
	protected final Vec3 stand, beside;
	/** Вдоль окна и внутрь комнаты */
	protected final Vec3 along, in;
	/** Докуда вдоль окна тянется стекло от середины: влево и вправо */
	protected final double left, right;
	protected final float bend;
	private Phase phase = Phase.COME;
	private boolean lit;
	private int close, total;

	protected WindowAct(String id, Stage s, House.Opening place) {
		super(id, s.level(), s.target());
		this.place = place;
		house = s.house();
		stand = place.stand(level, 1.5);
		beside = place.beside(level, 1.5);
		along = Vec3.atLowerCornerOf(place.out().getClockWise().getNormal());
		in = Vec3.atLowerCornerOf(place.out().getNormal()).scale(-1);
		bend = Intruder.EyeHeight.bendFor(place.pos().getY() + .5 - place.floor());
		right = span(place.out().getClockWise());
		left = span(place.out().getCounterClockWise());
	}

	private double span(Direction side) {
		int blocks = 0;
		while (blocks < 3 && Sight.seeThrough(level.getBlockState(place.pos().relative(side, blocks + 1)))) {
			blocks++;
		}
		return blocks + .28;
	}

	/** Окно рядом с человеком, сбоку от которого можно спрятаться. null - такого нет */
	static House.Opening window(Stage s, double reach, Predicate<House.Opening> fits) {
		if (s.house() == null || !s.force() && StairsAct.tower(s)) {
			return null;
		}
		List<House.Opening> all = s.house().open(s.level()).stream().filter(o -> o.kind() == House.Kind.WINDOW && o.center().distanceTo(s.target().position()) < reach
				&& fits.test(o) && o.beside(s.level(), 1.5) != null).sorted(java.util.Comparator.comparingDouble(o -> o.center().distanceTo(s.target().position()))).toList();
		return all.isEmpty() ? null : all.get(Math.min(all.size() - 1, (int) Math.abs(s.random().nextGaussian())));
	}

	/** Пора ли начинать: он стоит за стеной и ждёт */
	protected abstract boolean cue();

	/** Сама сцена, каждый тик */
	protected abstract void play();

	/** Сцену оборвали: вернуть всё, как было. Зовут и дважды, и до начала */
	protected void broken() {
	}

	@Override
	protected final void undo() {
		broken();
	}

	@Override
	protected void leave(double pace) {
		broken();
		super.leave(pace);
	}

	/** Видно ли его сейчас сквозь стекло: если нет, подошедшего он не встречает */
	protected boolean shows() {
		return true;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	protected boolean listens() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return beside;
	}

	@Override
	protected final void run() {
		if (phase == Phase.OFF) {
			rest();
			me.shuffle(beside, .09);
			me.bend(at > 24 ? 0 : bend);
			if (at > 34) {
				leave(Intruder.CREEP);
			}
			return;
		}
		if (phase != Phase.COME && ++total > 20 * 90) {
			off();
			return;
		}
		if (place.shut(level)) {
			if (phase != Phase.COME) {
				foiled("закрыли ставни");
				broken();
				rest();
				sound(IntruderSounds.KNOCK_WOOD, place.center(), 1.2f, .7f);      // ставни захлопнули перед ним: один глухой удар
				wake();
				scared(.3f);
			}
			leave(Intruder.CREEP);
			return;
		}
		if (phase != Phase.COME && met()) {
			foiled("вышли к нему");
			broken();
			rest();
			scared(.35f);
			leave(Intruder.RUN);
			return;
		}
		switch (phase) {
			case COME -> {
				me.look(place.center(), 10);
				if (sneak(beside, me.position().distanceTo(beside) < 14 ? Intruder.CREEP : Intruder.WALK, .9)) {
					lit = house.glow(level) > 0;
					to(Phase.WAIT);
				}
			}
			case WAIT -> {
				wall();
				if (cue()) {
					to(Phase.PLAY);
				} else if (at > 20 * 45) {
					leave(Intruder.CREEP);
				}
			}
			case PLAY -> {
				if (lit && at % 10 == 0 && house.glow(level) == 0) {
					broken();
					to(Phase.DARK);
					return;
				}
				ServerPlayer near = nearest();
				close = near != null && shows() ? close + 1 : 0;
				if (close > 10) {
					broken();
					to(Phase.FACE);
					return;
				}
				play();
			}
			case FACE -> {
				// подошли вплотную: не отпрянул. Кладёт ладонь на стекло напротив и медленно приоткрывает рот
				ServerPlayer near = nearest();
				me.raiseHand(0);
				front(0, .12);
				me.press((float) (place.pos().getY() - me.getY()));
				me.look(near == null ? target.getEyePosition() : near.getEyePosition(), 6);
				me.face(Math.min(.3f, Math.max(0, at - 14) * .012f), 0);
				if (at == 12) {
					sting(near == null ? target : near);
					scared(.45f);
				}
				if (at > 60 || near == null && at > 26) {
					off();
				}
			}
			case DARK -> {
				// свет погас, и теперь видно его, а ему темно: водит лицом по стеклу и слушает
				me.raiseHand(0);
				front(0, .1);
				me.press(at > 16 ? (float) (place.pos().getY() - me.getY()) : 0);
				Vec3 sweep = place.center().add(in.scale(3)).add(along.scale(Math.sin(at * .045) * 2.6));
				me.look(sweep, 4);
				me.face(0, .16f * (float) Math.sin(at * .045));
				Player seen = at > 20 ? watcher(20) : null;
				if (at == 24) {
					scared(.25f);
				}
				if (seen != null && at % 20 == 0) {
					sting(seen);
				}
				if (at == 95) {
					me.press(0);
					me.raiseHand((float) (place.pos().getY() + .5 - me.getY()));
				}
				if (at == 112) {
					me.tap();
				}
				if (at == 114) {
					sound(IntruderSounds.KNOCK_GLASS, place.center(), .9f, 1);
					wake();
				}
				if (at > 130) {
					off();
				}
			}
			default -> {
			}
		}
	}

	private void to(Phase next) {
		phase = next;
		next();
	}

	/** Уплывает за край окна и уходит */
	protected final void off() {
		rest();
		to(Phase.OFF);
	}

	private void rest() {
		me.press(0);
		me.raiseHand(0);
		me.face(0, 0);
	}

	/** Стоит за стеной сбоку: внутрь не попадает ни плечо, ни волос */
	protected final void wall() {
		me.turnTo(place.facing(me.position()), 12);
		hold(beside);
		me.bend(0);
		me.look(place.center(), 9);
	}

	/** Стоит перед стеклом со сдвигом вдоль него. true - на месте */
	protected final boolean front(double side, double pace) {
		Vec3 spot = stand.add(along.scale(Math.max(-left, Math.min(right, side))));
		me.getNavigation().stop();
		me.shuffle(spot, pace);
		me.turnTo(place.facing(me.position()), 12);
		me.bend(bend);
		return me.position().subtract(spot).horizontalDistance() < .12;
	}

	/** Где человек вдоль окна, если смотреть снаружи */
	protected final double side(Vec3 at) {
		return at.subtract(place.center()).dot(along);
	}

	/** Смотрит ли человек в это окно */
	protected final boolean looks(Player player, double angle) {
		return Sight.looks(player, place.center(), angle);
	}

	protected final boolean watched(double angle) {
		return level.players().stream().anyMatch(p -> !p.isSpectator() && looks(p, angle));
	}

	/** Кто внутри подошёл к стеклу вплотную */
	private ServerPlayer nearest() {
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && house.contains(player.blockPosition()) && player.getEyePosition().distanceTo(place.center()) < 1.75) {
				return player;
			}
		}
		return null;
	}

	/** Кто-то вышел на улицу, и он это заметил */
	private boolean met() {
		for (Player player : level.players()) {
			Senses.Trace trace = me.senses().of(player);
			if (!player.isSpectator() && trace.where != null && level.getGameTime() - trace.when < 20 && trace.where.distanceTo(me.position()) < 14
					&& trace.where.subtract(place.center()).dot(in) < -.6) {
				return true;
			}
		}
		return false;
	}

	/** Один стук ногтем по стеклу. Звать с одним и тем же n: замах, через две десятых удар */
	protected final void nail(int n, float volume) {
		if (n == 0) {
			me.tap();
		} else if (n == 2) {
			sound(IntruderSounds.KNOCK_GLASS, place.center(), volume, .96f + random.nextFloat() * .08f);
			wake();
		}
	}
}
