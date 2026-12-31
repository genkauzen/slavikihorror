package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.trail.Trails;

/**
 * Столбики гаснут по одному: он идёт к вам по тропе и каждый залепляет ладонью. Самого в темноте не видно, видно, что огней всё меньше.
 * Сошли с тропы - пройдёт мимо. Остались стоять - дойдёт до вашего столбика.
 */
public final class TrailAct extends Act {
	public static final String ID = "trail";
	/** Ближе к тропе, чем это, - вы на ней */
	private static final double ON = 5.5;
	private static final int MOST = 5, LEAST = 3, COVERS = 16;

	private enum Part { COME, WALK, COVER, PAST }

	/** От дальнего к ближнему */
	private final List<BlockPos> posts;
	private final Vec3 start;
	private Part part = Part.COME;
	private int next;

	private TrailAct(Stage s, List<BlockPos> posts, Vec3 start) {
		super(ID, s.level(), s.target());
		this.posts = posts.reversed();
		this.start = start;
	}

	private static List<BlockPos> chain(Stage s) {
		Vec3 look = s.target().getViewVector(1);
		List<BlockPos> ahead = Trails.chain(s.level(), s.target().position(), look, 9, MOST);
		return ahead.size() >= LEAST ? ahead : Trails.chain(s.level(), s.target().position(), look.reverse(), 9, MOST);
	}

	static double weight(Stage s) {
		return s.outside() && s.light() < .45 && chain(s).size() >= LEAST ? 1.9 : 0;
	}

	static TrailAct plan(Stage s) {
		List<BlockPos> chain = chain(s);
		if (chain.size() < LEAST) {
			return null;
		}
		Vec3 last = Vec3.atBottomCenterOf(chain.getLast()), before = Vec3.atBottomCenterOf(chain.get(chain.size() - 2));
		Vec3 beyond = last.add(last.subtract(before).normalize().scale(6));
		Vec3 at = Stage.spot(s.level(), beyond, 0, 6, p -> Sight.anyoneSees(s.level(), p) ? 0 : 1);
		return at == null ? null : new TrailAct(s, chain, at);
	}

	@Override
	public Vec3 stage() {
		return start;
	}

	/** С какой стороны столбика встать: со стороны леса, чтобы не заслонять ещё живой огонь соседнего */
	private Vec3 beside(BlockPos post) {
		Vec3 at = Vec3.atBottomCenterOf(post), away = at.subtract(target.position()).multiply(1, 0, 1).normalize();
		Vec3 to = ground(at.add(away.scale(1.1)));
		return to == null ? at.add(away.scale(1.1)) : to;
	}

	private boolean onTrail() {
		return posts.stream().anyMatch(post -> post.getCenter().closerThan(target.position(), 18)) && near();
	}

	/** Расстояние до ломаной по столбикам */
	private boolean near() {
		Vec3 me = target.position().multiply(1, 0, 1);
		for (int i = 0; i < posts.size(); i++) {
			Vec3 a = posts.get(i).getCenter().multiply(1, 0, 1), b = posts.get(Math.min(i + 1, posts.size() - 1)).getCenter().multiply(1, 0, 1);
			Vec3 way = b.subtract(a);
			double t = way.lengthSqr() < 1 ? 0 : Math.clamp(me.subtract(a).dot(way) / way.lengthSqr(), 0, 1);
			if (a.add(way.scale(t)).distanceTo(me) < ON) {
				return true;
			}
		}
		return false;
	}

	/** На тропу и должны смотреть: издали в темноте он не прячется, пока до смотрящего далеко */
	@Override
	protected boolean posing() {
		return level.players().stream().noneMatch(p -> !p.isSpectator() && p.distanceTo(me) < 2.5);
	}

	@Override
	protected void run() {
		if (cornered(next == posts.size() - 1 ? 2.2 : 5)) {
			scared(.5f);
			leave(Intruder.RUN);
			return;
		}
		switch (part) {
			case COME -> {
				if (sneak(start, Intruder.WALK, 2.5, true)) {
					part = Part.WALK;
					next();
				} else if (at > 20 * 40) {
					leave(Intruder.CREEP);
				}
			}
			case WALK -> {
				if (next >= posts.size()) {
					arrived();
					return;
				}
				me.steps(Intruder.Steps.SILENT);
				Vec3 to = beside(posts.get(next));
				me.look(target.getEyePosition(), 8);
				if (arriveSoft(to, Intruder.CREEP * 1.25, 1.4)) {
					part = Part.COVER;
					next();
				} else if (at > 20 * 25) {
					leave(Intruder.CREEP);
				}
			}
			case COVER -> {
				BlockPos post = posts.get(next);
				me.getNavigation().stop();
				me.turnTo(post.getCenter(), 20);
				me.raiseHand(Math.min(1, at / 8f));
				if (at == COVERS) {
					Trails.cover(level, post);
					scared(.12f);
				}
				if (at > COVERS + 14 + (next == 0 ? 20 : 0)) {
					me.raiseHand(0);
					next++;
					part = Part.WALK;
					next();
				}
			}
			case PAST -> {
				// цель сошла: идёт дальше по тропе, не поворачивая головы
				if (at > 20 * 7) {
					leave(Intruder.CREEP);
				}
			}
		}
	}

	private void arrived() {
		if (onTrail()) {
			sting(target);
			scared(.45f);
			if (Memory.of(level).phase(level) >= 3 && Memory.of(level).evening(level) == Evening.HUNT) {
				follow(HuntAct.ID);
			}
			leave(Intruder.WALK);
			return;
		}
		Vec3 last = posts.getLast().getCenter(), before = posts.get(posts.size() - 2).getCenter();
		Vec3 past = ground(last.add(last.subtract(before).multiply(1, 0, 1).normalize().scale(16)));
		if (past != null) {
			me.go(past, Intruder.WALK);
		}
		part = Part.PAST;
		next();
	}

	/** Для тестов: сколько столбиков уже прошёл */
	int covered() {
		return next;
	}
}
