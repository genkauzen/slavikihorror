package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Под снегом: в заносе на дороге лежит человеческая фигура. Разгребли - это тулуп, пустой. А иногда в тулупе кто-то есть.
 * Если внутри пусто, сам он стоит за деревьями и смотрит, как его тулуп поднимают.
 * Приёмы: почти правильно; повтор, который однажды кончается иначе.
 */
public final class DriftAct extends Act {
	public static final String ID = "drift";
	private static final int WAITS = 20 * 60 * 4;

	private enum Part { COME, WAIT, UP }

	private final BlockPos head;
	private final Direction facing;
	private final Vec3 cover;
	/** Он сам и лежит под снегом */
	private final boolean within;
	private Part part = Part.COME;
	private boolean laid, dug, noticed;

	private DriftAct(Stage s, BlockPos head, Direction facing, Vec3 cover, boolean within) {
		super(ID, s.level(), s.target());
		this.head = head;
		this.facing = facing;
		this.cover = cover;
		this.within = within;
	}

	static double weight(Stage s) {
		if (s.light() > .5 || s.inside() || Ways.lane(s.target().position(), 4) == null) {
			return 0;
		}
		Roadbook book = Roadbook.of(s.level());
		return book.drift != null && ru.slaviki.horror.park.Atlas.live(s.level(), book.drift) && s.level().getBlockState(book.drift).is(Props.SNOW_FIGURE) ? 0 : 1.2;
	}

	static DriftAct plan(Stage s) {
		return plan(s, s.bold() && s.random().nextInt(3) == 0);
	}

	static DriftAct plan(Stage s, boolean within) {
		Vec3 way = Roadbook.of(s.level()).heading(s.target());
		for (double far : s.force() ? new double[]{60, 46, 34, 24, 16} : new double[]{84, 72, 60, 48, 38}) {
			Ways.Lane lane = Ways.ahead(s.target().position(), way, far);
			if (lane == null) {
				continue;
			}
			// лежит поперёк, у края: одна рука на полотне
			Vec3 at = Ways.ground(s.level(), lane.beside(s.random().nextBoolean() ? 1 : -1, -1));
			Direction facing = Direction.getNearest(-lane.along().z, 0, lane.along().x);
			if (at == null || !DriftBlock.room(s.level(), BlockPos.containing(at), facing) || Sight.anyoneSees(s.level(), at)) {
				continue;
			}
			Vec3 cover = within ? at : Stage.spot(s.level(), at, 14, 24, p -> Ways.lane(p, 3) != null || Sight.anyoneSees(s.level(), p) ? 0 : 1 + s.random().nextDouble());
			if (cover != null) {
				return new DriftAct(s, BlockPos.containing(at), facing, cover, within);
			}
		}
		return null;
	}

	@Override
	public Vec3 stage() {
		return cover;
	}

	@Override
	public List<Vec3> entries() {
		return Ways.edges(level, cover, 14);
	}

	@Override
	protected boolean shared() {
		return true;
	}

	/** Под снегом его ни разглядеть, ни спугнуть */
	@Override
	protected boolean posing() {
		return within && part != Part.COME;
	}

	@Override
	protected boolean pinned() {
		return within && part == Part.WAIT;
	}

	/** Снег разгребли: рукой, лопатой или отвалом */
	static void dug(ServerLevel level, BlockPos head) {
		Director director = Director.of(level.getServer());
		if (director != null && director.body() != null && director.body().act() instanceof DriftAct act && act.head.equals(head)) {
			act.dug = true;
		}
	}

	@Override
	protected void run() {
		me.steps(Intruder.Steps.SILENT);
		if (!laid) {
			if (Sight.anyoneSees(level, Vec3.atBottomCenterOf(head)) || !DriftBlock.room(level, head, facing)) {
				fail();
				return;
			}
			Roadbook book = Roadbook.of(level);
			if (book.drift != null && ru.slaviki.horror.park.Atlas.live(level, book.drift)) {
				DriftBlock.melt(level, book.drift);      // прошлый так никто и не нашёл: замело
			}
			DriftBlock.lay(level, head, facing);
			book.drift = head;
			book.setDirty();
			laid = true;
		}
		ServerPlayer near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).min(java.util.Comparator.comparingDouble(p -> p.position().distanceToSqr(Vec3.atBottomCenterOf(head)))).orElse(null);
		double far = near == null ? 999 : near.position().distanceTo(Vec3.atBottomCenterOf(head));
		if (!noticed && near != null && far < 14 && Sight.looks(near, Vec3.atBottomCenterOf(head).add(0, .4, 0), 20)) {
			noticed = true;
			scared(.15f);
		}
		switch (part) {
			case COME -> {
				if (arriveSoft(cover, Intruder.WALK, 1)) {
					if (within && !Sight.anyoneSees(level, me.position())) {
						me.setInvisible(true);      // лёг и засыпан: до поры это просто занос
						me.moveTo(head.getX() + .5, head.getY(), head.getZ() + .5);
					}
					part = Part.WAIT;
					next();
				} else if (at > 20 * 30) {
					leave(Intruder.CREEP);
				}
			}
			case WAIT -> {
				me.getNavigation().stop();
				if (within) {
					me.bend(1);
					if (dug) {
						rises(near);
					} else if (at > WAITS) {
						unseen("никто не разгрёб");
					}
					return;
				}
				hold(cover);
				me.turnTo(Vec3.atBottomCenterOf(head), 8);
				me.look(near != null && far < 30 ? near.getEyePosition() : Vec3.atBottomCenterOf(head), 5);
				if (dug) {
					ends("подняли тулуп");
					scared(.3f);
					sound(IntruderSounds.FAR, me.position(), 1, 1);
					leave(Intruder.CREEP);
				} else if (cornered(7)) {
					scared(.4f);
					leave(Intruder.RUN);
				} else if (!stared(18) && at > WAITS) {
					ends("прошли мимо");
					leave(Intruder.CREEP);
				}
			}
			case UP -> {
				// встаёт медленно, весь в снегу, и смотрит на того, кто копал
				me.bend(Math.max(0, 1 - at / 26f));
				if (near != null) {
					me.turnTo(near.position(), 14);
					me.look(near.getEyePosition(), 14);
				}
				me.face(Math.min(.5f, at * .02f), 0);
				if (at == 30) {
					boolean hunts = Memory.of(level).phase(level) >= 3 && !Memory.of(level).peaceful(level) && Memory.of(level).evening(level) == Evening.HUNT;
					if (hunts && near != null) {
						prey = near;
						follow(HuntAct.ID);
					} else {
						settled();
						leave(Intruder.RUN);
					}
				}
			}
		}
	}

	private void rises(ServerPlayer near) {
		me.setInvisible(false);
		me.guise(Intruder.Guise.SNOW);
		ends("в тулупе кто-то был");
		scared(.7f);
		sting(near);
		sound(IntruderSounds.RUSH, me.position(), 1.5f, .75f);
		part = Part.UP;
		next();
	}

	/** Вылезает из-под снега, только когда рядом никого: иначе просто остаётся заносом */
	private void unseen(String how) {
		if (!Sight.anyoneSees(level, me.position())) {
			ends(how);
			me.discard();
		}
	}

	@Override
	protected void leave(double pace) {
		me.setInvisible(false);
		super.leave(pace);
	}
}
