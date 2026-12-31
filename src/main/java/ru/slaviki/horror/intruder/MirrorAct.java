package ru.slaviki.horror.intruder;

import net.minecraft.world.entity.player.Player;

/** Ждёт сбоку от окна и выглядывает с улицы, когда человек отводит взгляд. */
public final class MirrorAct extends WindowAct {
	public static final String ID = "mirror";
	private static final int SHOWS = 20 * 3;
	private int gaze, seen;
	private boolean out;

	private MirrorAct(Stage s, House.Opening place) {
		super(ID, s, place);
	}

	static double weight(Stage s) {
		return s.inside() && s.night() && s.house().glow(s.level()) >= 1 && window(s, 8, o -> EchoAct.clear(s, o)) != null ? .8 * s.drawn() : 0;
	}

	static MirrorAct plan(Stage s) {
		House.Opening place = window(s, 12, o -> EchoAct.clear(s, o));
		return place == null ? null : new MirrorAct(s, place);
	}

	private boolean ready() {
		double away = target.getEyePosition().distanceTo(place.center());
		return house.contains(target.blockPosition()) && away > 2 && away < 8 && looks(target, 28) && house.glow(level) > 0;
	}

	@Override
	protected boolean cue() {
		gaze = ready() ? gaze + 1 : 0;
		return gaze > 14;
	}

	@Override
	protected boolean shows() {
		return out;
	}

	@Override
	protected void play() {
		if (!out) {
			wall();
			boolean turned = !looks(target, 70);
			if (at == 40 && !turned) {
				scared(.2f);
			}
			if (turned && at > 6 || at > SHOWS) {
				out = true;
				next();
			}
			return;
		}
		// обернулся в пустую комнату. За эти полсекунды он встаёт за стекло
		front(0, at < 14 && !looks(target, 60) ? .32 : .055);
		me.press(at > 10 ? (float) (place.pos().getY() - me.getY()) : 0);
		me.look(target.getEyePosition(), 12);
		Player who = at > 6 ? watcher(26) : null;
		if (who != null && ++seen == 3) {
			sting(who);
			scared(.6f);
		}
		me.face(Math.min(.35f, Math.max(0, seen - 8) * .02f), 0);
		if (seen > 34 || at > 20 * 16) {
			off();
		}
	}
}
