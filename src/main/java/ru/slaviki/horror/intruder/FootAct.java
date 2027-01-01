package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.story.StoryInit;

/**
 * Стоит на снегу у подножия вышки, не шевелится, лицо поднято к окнам: спуститься незамеченным нельзя. Заметили и отвели взгляд - внизу никого,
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
	/** Не дальше от ступеней */
	private static final double FAR = 22;

	private final BlockPos hatch;
	private final Vec3 foot, steps;
	private boolean stands;
	private int looked, turned, blink;

	private FootAct(Stage s, BlockPos hatch, Vec3 foot, Vec3 steps) {
		super(ID, s.level(), s.target());
		this.hatch = hatch;
		this.foot = foot;
		this.steps = steps;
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
		// у самых ступеней его закрывает настил: с мостика землю видно только поодаль, туда он и выходит
		Vec3 steps = stairs.stage(), open = null;
		List<Vec3> rail = rail(s);
		for (int i = 0; i < 3 && open == null; i++) {
			open = Stage.spot(s.level(), steps, 2, FAR, p -> Math.abs(p.y - steps.y) > 5 ? 0 : seen(s.level(), rail, p) * (1.4 - p.distanceTo(steps) / FAR) * shows(s, p));
		}
		return new FootAct(s, stairs.hatch(), open == null ? steps : open, steps);
	}

	/** Со скольких краёв мостика его видно в рост */
	private static long seen(Level level, List<Vec3> rail, Vec3 spot) {
		return rail.stream().filter(eye -> Sight.clear(level, eye, spot.add(0, 2.7, 0), 1) && Sight.clear(level, eye, spot.add(0, 1, 0), 1)).count();
	}

	/** Тёмное на белом видно с любой высоты, в тени под лестницей его не заметят */
	private static double shows(Stage s, Vec3 spot) {
		BlockPos at = BlockPos.containing(spot);
		int white = 0;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 0, 1))) {
			white += s.level().getBlockState(pos).is(net.minecraft.tags.BlockTags.SNOW) ? 1 : 0;
		}
		return (s.level().canSeeSky(at.above(3)) ? 1 : .25) * (.4 + Math.min(6, white) * .2);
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

	/** Для тестов: видно ли место с мостика */
	boolean shows(Stage s) {
		return seen(level, rail(s), foot) > 0;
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
		return who.distanceTo(me) < NEAR || who.position().distanceTo(steps) < 4;
	}
}
