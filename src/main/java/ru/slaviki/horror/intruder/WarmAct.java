package ru.slaviki.horror.intruder;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Panes;

/**
 * В смертельный мороз он весь в инее, еле идёт и подходит к окнам тёплых домов погреть ладони о стекло. На людей почти не смотрит.
 * Погасили свет - стекло остыло, и он уходит к другому окну. Подошли вплотную - поднимает голову.
 * Приёмы: чудовищу тоже плохо; нарушенная граница дома.
 */
public final class WarmAct extends WindowAct {
	public static final String ID = "warm";
	private static final int STAYS = 20 * 50;
	private int seen;

	private WarmAct(Stage s, House.Opening place) {
		super(ID, s, place);
	}

	static double weight(Stage s) {
		return Wheels.deadly(s.level()) && s.inside() && s.house().glow(s.level()) > 0 && window(s, 12, o -> true) != null ? 3.2 : 0;
	}

	static WarmAct plan(Stage s) {
		House.Opening place = window(s, 16, o -> true);
		return place == null ? null : new WarmAct(s, place);
	}

	@Override
	protected boolean cue() {
		return at > 20;
	}

	@Override
	protected void play() {
		double sill = place.pos().getY();
		front(0, .05);
		me.press((float) (sill - me.getY()));
		if (at > 30) {
			me.raiseHand((float) (sill + .45 - me.getY()));      // вторая ладонь рядом
		}
		if (at == 24) {
			Panes.melt(level, place.pos(), place.out(), -.26, sill + .3, true, 90, STAYS);
		}
		if (at == 44) {
			Panes.melt(level, place.pos(), place.out(), .26, sill + .42, true, 90, STAYS);
			scared(.15f);
		}
		// голова опущена к ладоням, изредка медленно поднимает взгляд на огонь в комнате
		Vec3 fire = place.center().add(in.scale(3));
		me.look(at % 220 > 150 ? fire : place.center().add(0, -.5, 0), 2);
		me.face(0, .07f * (float) Math.sin(at * .6));        // дрожит
		if (at % 50 == 20) {
			me.breathe(level);
		}
		Player who = watcher(24);
		if (who != null && ++seen == 10) {
			scared(.3f);
			sting(who);
		}
		if (at > STAYS) {
			ends("согрелся");
			off();
		}
	}
}
