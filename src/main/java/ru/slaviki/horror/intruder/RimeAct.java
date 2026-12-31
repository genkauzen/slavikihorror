package ru.slaviki.horror.intruder;

import ru.slaviki.horror.night.Frost;
import ru.slaviki.horror.night.Panes;

/**
 * Стекло замёрзло. На инее проступает тёплая ладонь, потом вторая, выше, чем достанет человек. Потом круг напротив лица, и в нём он. Или никого.
 * Приёмы: ожидание сильнее удара; почти правильно.
 */
public final class RimeAct extends WindowAct {
	public static final String ID = "rime";
	private static final int FIRST = 20, SECOND = 150, THIRD = 290;
	private final boolean comes;
	private int seen;
	private boolean opened;

	private RimeAct(Stage s, House.Opening place) {
		super(ID, s, place);
		comes = s.bold() ? random.nextInt(3) > 0 : random.nextInt(3) == 0;
	}

	private static boolean frozen(Stage s, House.Opening o) {
		return Frost.on(s.level(), o.pos(), s.level().getBlockState(o.pos()));
	}

	static double weight(Stage s) {
		return s.inside() && s.night() && window(s, 9, o -> frozen(s, o)) != null ? 1.1 * Math.max(.45, s.drawn()) : 0;
	}

	static RimeAct plan(Stage s) {
		House.Opening place = window(s, 12, o -> frozen(s, o));
		return place == null ? null : new RimeAct(s, place);
	}

	/** Протёрли сами: теперь видно */
	private boolean clear() {
		return !Frost.on(level, place.pos(), level.getBlockState(place.pos()));
	}

	@Override
	protected boolean shows() {
		return opened;
	}

	@Override
	protected boolean cue() {
		return at > 40;
	}

	@Override
	protected void play() {
		double sill = place.pos().getY();
		double low = sill + .22, high = top() + .42;
		if (!opened && clear()) {
			opened = true;       // рукавом протёрли сами, а он всё это время стоял там
			seen = 0;
		}
		if (opened) {
			me.raiseHand(0);
			front(0, .12);
			me.look(target.getEyePosition(), 7);
			if (watcher(22) != null || watched(24)) {
				if (++seen == 4) {
					sting(watcher(22) == null ? target : watcher(22));
					scared(.5f);
				}
				me.face(Math.min(.25f, Math.max(0, seen - 10) * .012f), 0);
			}
			if (seen > 42 || at > THIRD + 240) {
				off();
			}
			return;
		}
		front(at < SECOND ? -.12 : .1, .08);
		me.look(place.center(), 6);
		if (at == FIRST) {
			me.raiseHand((float) (low - me.getY()));
			Panes.melt(level, place.pos(), place.out(), -.24, low, true, 70, 420);
			wake();
			scared(.1f);
		}
		if (at == SECOND) {
			me.raiseHand((float) (high - me.getY()));
			Panes.melt(level, place.pos(), place.out(), .2, high, true, 70, 420);
			scared(.2f);
		}
		if (at == THIRD - 30) {
			me.raiseHand(0);
			if (!comes) {
				off();      // больше ничего. Ладони затянет, и никто не узнает, был ли он там
			}
		}
		if (at == THIRD) {
			Panes.melt(level, place.pos(), place.out(), 0, sill + .5, false, 60, 200);
		}
		if (at > THIRD + 60) {
			opened = true;
		}
	}

	/** Верхнее стекло этого окна: вторая ладонь ложится выше человеческого роста, если есть куда */
	private double top() {
		int up = 0;
		while (up < 2 && Frost.glass(level.getBlockState(place.pos().above(up + 1)))) {
			up++;
		}
		return place.pos().getY() + up;
	}
}
