package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Vigil;

/**
 * Не приняли за своего. До рассвета стоит в стороне и смотрит на окна: ближе не подходит, не стучит и не нападает.
 * Пошли к нему - отступает сразу и в эту ночь уже не возвращается.
 */
public final class OutcastAct extends Act {
	public static final String ID = "outcast";
	/** Ближе этого не подпускает; по дороге к месту обойти может и ближе */
	private static final double KEEPS = 10, PASSES = 5;
	private final Vec3 spot, windows;
	private boolean stands;

	private OutcastAct(Stage s, Vec3 spot, Vec3 windows) {
		super(ID, s.level(), s.target());
		settled();     // даже на отходе не бросается на подошедшего
		this.spot = spot;
		this.windows = windows;
	}

	static OutcastAct plan(Stage s) {
		if (Memory.of(s.level()).gone(s.level()) || s.underground()) {
			return null;
		}
		Vec3 windows = s.inside() ? s.house().bounds.getCenter() : s.target().getEyePosition();
		// под вышкой стоит на земле, а не вровень с окнами
		Vec3 around = s.inside() && StairsAct.tower(s) ? new Vec3(windows.x, StairsAct.ground(s), windows.z) : s.target().position();
		Vec3 eye = s.target().getEyePosition();
		Vec3 spot = Stage.spot(s.level(), around, 17, 28, p -> Sight.nearest(s.level(), p) < 15 ? 0
				: (Sight.figure(s.level(), eye, p) ? 3 : .2) + (s.level().canSeeSky(BlockPos.containing(p).above(3)) ? 1 : 0) + s.random().nextDouble());
		return spot == null ? null : new OutcastAct(s, spot, windows);
	}

	@Override
	protected boolean posing() {
		return true;
	}

	/** Стоит под окнами у всех: ушёл один - остальные его всё ещё видят */
	@Override
	protected boolean shared() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return spot;
	}

	@Override
	protected void run() {
		if (Night.daylight(level.getDayTime()) > .35f && stands) {
			leave(Intruder.WALK);
			return;
		}
		if (Sight.nearest(level, me.position()) < (stands ? KEEPS : PASSES)) {
			scared(.3f);
			leave(Intruder.RUN);
			return;
		}
		if (!stands) {
			stands = sneak(spot, Intruder.WALK, 1.2, true);
			if (at > 20 * 60) {
				fail();
			} else if (stands) {
				Vigil.of(level.getServer()).stood();
				next();
			}
			return;
		}
		hold(spot);
		me.turnTo(windows, 5);
		me.look(windows, 5);
		if (at == 20 * 8) {
			scared(.2f);
		}
		// руки вдоль тела, голова понемногу клонится: он ждёт, что передумают
		me.face(0, at % 900 > 500 ? .22f : 0);
	}

	boolean stands() {
		return stands;
	}
}
