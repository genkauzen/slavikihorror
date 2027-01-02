package ru.slaviki.horror.intruder.path;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.intruder.Budget;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.Senses;
import ru.slaviki.horror.intruder.Sight;

/**
 * Проводник: ведёт тело к месту и владеет дорогой до самого конца. Ходьбу отдаёт обычной навигации готовыми участками,
 * стены, лестницы и прыжки делает сам. Просвет под чужим взглядом пережидает в укрытии. Зовут каждый тик, пока нужно идти.
 */
public final class Guide {
	public enum State {
		/** Ещё думает и стоит */
		THINKS,
		GOES,
		/** В укрытии, ждёт, пока отвернутся */
		WAITS, THERE, NO_WAY
	}

	/** Больше этого на поиск за тик не тратит */
	private static final long SLICE = 900_000;
	private static final int PATIENCE = 20 * 7, REPLAN = 40, AHEAD = 12;
	/** Столько раз подряд может застрять, прежде чем признает, что дороги нет */
	private static final int TRIES = 4;

	private final Intruder me;
	private Vec3 goal;
	private Search.Style style;
	private double close;

	private Search search;
	private Exposure looking;
	private Route quick;
	private boolean hurrying;
	private int planned = -REPLAN;
	private boolean stale, check;

	private Route route;
	private Exposure sight;
	/** Клетка, на которой стоит или стоял последней */
	private int index;
	private Path walking;
	private int walkFrom, walkTo;
	private boolean special;
	private int specialTo, specialFor;

	private int waited, tries, denied, called = -100;
	private Vec3 stuckAt = Vec3.ZERO;
	private int stuck;

	public Guide(Intruder me) {
		this.me = me;
	}

	/** Забыть всё: трюк сменился */
	public void reset() {
		goal = null;
		drop();
		search = null;
		quick = null;
		hurrying = stale = check = false;
		tries = waited = denied = 0;
		planned = me.tickCount - REPLAN;
	}

	private void drop() {
		if (special) {
			me.letGo();
		}
		route = null;
		walking = null;
		special = false;
		index = 0;
	}

	/** Блоки рядом с дорогой изменились: проверит, цела ли она, но не бросит её ради открывшейся двери */
	public void changed() {
		check = true;
	}

	/** Сейчас телом правит он, а не обычная навигация */
	public boolean leads() {
		return walking != null && me.getNavigation().getPath() == walking && !walking.isDone();
	}

	/** Одной строкой для журнала: что делает и насколько дорога на виду */
	public String report() {
		if (route == null) {
			return search != null ? "проводник ищет, клеток " + search.opened() : "проводник без дороги";
		}
		return "проводник " + index + "/" + (route.steps().size() - 1) + (waited > 0 ? " ждёт" : "") + ", на виду " + route.open() + ", под взглядом " + route.watched();
	}

	public Route route() {
		return route;
	}

	/** Вести к месту. pace - как в Intruder.go, close - насколько близко подойти */
	public State toward(Vec3 to, double pace, double close, Search.Style style) {
		ServerLevel level = (ServerLevel) me.level();
		int now = me.tickCount;
		if (now - called > 5) {
			reset();
		}
		called = now;
		if (!special && me.position().subtract(to).horizontalDistance() < close && Math.abs(me.getY() - to.y) < 1.5) {
			me.getNavigation().stop();
			drop();
			return State.THERE;
		}
		if (denied > now) {
			return State.NO_WAY;
		}
		if (goal == null || goal.distanceTo(to) > 4 || this.style != style) {
			if (this.style != style) {
				search = null;
			}
			goal = to;
			this.style = style;
			this.close = close;
			stale = true;
		}
		if (route != null && now % 20 == 0) {
			stale |= moved(level);
		}
		if (search == null && !special && (route == null || stale) && now - planned >= (route == null ? 0 : REPLAN)) {
			plan(level);
		}
		if (search != null) {
			think();
		}
		if (denied > now) {
			return State.NO_WAY;
		}
		return route == null ? State.THINKS : follow(level, to, pace);
	}

	// ---------- думает ----------

	private void plan(ServerLevel level) {
		stale = false;
		planned = me.tickCount;
		hurrying = false;
		looking = new Exposure(level, eyes(level));
		search = begin(level, style);
	}

	private Search begin(ServerLevel level, Search.Style how) {
		BlockPos from = Sight.feet(level, me.position().add(0, .1, 0));
		return new Search(level, new Terrain(level, me.opens(), Bulk.around(level, me.position(), 40, goal)), looking, how, from, Sight.feet(level, goal.add(0, .1, 0)), Math.max(0, close - .3));
	}

	/** Глаза только тех, кого он сам заметил за последнюю минуту. Взгляд - только если видит человека сейчас. */
	private List<Exposure.Eye> eyes(ServerLevel level) {
		List<Exposure.Eye> eyes = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			Senses.Trace trace = me.senses().of(player);
			if (player.isSpectator() || !player.isAlive() || trace.where == null || level.getGameTime() - trace.when > 20 * 60) {
				continue;
			}
			boolean fresh = level.getGameTime() - trace.when < 30;
			eyes.add(new Exposure.Eye(trace.where.add(0, player.getEyeHeight(), 0), fresh ? player.getViewVector(1) : null));
		}
		return eyes;
	}

	private boolean moved(ServerLevel level) {
		List<Exposure.Eye> now = eyes(level), then = sight.eyes();
		if (now.size() != then.size()) {
			return true;
		}
		for (int i = 0; i < now.size(); i++) {
			if (now.get(i).at().distanceTo(then.get(i).at()) > 8) {
				return true;
			}
		}
		return false;
	}

	private void think() {
		long since = System.nanoTime();
		boolean done = search.run(since + SLICE);
		Budget.spent(Budget.Part.PATH, me.getServer().getTickCount(), since);
		if (!done) {
			return;
		}
		Route found = search.route();
		search = null;
		if (hurrying) {
			// обход втрое длиннее, а прямую никто не видит: незачем красться
			if (found != null && found.arrives() && found.watched() == 0 && found.ticks() * 2.5 < quick.ticks()) {
				quick = found;
			}
			adopt(quick);
			return;
		}
		if (found != null && found.arrives() && style != Search.Style.RUSH && found.ticks() > 15 * (me.position().distanceTo(goal) + 4)) {
			quick = found;
			hurrying = true;
			search = begin((ServerLevel) me.level(), Search.Style.RUSH);
			return;
		}
		adopt(found);
	}

	private void adopt(Route found) {
		double left = me.position().distanceTo(goal);
		if (found == null || !found.arrives() && Vec3.atBottomCenterOf(found.end()).distanceTo(goal) > Math.min(left - 1.5, close + 1.5)) {
			if (route == null) {
				deny();
			}
			return;      // старая дорога, если была, ещё годится
		}
		drop();
		route = found;
		sight = looking;
		stuckAt = me.position();
		stuck = 0;
	}

	private void deny() {
		drop();
		search = null;
		goal = null;
		denied = me.tickCount + 40;
	}

	// ---------- ведёт ----------

	private State follow(ServerLevel level, Vec3 to, double pace) {
		List<Route.Step> steps = route.steps();
		if (special) {
			return special(level, steps);
		}
		if (check || me.tickCount % 10 == 0) {
			check = false;
			if (!whole(level, steps)) {
				drop();
				planned = me.tickCount - REPLAN;
				return State.THINKS;
			}
		}
		if (walking != null) {
			index = Math.max(index, Math.min(walkTo, walkFrom + Math.max(0, walking.getNextNodeIndex() - 1)));
			Vec3 end = steps.get(walkTo).feet();
			boolean at = me.position().subtract(end).horizontalDistance() < (walkTo == steps.size() - 1 ? .5 : .75) && Math.abs(me.getY() - end.y) < 1.2;
			if (at) {
				index = walkTo;
				walking = null;
			} else if (me.getNavigation().isDone() || me.getNavigation().getPath() != walking) {
				walking = null;      // отвлёкся: продолжит с ближайшей клетки
				index = nearest(steps);
			}
		}
		if (index >= steps.size() - 1) {
			// клетка та, а точка чуть в стороне
			if (me.position().subtract(to).horizontalDistance() < 2.4 && ++stuck < 50) {
				me.shuffle(to, .1);
				return State.GOES;
			}
			drop();
			if (++tries >= TRIES) {
				deny();
				return State.NO_WAY;
			}
			stale = true;
			return State.THINKS;
		}
		if (walking == null) {
			Route.Step next = steps.get(index + 1);
			if (watched(level, steps)) {
				me.getNavigation().stop();
				stuck = 0;
				return State.WAITS;
			}
			if (next.move() == Route.Move.WALK || next.move() == Route.Move.DROP) {
				walk(steps, pace);
			} else {
				return start(steps, next);
			}
		}
		me.getNavigation().setSpeedModifier(pace);
		gates(level, steps);
		if (stuck()) {
			shove(level);
			drop();
			planned = me.tickCount - REPLAN;
			if (++tries >= TRIES) {
				deny();
				return State.NO_WAY;
			}
			return State.THINKS;
		}
		return State.GOES;
	}

	/** Участок пешком: до стены, прыжка или до края укрытия */
	private void walk(List<Route.Step> steps, double pace) {
		int to = index + 1;
		while (to < steps.size() - 1) {
			Route.Move move = steps.get(to + 1).move();
			if (move != Route.Move.WALK && move != Route.Move.DROP || edge(steps, to)) {
				break;
			}
			to++;
		}
		List<Node> nodes = new ArrayList<>();
		for (int i = index + 1; i <= to; i++) {
			BlockPos at = steps.get(i).pos();
			nodes.add(new Node(at.getX(), at.getY(), at.getZ()));
		}
		walkFrom = index + 1;
		walkTo = to;
		walking = new Path(nodes, steps.get(to).pos(), true);
		me.getNavigation().moveTo(walking, pace);
	}

	/** Последняя закрытая клетка перед просветом длиннее двух клеток */
	private boolean edge(List<Route.Step> steps, int at) {
		return style != Search.Style.RUSH && steps.get(at).seen() == Exposure.HIDDEN && at + 3 < steps.size()
				&& steps.get(at + 1).seen() != Exposure.HIDDEN && steps.get(at + 2).seen() != Exposure.HIDDEN && steps.get(at + 3).seen() != Exposure.HIDDEN;
	}

	/** Впереди просвет, и на него сейчас смотрят. Дольше семи секунд за раз не ждёт: взглядом его не запереть */
	private boolean watched(ServerLevel level, List<Route.Step> steps) {
		if (!edge(steps, index)) {
			waited = 0;
			return false;
		}
		if (++waited > PATIENCE) {
			return false;
		}
		int end = index + 1;
		while (end + 1 < steps.size() && steps.get(end + 1).seen() != Exposure.HIDDEN && end - index < 24) {
			end++;
		}
		Vec3 first = steps.get(index + 1).feet().add(0, 2.2, 0), middle = steps.get((index + 1 + end) / 2).feet().add(0, 2.2, 0);
		for (ServerPlayer player : level.players()) {
			Senses.Trace trace = me.senses().of(player);
			if (trace.where != null && level.getGameTime() - trace.when < 20 * 60 && player.position().distanceTo(middle) < Exposure.FAR
					&& (Sight.looks(player, middle, 32) || Sight.looks(player, first, 32))) {
				return true;
			}
		}
		return false;
	}

	private int nearest(List<Route.Step> steps) {
		int best = index;
		double far = Double.MAX_VALUE;
		for (int i = Math.max(0, index - 2); i < Math.min(steps.size(), index + AHEAD); i++) {
			double distance = steps.get(i).feet().distanceToSqr(me.position());
			if (distance < far) {
				far = distance;
				best = i;
			}
		}
		return best;
	}

	/** Дорога на ближайшие клетки ещё цела */
	private boolean whole(ServerLevel level, List<Route.Step> steps) {
		Terrain land = new Terrain(level, me.opens(), Bulk.around(level, me.position(), 40, goal));
		for (int i = index + 1; i < Math.min(steps.size(), index + 1 + AHEAD); i++) {
			Route.Step step = steps.get(i);
			BlockPos at = step.pos();
			boolean good = step.move() == Route.Move.LADDER ? land.free(at.getX(), at.getY(), at.getZ()) || land.hatch(at.getX(), at.getY(), at.getZ())
					: land.stands(at.getX(), at.getY(), at.getZ());
			// над открытой крышкой люка пола нет, но рядом с ней он только что был
			if (!good && !(step.move() == Route.Move.WALK && steps.get(i - 1).move() == Route.Move.LADDER)) {
				return false;
			}
		}
		return true;
	}

	/** Можно ли срезать угол напрямик: только если по прямой видно не хуже, чем по дороге */
	public boolean cuts(Vec3 from, Vec3 to) {
		if (!leads() || style == Search.Style.RUSH || route == null) {
			return true;
		}
		int allowed = Exposure.HIDDEN;
		for (int i = index; i <= Math.min(route.steps().size() - 1, index + 8); i++) {
			Route.Step step = route.steps().get(i);
			allowed = Math.max(allowed, step.seen());
			if (step.feet().distanceToSqr(to) < 1) {
				break;
			}
		}
		if (allowed == Exposure.WATCHED) {
			return true;
		}
		int count = (int) Math.ceil(from.distanceTo(to));
		for (int i = 1; i < count; i++) {
			Vec3 at = from.lerp(to, (double) i / count);
			if (sight.at((int) Math.floor(at.x), (int) Math.floor(at.y + .1), (int) Math.floor(at.z)) > allowed) {
				return false;
			}
		}
		return true;
	}

	// ---------- стены, лестницы, прыжки ----------

	private State start(List<Route.Step> steps, Route.Step next) {
		special = true;
		specialFor = 0;
		specialTo = index + 1;
		me.getNavigation().stop();
		if (next.move() == Route.Move.LEAP) {
			me.leap(next.feet());
			return State.GOES;
		}
		if (next.move() == Route.Move.LADDER) {
			int way = Integer.signum(next.pos().getY() - steps.get(index).pos().getY());
			while (specialTo + 1 < steps.size() && steps.get(specialTo + 1).move() == Route.Move.LADDER
					&& Integer.signum(steps.get(specialTo + 1).pos().getY() - steps.get(specialTo).pos().getY()) == way) {
				specialTo++;
			}
			// с верха лестницы сразу вбок: под ногами открытая крышка
			if (way > 0 && specialTo + 1 < steps.size() && steps.get(specialTo + 1).pos().getY() == steps.get(specialTo).pos().getY()) {
				specialTo++;
			}
		}
		return State.GOES;
	}

	private State special(ServerLevel level, List<Route.Step> steps) {
		Route.Step end = steps.get(specialTo), first = steps.get(index + 1);
		boolean done = switch (first.move()) {
			case LEAP -> true;       // сам прыжок ведёт Act.step, сюда попадают уже после него
			case LEDGE -> me.haul(first.ledge());
			default -> {
				Vec3 rung = first.feet();
				// сперва вплотную к ступеням: иначе полезет по воздуху рядом с лестницей
				if (!me.climbs() && me.position().subtract(rung).horizontalDistance() > .12) {
					me.shuffle(rung, .12);
					me.turnTo(rung, 20);
					yield false;
				}
				lids(level, end.feet());
				yield me.climb(end.feet());
			}
		};
		if (done) {
			special = false;
			index = specialTo;
			stuck = 0;
			stuckAt = me.position();
			return State.GOES;
		}
		if (++specialFor > 60 + 14 * Math.abs(end.pos().getY() - steps.get(index).pos().getY())) {
			drop();
			planned = me.tickCount - REPLAN;
			if (++tries >= TRIES) {
				deny();
				return State.NO_WAY;
			}
		}
		return State.GOES;
	}

	/** Крышка люка на пути: поднимает её заранее */
	private void lids(ServerLevel level, Vec3 to) {
		int way = to.y > me.getY() ? 1 : -1;
		for (int i = way > 0 ? 1 : -1; way > 0 ? i <= 3 : i <= 1; i++) {
			BlockPos at = BlockPos.containing(me.getX(), me.getY() + i, me.getZ());
			BlockState state = level.getBlockState(at);
			if (state.getBlock() instanceof TrapDoorBlock && !state.getValue(TrapDoorBlock.OPEN)) {
				BlockState open = state.setValue(TrapDoorBlock.OPEN, true);
				level.setBlock(at, open.hasProperty(HatchBlock.AJAR) ? open.setValue(HatchBlock.AJAR, false) : open, 3);
				level.playSound(null, at, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, .7f, .7f);
				level.gameEvent(me, GameEvent.BLOCK_OPEN, at);
			}
		}
	}

	/** Калитку открывает, а не обходит. Закрывать не станет: распахнутая калитка утром - его след */
	private void gates(ServerLevel level, List<Route.Step> steps) {
		for (int i = index; i < Math.min(steps.size(), index + 3); i++) {
			for (int up = 0; up < 2; up++) {
				BlockPos at = steps.get(i).pos().above(up);
				BlockState state = level.getBlockState(at);
				if (state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN) && at.distToCenterSqr(me.position()) < 4) {
					level.setBlock(at, state.setValue(FenceGateBlock.OPEN, true), 10);
					level.playSound(null, at, SoundEvents.FENCE_GATE_OPEN, SoundSource.BLOCKS, .6f, .75f);
					level.gameEvent(me, GameEvent.BLOCK_OPEN, at);
				}
			}
		}
	}

	private boolean stuck() {
		if (me.waitsDoor() || me.position().distanceToSqr(stuckAt) > .4) {
			stuckAt = me.position();
			stuck = 0;
			return false;
		}
		return ++stuck > 30;
	}

	/** Лодка или вагонетка поперёк дороги: отпихивает */
	private void shove(ServerLevel level) {
		for (Entity thing : level.getEntities(me, me.getBoundingBox().inflate(1.2), e -> e instanceof Boat || e instanceof AbstractMinecart)) {
			Vec3 away = thing.position().subtract(me.position()).multiply(1, 0, 1);
			away = away.lengthSqr() < .01 ? me.getLookAngle().multiply(1, 0, 1) : away.normalize();
			thing.setDeltaMovement(away.scale(.7).add(0, .15, 0));
			thing.hurtMarked = true;
		}
	}
}
