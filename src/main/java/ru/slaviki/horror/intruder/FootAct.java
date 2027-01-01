package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.story.StoryInit;

/**
 * Стоит у нижней ступени вышки, не шевелится, лицо поднято к окнам: спуститься мимо него нельзя. Заметили и отвели взгляд - внизу никого,
 * только два следа. Смотрят слишком долго - ставит ногу на ступень и идёт наверх ({@link StairsAct}).
 * Охотнее приходит к тому часу, когда человек обычно спускается.
 */
public final class FootAct extends Act {
	public static final String ID = "foot";
	/** Столько тиков надо смотреть, чтобы разглядеть, и столько, чтобы он принял это за приглашение */
	private static final int SEEN = 8, STARED = 20 * 7;
	private static final int STANDS = 20 * 75;
	/** Спустились так близко по лестнице */
	private static final double NEAR = 9;

	private final BlockPos hatch;
	private final Vec3 foot;
	private boolean stands;
	private int looked, turned, blink;

	private FootAct(Stage s, BlockPos hatch, Vec3 foot) {
		super(ID, s.level(), s.target());
		this.hatch = hatch;
		this.foot = foot;
		blink = 8 + random.nextInt(9);
	}

	static double weight(Stage s) {
		if (!s.inside() || !s.night() || !StairsAct.tower(s)) {
			return 0;
		}
		return (.5 + .5 * s.drawn()) * (1 + 2.5 * s.person().due(s.level().getDayTime()));
	}

	static FootAct plan(Stage s) {
		StairsAct stairs = StairsAct.plan(s);
		if (stairs == null) {
			return null;
		}
		// под настилом его сверху не увидеть: выходит на пару шагов туда, куда смотрят окна и мостик
		Vec3 foot = stairs.stage();
		List<Vec3> rail = rail(s);
		Vec3 open = Stage.spot(s.level(), foot, 1, 10, p -> Math.abs(p.y - foot.y) > 2.5 ? 0
				: rail.stream().filter(eye -> Sight.clear(s.level(), eye, p.add(0, 2.7, 0), 1)).count() * (1.3 - p.distanceTo(foot) / 10));
		return new FootAct(s, stairs.hatch(), open == null ? foot : open);
	}

	/** Откуда человек смотрит вниз: край мостика напротив каждого окна и двери, глаза над перилами */
	private static List<Vec3> rail(Stage s) {
		List<Vec3> eyes = new ArrayList<>();
		for (House.Opening one : s.house().openings) {
			double out = 1;
			while (out < 6 && Sight.standable(s.level(), BlockPos.containing(one.stand(out + 1)))) {
				out++;
			}
			eyes.add(one.stand(out + .4).add(0, 1.62, 0));
		}
		return eyes;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	protected boolean shared() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return foot;
	}

	/** Для тестов и съёмки */
	boolean stands() {
		return stands;
	}

	@Override
	protected void run() {
		if (!stands) {
			me.steps(Intruder.Steps.SILENT);
			if (sneak(foot, me.position().distanceTo(foot) < 10 ? Intruder.CREEP : Intruder.WALK, .9, true)) {
				stands = true;
				next();
			} else if (at > 20 * 60) {
				fail();
			}
			return;
		}
		hold(foot);
		ServerPlayer one = nearest();
		if (one == null) {
			leave(Intruder.CREEP);
			return;
		}
		me.turnTo(one.position(), 5);
		me.look(one.getY() - me.getY() > 4 ? one.getEyePosition() : Vec3.atCenterOf(hatch), 5);
		if (at == 20 * 22 && looked == 0) {
			// вышка отзывается на руку, и кто-нибудь выглянет
			level.playSound(null, BlockPos.containing(foot).above(3), StoryInit.MAST, SoundSource.BLOCKS, 1.3f, .8f);
		}
		if (down(one)) {
			scared(.4f);
			if (Memory.of(level).phase(level) > 2 && !Memory.of(level).peaceful(level) && random.nextInt(3) > 0) {
				follow(HuntAct.ID);
			} else {
				leave(Intruder.CREEP);      // не торопясь: он никуда не опоздает
			}
			return;
		}
		boolean seen = level.players().stream().anyMatch(p -> !p.isSpectator() && p.isAlive() && Sight.looks(p, me.position().add(0, 2, 0), 26) && Sight.figure(level, p.getEyePosition(), me.position()));
		if (seen) {
			looked++;
			turned = 0;
			if (looked == SEEN) {
				scared(.35f);
			}
			if (looked > STARED) {
				boolean open = level.getBlockState(hatch).getBlock() instanceof HatchBlock && level.getBlockState(hatch).getValue(HatchBlock.OPEN);
				follow(open ? GalleryAct.ID : StairsAct.ID);
			}
		} else if (looked >= SEEN && ++turned > blink && !Sight.anyoneSees(level, me.position())) {
			ends("отвернулись");
			me.discard();
		} else if (at > STANDS) {
			leave(Intruder.CREEP);
		}
	}

	private ServerPlayer nearest() {
		return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && p.distanceTo(me) < 64).min((a, b) -> Double.compare(a.distanceToSqr(me), b.distanceToSqr(me))).orElse(null);
	}

	/** Спускается к нему */
	private boolean down(ServerPlayer who) {
		return who.distanceTo(me) < NEAR;
	}
}
