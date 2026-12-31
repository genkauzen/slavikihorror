package ru.slaviki.horror.intruder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;

/**
 * Т68: дом на вышке. Поднимается по лестнице ногами, топот снизу вверх у люка обрывается. Стоит на ступенях под самой крышкой,
 * слушает, чуть приподнимает её, внутрь не лезет и уходит тем же путём. Нет ступеней до земли - нет и трюка: по воздуху он не лазает.
 */
public final class StairsAct extends Act {
	public static final String ID = "stairs";
	/** Не дальше этого от люка: лестница обвивает вышку, а не уходит в лес */
	private static final int REACH = 14;
	private final BlockPos hatch;
	/** Каждая ступень от земли до люка */
	private final List<BlockPos> steps;
	private int stage;
	private final int listen;
	private boolean spotted;

	private StairsAct(Stage s, BlockPos hatch, List<BlockPos> steps) {
		super(ID, s.level(), s.target());
		this.hatch = hatch;
		this.steps = steps;
		listen = 40 + random.nextInt(70);
	}

	/** Пол дома высоко над землёй */
	static boolean tower(Stage s) {
		if (s.house() == null) {
			return false;
		}
		return s.house().bounds.minY - ground(s) > 7;
	}

	/** Земля под домом */
	static int ground(Stage s) {
		Vec3 center = s.house().bounds.getCenter();
		// в лесу над соседней точкой может стоять ствол, поэтому земля - самое низкое из восьми мест вокруг
		int ground = Integer.MAX_VALUE;
		for (int i = 0; i < 8; i++) {
			ground = Math.min(ground, ground(s, BlockPos.containing(center.x + 9 * Math.cos(i * Math.PI / 4), 0, center.z + 9 * Math.sin(i * Math.PI / 4))));
		}
		return ground;
	}

	private static int ground(Stage s, BlockPos column) {
		return s.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
	}

	static StairsAct plan(Stage s) {
		if (!tower(s)) {
			return null;
		}
		AABB box = s.house().bounds;
		// люк на мостике: от комнаты до него стена и два блока прохода
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX - 4, box.minY - 1, box.minZ - 4), BlockPos.containing(box.maxX + 4, box.minY, box.maxZ + 4))) {
			if (s.level().getBlockState(pos).getBlock() instanceof HatchBlock) {
				List<BlockPos> steps = stairs(s, pos.immutable(), box.getCenter());
				if (steps != null) {
					return new StairsAct(s, pos.immutable(), steps);
				}
			}
		}
		return null;
	}

	/** Спускается от люка по ступеням до земли. Возвращает дорогу снизу вверх, null - до земли не дойти. */
	private static List<BlockPos> stairs(Stage s, BlockPos hatch, Vec3 middle) {
		BlockPos top = null;
		for (int down = 2; down <= 3 && top == null; down++) {
			for (Direction side : new Direction[]{null, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
				BlockPos at = side == null ? hatch.below(down) : hatch.below(down).relative(side);
				if (foothold(s, at)) {
					top = at;
					break;
				}
			}
		}
		if (top == null) {
			return null;
		}
		Map<BlockPos, BlockPos> from = new HashMap<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(top));
		from.put(top, top);
		while (!queue.isEmpty() && from.size() < 900) {
			BlockPos at = queue.poll();
			if (hatch.getY() - at.getY() > 5 && earth(s, at, middle)) {
				List<BlockPos> way = new ArrayList<>();
				for (BlockPos p = at; ; p = from.get(p)) {
					way.add(p);
					if (p.equals(top)) {
						return way;
					}
				}
			}
			for (Direction side : Direction.Plane.HORIZONTAL) {
				for (int dy = 0; dy >= -1; dy--) {
					BlockPos next = at.relative(side).above(dy);
					if (!from.containsKey(next) && Math.abs(next.getX() - hatch.getX()) <= REACH && Math.abs(next.getZ() - hatch.getZ()) <= REACH
							&& foothold(s, next) && (dy == 0 || free(s, at.relative(side).above()))) {
						from.put(next, at);
						queue.add(next);
						break;
					}
				}
			}
		}
		return null;
	}

	/** Здесь можно стоять, даже если под ногами ступень, а не целый блок */
	private static boolean foothold(Stage s, BlockPos feet) {
		BlockState floor = s.level().getBlockState(feet.below());
		return free(s, feet) && free(s, feet.above()) && !(floor.getBlock() instanceof LeavesBlock)
				&& !floor.getCollisionShape(s.level(), feet.below()).isEmpty() && floor.getCollisionShape(s.level(), feet.below()).max(Direction.Axis.Y) > .4
				&& floor.getCollisionShape(s.level(), feet.below()).bounds().getXsize() > .9 && floor.getCollisionShape(s.level(), feet.below()).bounds().getZsize() > .9;
	}

	private static boolean free(Stage s, BlockPos pos) {
		BlockState state = s.level().getBlockState(pos);
		return state.getFluidState().isEmpty() && (state.getCollisionShape(s.level(), pos).isEmpty() || state.getBlock() instanceof LeavesBlock
				|| state.getBlock() instanceof SnowLayerBlock && state.getCollisionShape(s.level(), pos).max(Direction.Axis.Y) < .45);
	}

	/** Земля, а не площадка лестницы: отсюда можно уйти от вышки на четыре шага, обходя деревья и не ступая на лестницу, значит, и подойти */
	private static boolean earth(Stage s, BlockPos feet, Vec3 middle) {
		if (step(s, feet)) {
			return false;
		}
		double want = away(feet, middle) + 4;
		ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(feet));
		Set<BlockPos> seen = new HashSet<>(queue);
		while (!queue.isEmpty() && seen.size() < 200) {
			BlockPos at = queue.poll();
			if (away(at, middle) >= want) {
				return true;
			}
			for (Direction side : Direction.Plane.HORIZONTAL) {
				for (int dy : new int[]{0, 1, -1}) {
					BlockPos next = at.relative(side).above(dy);
					if (Math.abs(next.getY() - feet.getY()) < 7 && away(next, middle) > want - 6 && foothold(s, next) && !step(s, next)) {
						if (seen.add(next)) {
							queue.add(next);
						}
						break;
					}
				}
			}
		}
		return false;
	}

	private static boolean step(Stage s, BlockPos feet) {
		return s.level().getBlockState(feet.below()).getBlock() instanceof StairBlock;
	}

	private static double away(BlockPos pos, Vec3 middle) {
		return Math.hypot(pos.getX() + .5 - middle.x, pos.getZ() + .5 - middle.z);
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return Vec3.atBottomCenterOf(steps.getFirst());
	}

	BlockPos hatch() {
		return hatch;
	}

	List<BlockPos> steps() {
		return steps;
	}

	/** Под самым люком */
	Vec3 top() {
		return Vec3.atBottomCenterOf(steps.getLast());
	}

	@Override
	protected void run() {
		switch (stage) {
			case 0 -> {
				if (arrive(stage(), Intruder.WALK, 1)) {
					me.steps(Intruder.Steps.HEAVY);
					wake();
					// вышка принимает его вес
					level.playSound(null, hatch, ru.slaviki.horror.story.StoryInit.MAST, net.minecraft.sounds.SoundSource.BLOCKS, 1.4f, .9f + random.nextFloat() * .1f);
					to(1);
				}
			}
			case 1 -> {
				if (walk(true, 1.2)) {
					scared(.3f);
					to(2);
				} else if (at > 600) {
					fail();
				}
			}
			case 2 -> {
				// стоит на ступенях под самым люком и слушает
				hold(top());
				me.look(Vec3.atCenterOf(hatch), 14);
				me.bend(.6f);
				if (at == listen && !Sight.looks(target, Vec3.atCenterOf(hatch), 30)) {
					HatchBlock.setAjar(level, hatch, true);
					scared(.25f);
				}
				if (at > listen + 60 || cornered(3)) {
					spotted = at <= listen + 60;
					HatchBlock.setAjar(level, hatch, false);
					me.bend(0);
					me.look(null, 10);
					me.steps(spotted ? Intruder.Steps.HEAVY : Intruder.Steps.SILENT);
					to(3);
				}
			}
			default -> {
				if (walk(false, spotted ? Intruder.RUN : Intruder.CREEP) || at > 900) {
					leave(spotted ? Intruder.RUN : Intruder.CREEP);
				}
			}
		}
	}

	private void to(int next) {
		stage = next;
		next();
	}

	private boolean walk(boolean up, double pace) {
		return walk(me, steps, up, pace, at);
	}

	/** Идёт ровно по ступеням. true - дошёл до конца. */
	static boolean walk(Intruder me, List<BlockPos> steps, boolean up, double pace, int at) {
		Vec3 end = Vec3.atBottomCenterOf(up ? steps.getLast() : steps.getFirst());
		if (me.position().distanceTo(end) < .8) {
			me.getNavigation().stop();
			return true;
		}
		if (me.getNavigation().isDone() || at % 40 == 1) {
			// с той ступени, на которой стоит
			int near = 0;
			for (int i = 1; i < steps.size(); i++) {
				if (me.position().distanceToSqr(Vec3.atBottomCenterOf(steps.get(i))) < me.position().distanceToSqr(Vec3.atBottomCenterOf(steps.get(near)))) {
					near = i;
				}
			}
			List<BlockPos> way = new ArrayList<>(up ? steps.subList(near, steps.size()) : steps.subList(0, near + 1));
			if (!up) {
				Collections.reverse(way);
			}
			if (way.size() > 1) {
				way.removeFirst();
			}
			List<Node> nodes = new ArrayList<>(way.stream().map(p -> new Node(p.getX(), p.getY(), p.getZ())).toList());
			me.getNavigation().moveTo(new Path(nodes, way.getLast(), true), pace);
		}
		return false;
	}
}
