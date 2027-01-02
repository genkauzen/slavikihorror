package ru.slaviki.horror.intruder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * Дороги к человеку нет: ищет, где её дешевле всего сделать, и делает руками. Железная дверь с кнопкой снаружи открыта и для него,
 * без кнопки - отгибает её секунд девять. Стекло дешевле досок, доски дешевле камня, обсидиан не берёт вовсе.
 * Железо и кладка дают время, а не безопасность. Всё выбитое падает на землю целым.
 */
final class Breach {
	/** Дольше этого не ковыряет: проще уйти и вернуться */
	private static final int PATIENCE = 20 * 17;
	private static final int BLOCKS = 4, REACH = 14, STEPS = 2600;
	private static final int NEVER = 100000;
	static final int IRON_DOOR = 20 * 9;
	private static final int BUTTON = 26;

	/** Одна преграда: что убрать и откуда */
	private record Job(BlockPos pos, Vec3 stand, int ticks) {
	}

	private final ServerLevel level;
	private final Intruder me;
	private final ArrayDeque<Job> jobs;
	private Job job;
	private int at, walking;
	/** Рычаг или кнопка, до которой он дотянется. Второй раз ту же не жмёт */
	private BlockPos button;
	private boolean pressed;

	private Breach(ServerLevel level, Intruder me, List<Job> jobs) {
		this.level = level;
		this.me = me;
		this.jobs = new ArrayDeque<>(jobs);
	}

	/** null - пробиваться незачем, не через что или слишком долго */
	static Breach plan(ServerLevel level, Intruder me, Vec3 to) {
		BlockPos from = me.blockPosition(), goal = BlockPos.containing(to);
		if (from.distManhattan(goal) > REACH * 2 || ru.slaviki.horror.two.Chapter.safe(level, goal)) {
			return null;
		}
		Long2IntOpenHashMap cost = new Long2IntOpenHashMap();
		Long2LongOpenHashMap back = new Long2LongOpenHashMap();
		cost.defaultReturnValue(Integer.MAX_VALUE);
		record Node(BlockPos pos, int cost, int guess) {
		}
		PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingInt(Node::guess));
		cost.put(from.asLong(), 0);
		open.add(new Node(from, 0, 0));
		BlockPos end = null;
		int ground = Math.min(from.getY(), goal.getY());
		for (int i = 0; i < STEPS && !open.isEmpty(); ) {
			Node node = open.poll();
			if (node.cost > cost.get(node.pos.asLong())) {
				continue;
			}
			i++;
			if (node.pos.distManhattan(goal) <= 1) {
				end = node.pos;
				break;
			}
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				BlockPos next = node.pos.relative(dir);
				if (Math.abs(next.getX() - goal.getX()) > REACH || Math.abs(next.getZ() - goal.getZ()) > REACH) {
					continue;
				}
				for (int dy = 1; dy >= -3; dy--) {
					BlockPos feet = next.above(dy);
					int dig = through(level, feet);
					if (dig > 0 && feet.getY() < ground) {
						continue;      // подкопов не роет: иначе весь перебор уходит в землю под домом
					}
					int price = 5 + dig + (dy > 0 ? toll(level, node.pos.above(2)) : 0);
					if (dy < 0) {
						// вниз - через проём, а не сквозь пол
						for (int y = dy + 2; y <= 1; y++) {
							price += toll(level, next.above(y));
						}
					}
					if (price < NEVER && floor(level, feet)) {
						int all = node.cost + price;
						if (all < cost.get(feet.asLong()) && all < PATIENCE + 400) {
							cost.put(feet.asLong(), all);
							back.put(feet.asLong(), node.pos.asLong());
							open.add(new Node(feet, all, all + feet.distManhattan(goal) * 5));
						}
					}
				}
			}
		}
		if (end == null) {
			return null;
		}
		List<Job> jobs = new ArrayList<>();
		int total = 0;
		for (BlockPos pos = end; !pos.equals(from); ) {
			BlockPos before = BlockPos.of(back.get(pos.asLong()));
			for (BlockPos part : pos.getY() > before.getY() ? new BlockPos[]{pos, pos.above(), before.above(2)} : new BlockPos[]{pos, pos.above(Math.max(1, before.getY() - pos.getY() + 1))}) {
				int ticks = toll(level, part);
				BlockState state = level.getBlockState(part);
				if (ticks == 0 || opens(state) || state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
					continue;
				}
				total += ticks;
				jobs.add(0, new Job(part.immutable(), Vec3.atBottomCenterOf(before), ticks));
			}
			pos = before;
		}
		boolean may = level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING) || jobs.stream().allMatch(j -> level.getBlockState(j.pos).getBlock() instanceof DoorBlock);
		return jobs.isEmpty() || jobs.size() > BLOCKS || total > PATIENCE || !may ? null : new Breach(level, me, jobs);
	}

	private static int through(ServerLevel level, BlockPos feet) {
		return toll(level, feet) + toll(level, feet.above());
	}

	private static boolean floor(ServerLevel level, BlockPos feet) {
		BlockPos under = feet.below();
		return !level.getBlockState(under).getCollisionShape(level, under).isEmpty() || level.getFluidState(under).is(FluidTags.WATER);
	}

	/** Деревянные двери и калитки он откроет по дороге сам */
	private static boolean opens(BlockState state) {
		return state.getBlock() instanceof DoorBlock && DoorBlock.isWoodenDoor(state) || state.getBlock() instanceof FenceGateBlock;
	}

	/** Сколько тиков убирать этот блок. 0 - не мешает, NEVER - не возьмёт */
	static int toll(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getFluidState().is(FluidTags.LAVA) || !ru.slaviki.horror.park.Atlas.live(level, pos)) {
			return NEVER;
		}
		if (opens(state)) {
			return 8;
		}
		if (state.getBlock() instanceof DoorBlock) {
			// цена поровну на обе половины, чтобы проём стоил одну дверь
			return state.getValue(DoorBlock.OPEN) ? 0 : (reachable(level, pos) != null ? BUTTON : IRON_DOOR) / 2;
		}
		if (state.getBlock() instanceof TrapDoorBlock && state.getValue(TrapDoorBlock.OPEN)) {
			return 0;
		}
		var shape = state.getCollisionShape(level, pos);
		if (shape.isEmpty() || shape.max(Direction.Axis.Y) <= .5) {
			return 0;
		}
		float hard = state.getDestroySpeed(level, pos);
		if (hard < 0 || hard >= 20 || state.hasBlockEntity() && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().startsWith("slaviki")) {
			return NEVER;
		}
		double slow = state.requiresCorrectToolForDrops() ? 44 : 26;
		return (int) Math.clamp(12 + hard * slow, 14, 20 * 12);
	}

	/** Кнопка или рычаг у этой двери, всё равно с какой стороны: до чего дотянется, решит press */
	private static BlockPos reachable(ServerLevel level, BlockPos door) {
		for (BlockPos pos : BlockPos.betweenClosed(door.offset(-2, -1, -2), door.offset(2, 2, 2))) {
			Block block = level.getBlockState(pos).getBlock();
			if (block instanceof ButtonBlock || block instanceof LeverBlock) {
				return pos.immutable();
			}
		}
		return null;
	}

	/** Кнопка на его стороне: с его места её видно и до неё достаёт рука */
	private BlockPos button(BlockPos door, Vec3 stand) {
		BlockPos best = null;
		for (BlockPos pos : BlockPos.betweenClosed(door.offset(-2, -1, -2), door.offset(2, 2, 2))) {
			Block block = level.getBlockState(pos).getBlock();
			if ((block instanceof ButtonBlock || block instanceof LeverBlock) && touches(stand, pos)
					&& (best == null || pos.distToCenterSqr(stand) < best.distToCenterSqr(stand))) {
				best = pos.immutable();
			}
		}
		return best;
	}

	private boolean touches(Vec3 stand, BlockPos pos) {
		Vec3 eye = stand.add(0, 1.6, 0), to = level.getBlockState(pos).getShape(level, pos).bounds().move(pos).getCenter();
		if (eye.distanceTo(to) > 3.2) {
			return false;
		}
		var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, to.add(to.subtract(eye).normalize().scale(.05)),
				net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, me));
		return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getBlockPos().equals(pos);
	}

	/** true - закончил: путь свободен или бросил. Дальше решает охота. */
	boolean tick() {
		if (job == null) {
			job = jobs.poll();
			at = walking = 0;
			pressed = false;
			if (job == null) {
				return finish();
			}
			button = level.getBlockState(job.pos).getBlock() instanceof DoorBlock ? button(job.pos, job.stand) : null;
		}
		BlockState state = level.getBlockState(job.pos);
		Vec3 middle = Vec3.atCenterOf(job.pos);
		if (beyond != null) {
			return passes();
		}
		if (pressed && state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.OPEN)) {
			// кнопка держит дверь секунду: проходит сразу, а не раздумывает
			beyond = Vec3.atBottomCenterOf(job.pos).add(Vec3.atBottomCenterOf(job.pos).subtract(job.stand).multiply(1, 0, 1).normalize().scale(1.2));
			at = 0;
			return passes();
		}
		if (toll(level, job.pos) == 0) {
			crack(-1);
			job = null;      // само открылось или уже выбито
			return jobs.isEmpty() && finish();
		}
		if (me.position().subtract(job.stand).horizontalDistance() > .7) {
			me.look(middle, 20);
			if (++walking > 20 * 5) {
				return finish();
			}
			if (me.position().subtract(job.stand).horizontalDistance() < 1.8) {
				me.shuffle(job.stand, .14);
			} else if (walking % 10 == 1) {
				me.go(job.stand, Intruder.WALK);
			}
			return false;
		}
		me.getNavigation().stop();
		at++;
		if (button != null && !pressed) {
			press();
			return false;
		}
		if (pressed && at < BUTTON + 6) {
			return false;
		}
		pull(state, middle);
		return false;
	}

	/** Место за открытой дверью, куда он сейчас проскакивает */
	private Vec3 beyond;

	private boolean passes() {
		me.look(beyond.add(0, 1.5, 0), 30);
		me.turnTo(beyond, 40);
		me.shuffle(beyond, .32);
		if (me.position().subtract(beyond).horizontalDistance() > .5 && ++at < 40) {
			return false;
		}
		beyond = null;
		job = null;
		return jobs.isEmpty() && finish();
	}

	/** Находит кнопку, тянется к ней и спокойно нажимает. Это страшнее, чем выломать. */
	private void press() {
		Vec3 to = Vec3.atCenterOf(button);
		me.look(to, 8);
		me.turnTo(to, 8);
		if (at == 6) {
			me.raiseHand((float) (to.y - me.getY()));
		}
		if (at < BUTTON - 4) {
			return;
		}
		BlockState state = level.getBlockState(button);
		if (state.getBlock() instanceof ButtonBlock one && !state.getValue(ButtonBlock.POWERED)) {
			one.press(state, level, button, null);
		} else if (state.getBlock() instanceof LeverBlock lever) {
			lever.pull(state, level, button, null);
		}
		me.raiseHand(0);
		me.tap();
		pressed = true;
	}

	/** Рвёт рывками: каждый слышно за десятки блоков, и по трещинам видно, сколько осталось */
	private void pull(BlockState state, Vec3 middle) {
		boolean door = state.getBlock() instanceof DoorBlock;
		int every = door ? 36 : 16, done = at - (pressed ? BUTTON + 6 : 0);
		int need = door ? IRON_DOOR : job.ticks;
		me.turnTo(middle, 30);
		me.look(middle.add(0, door ? .6 : 0, 0), 20);
		me.bend(job.pos.getY() < me.getY() + 1 && !door ? .6f : .2f);
		me.reach(true);
		if (done % every == every - 6) {
			me.tap();
			me.face(.5f, level.random.nextFloat() * .5f - .25f);
			boolean iron = door || state.is(BlockTags.NEEDS_IRON_TOOL) || state.is(net.minecraft.world.level.block.Blocks.IRON_BLOCK) || state.is(net.minecraft.world.level.block.Blocks.IRON_BARS);
			if (iron) {
				level.playSound(null, job.pos, IntruderSounds.KNOCK_IRON, SoundSource.HOSTILE, 2.4f, .55f + level.random.nextFloat() * .1f);
			} else {
				level.playSound(null, job.pos, state.getSoundType().getHitSound(), SoundSource.HOSTILE, 1.8f, .55f);
			}
			crack(Math.min(9, done * 10 / need));
		} else if (done % every == 2) {
			me.face(0, 0);
		}
		if (done >= need) {
			crack(-1);
			level.destroyBlock(job.pos, true, me);
			if (door) {
				level.playSound(null, job.pos, IntruderSounds.SLAM, SoundSource.HOSTILE, 2.2f, .7f);
			}
			job = null;
		}
	}

	private void crack(int stage) {
		level.destroyBlockProgress(me.getId(), job.pos, stage);
		if (level.getBlockState(job.pos).getBlock() instanceof DoorBlock) {
			level.destroyBlockProgress(-me.getId() - 1, job.pos.above(), stage);
		}
	}

	private boolean finish() {
		stop();
		return true;
	}

	/** Бросить на полдороге: трещины с блока пропадают */
	void stop() {
		if (job != null) {
			level.destroyBlockProgress(me.getId(), job.pos, -1);
			level.destroyBlockProgress(-me.getId() - 1, job.pos.above(), -1);
		}
		me.reach(false);
		me.raiseHand(0);
		me.bend(0);
		me.face(0, 0);
	}
}
