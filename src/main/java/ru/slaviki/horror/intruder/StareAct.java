package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.SlowDoors;

/** Т71: проснулся или обернулся, а в проёме напротив кто-то стоит. Ни стука, ни шага. */
public final class StareAct extends Act {
	public static final String ID = "stare";
	private final House.Opening place;
	private final Vec3 stand;
	private final float bend;
	private boolean there;
	private int seen;
	private int waited;
	/** Место у стены сбоку от окна: оттуда выплывает и туда прячется. null - сбоку не встать */
	private final Vec3 beside;
	private boolean shown;
	private boolean leaves;
	private final int impatient;

	private StareAct(Stage s, House.Opening place) {
		super(ID, s.level(), s.target());
		this.place = place;
		boolean door = place.kind() == House.Kind.DOOR;
		// в двери нагнулся под притолоку, в окне лицо по центру стекла
		bend = door ? .8f : Intruder.EyeHeight.bendFor(place.pos().getY() + .5 - place.floor());
		impatient = bend > .6f ? 20 * 9 : 20 * (13 + random.nextInt(9));      // на корточках долго не сидит
		stand = place.stand(s.level(), door ? 1.7 : 1.5);
		beside = door ? null : place.beside(s.level(), 1.5);
	}

	static StareAct plan(Stage s) {
		if (s.house() == null || !s.force() && StairsAct.tower(s)) {
			return null;
		}
		// проём, который виден с места человека: из кровати или от стола
		List<House.Opening> open = s.house().open(s.level()).stream().filter(o -> {
			Vec3 to = o.center().add(0, o.kind() == House.Kind.DOOR ? .9 : 0, 0);
			Vec3 near = to.subtract(Vec3.atLowerCornerOf(o.out().getNormal()).scale(.8));
			return s.target().getEyePosition().distanceTo(to) < 12 && Sight.clear(s.level(), s.target().getEyePosition(), near);
		}).toList();
		return open.isEmpty() ? null : new StareAct(s, open.get(s.random().nextInt(open.size())));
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
		return beside == null ? stand : beside;
	}

	@Override
	protected void run() {
		if (place.shut(level)) {
			if (there) {
				foiled("закрыли ставни");
			}
			leave(Intruder.CREEP);      // ставни закрыли у него перед носом
			return;
		}
		boolean watched = Sight.looks(target, place.center().add(0, .6, 0), 40);
		if (!there) {
			me.look(place.center(), 10);
			if (sneak(stage(), me.position().distanceTo(stand) < 14 ? Intruder.CREEP : Intruder.WALK, .9)) {
				there = true;
				next();
			}
			return;
		}
		if (++waited > 20 * 40) {
			leave(Intruder.CREEP);      // с проёма так и не сводят глаз
			return;
		}
		if (beside != null) {
			// лицом в стену, боком к окну: внутрь не попадает ни плечо, ни волос
			me.turnTo(place.facing(me.position()), 12);
			if (leaves) {
				slide(beside);
				me.press(0);
				me.bend(at > 24 ? 0 : bend);
				if (at > 34) {
					leave(Intruder.CREEP);
				}
				return;
			}
			if (!shown) {
				hold(beside);
				me.bend(0);      // за стеной его не видно и в полный рост
				me.look(place.center(), 9);
				// в окно уставились и не отводят глаз: выплывает прямо на глазах
				if (at > 30 && !watched || at > 20 * 8) {
					shown = true;
					next();
				}
				return;
			}
			slide(stand);
			me.press(at > 26 ? (float) (place.pos().getY() - me.getY()) : 0);
		} else {
			hold(stand);
			me.turnTo(place.center(), 10);
		}
		me.look(me.senses().sees(target) ? target.getEyePosition() : place.center().add(0, .6, 0), 9);
		if (beside == null && seen == 0 && watched && at < 12) {
			me.bend(1);
			next();
			return;
		}
		me.bend(bend);
		BlockState state = level.getBlockState(place.pos());
		if (at == 22 && state.getBlock() instanceof DoorBlock && DoorBlock.isWoodenDoor(state) && !state.getValue(DoorBlock.OPEN)) {
			if (watched) {
				next();     // дождётся, пока отвернутся
				return;
			}
			SlowDoors.open(level, place.pos(), me, 64);
		}
		if (at == 40) {
			wake();
		}
		if (at > 60 && seen == 0) {
			// пока никто не видит, медленно склоняет голову то к одному плечу, то к другому, с долгими остановками
			me.face(0, switch (at / 90 % 4) { case 1 -> .3f; case 3 -> -.3f; default -> 0; });
		}
		if (at > 22 && watcher(18) != null) {
			if (++seen == 3) {
				sting(watcher(18));
			}
			// заметили: не вздрагивает и не прячется, просто смотрит в ответ, и рот медленно приоткрывается
			me.face(Math.max(0, Math.min(.5f, (seen - 12) * .02f)), me.tilt());
		}
		if (seen > 26 + random.nextInt(20)) {
			scared(.55f);
			if (beside != null) {
				leaves = true;      // так же плавно уплывает за край окна
				next();
			} else {
				leave(random.nextBoolean() ? Intruder.RUN : Intruder.CREEP);
			}
		} else if (seen == 0 && at > impatient) {
			// его не замечают: терпение кончается, и он просит внимания сам
			scared(.1f);
			if (random.nextInt(3) > 0) {
				follow(KnockAct.ID);
			} else {
				leaves = beside != null;
				next();
				if (beside == null) {
					leave(Intruder.CREEP);
				}
			}
		} else if (at > 20 * 35) {
			leave(Intruder.CREEP);
		}
	}

	/** Вдоль стены, медленно и ровно */
	private void slide(Vec3 to) {
		me.getNavigation().stop();
		me.shuffle(to, .055);
	}
}
