package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Т67: идёт от окна к окну. Останавливается не где попало, а там, где свет, голос или человек. Иногда этим и кончается, иногда нет. */
public final class ProwlAct extends Act {
	public static final String ID = "prowl";

	private final House house;
	/** Углы дома и окна по порядку обхода. window == null - просто угол */
	private record Spot(Vec3 at, House.Opening window) {
	}

	private final List<Spot> route = new ArrayList<>();
	private final boolean heavy;
	private int point;
	private int left;
	private int pause;
	private int look;
	private boolean ear;
	private int passed;
	private boolean started;
	private House.Opening window;

	private ProwlAct(ServerLevel level, ServerPlayer target, House house, boolean heavy) {
		super(ID, level, target);
		this.house = house;
		this.heavy = heavy;
		AABB box = house.bounds;
		double away = 2.6 + level.random.nextDouble() * 1.4;
		double x0 = box.minX - away, x1 = box.maxX + away, z0 = box.minZ - away, z1 = box.maxZ + away;
		double xm = (x0 + x1) / 2, zm = (z0 + z1) / 2;
		for (double[] at : new double[][]{{x0, z0}, {xm, z0}, {x1, z0}, {x1, zm}, {x1, z1}, {xm, z1}, {x0, z1}, {x0, zm}}) {
			add(new Vec3(at[0], box.minY, at[1]), null);
		}
		for (House.Opening one : house.open(level)) {
			if (one.kind() == House.Kind.WINDOW) {
				add(one.stand(2.1), one);
			}
		}
		// по кругу, в случайную сторону и с случайного места
		boolean back = level.random.nextBoolean();
		route.sort(java.util.Comparator.comparingDouble(spot -> Math.atan2(spot.at.z - zm, spot.at.x - xm) * (back ? -1 : 1)));
		java.util.Collections.rotate(route, level.random.nextInt(Math.max(1, route.size())));
		left = 2 + level.random.nextInt(3);
	}

	private void add(Vec3 at, House.Opening window) {
		Vec3 spot = ground(at);
		if (spot != null && Math.abs(spot.y - house.bounds.minY) < 5) {
			route.add(new Spot(spot, window));
		}
	}

	/** Зачем остановиться у этого окна: 0 - незачем, 1 - прислушаться, 2 - заглянуть */
	private int reason(House.Opening one) {
		if (one == null || one.shut(level)) {
			return 0;
		}
		boolean near = level.players().stream().anyMatch(p -> !p.isSpectator() && house.contains(p.blockPosition()) && p.position().distanceTo(one.center()) < 6
				&& Sight.clear(level, one.center().add(Vec3.atLowerCornerOf(one.out().getNormal()).scale(.7)), p.getEyePosition()));       // за глухой стеной его никто не ждёт
		if (near && house.glow(level) > 0) {
			return 2;
		}
		boolean heard = level.players().stream().anyMatch(p -> house.contains(p.blockPosition()) && level.getGameTime() - Memory.of(level).person(p).loudAt < 20 * 12);
		return heard || near ? 1 : random.nextInt(4) == 0 ? 2 : 0;
	}

	/** null - дом не обойти */
	public static ProwlAct plan(ServerLevel level, ServerPlayer target, House house, boolean heavy) {
		ProwlAct act = new ProwlAct(level, target, house, heavy);
		return act.route.size() < 4 ? null : act;
	}

	@Override
	protected boolean listens() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return route.getFirst().at;
	}

	@Override
	protected void run() {
		if (cornered(house.contains(target.blockPosition()) ? 3 : 9) && started) {
			foiled("вышли к нему");
			scared(.35f);
			leave(Intruder.RUN);
			return;
		}
		if (started && stared(14)) {
			return;
		}
		if (pause > 0) {
			next();
			// цепочка: встал, повернулся к окну, нагнулся заглянуть, выпрямился, пошёл дальше
			pause--;
			if (window != null) {
				me.turnTo(window.center(), 7);
				me.look(pause < look - 9 ? window.center() : null, 22);     // замер, и голова резко повернулась
				boolean peers = pause > 14 && pause < look - 14;
				me.bend(peers ? ear ? .2f : .35f : 0);
				me.face(0, peers ? ear ? .38f : .22f : 0);       // ухом к стеклу или заглядывает
			}
			if (pause == 0 && left <= 0) {
				finish();
			}
			return;
		}
		if (!(started ? arrive(route.get(point).at, Intruder.WALK * .85, 1.3) : sneak(route.get(point).at, Intruder.WALK, 1.3))) {
			return;
		}
		if (!started) {
			started = true;
			scared(.15f);
			me.steps(heavy ? Intruder.Steps.HEAVY : Intruder.Steps.PLAYER);
		}
		House.Opening here = route.get(point).window;
		point = (point + 1) % route.size();
		next();
		int why = reason(here);
		if (why > 0) {
			// остановился: голова резко к окну, а тело догоняет
			left--;
			window = here;
			ear = why == 1;
			pause = look = (ear ? 70 : 50) + random.nextInt(60);
		} else if (++passed > route.size() + 2) {
			window = null;       // обошёл весь дом: больше ничего интересного
			left = 0;
			pause = 20;
		} else {
			me.look(here == null ? null : here.center(), 10);
		}
	}

	private void finish() {
		if (heavy && random.nextInt(3) == 0) {
			// уходит бегом: шаги вдруг ускорились и стихли
			leave(Intruder.RUN);
			me.steps(Intruder.Steps.HEAVY);
		} else {
			leave(Intruder.CREEP);
		}
	}
}
