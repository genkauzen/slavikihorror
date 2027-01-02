package ru.slaviki.horror.intruder;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.SlowDoors;
import ru.slaviki.horror.night.Frost;

/**
 * Редкий тихий испуг: он сам (и в чужом облике тоже) подошёл к двери, за которой кто-то есть, его не видят и через стекло - и дверь приоткрывается на щель. Сам он при этом не шевелится.
 */
final class DoorTease {
	/** Между двумя такими разами не меньше стольки тиков */
	private static final int REST = 20 * 60 * 10;
	/** Раз в секунду у подходящей двери: шанс один из стольких */
	private static final int RARE = 6;
	/** Дотянуться до двери или стекла: руки длинные */
	private static final double ARM = 3;
	/** Ближе этого к створке или стеклу согнутая голова проходит сквозь них, и лицо видно изнутри */
	private static final double HEAD = 1.5;
	/** Вокруг середины тела: руки и вынесенная вперёд голова */
	private static final double WIDE = 1;
	/** Игрок ближе этого сам возится с дверью, дальше - не заметит */
	private static final double CLOSE = 2.5, FAR = 10;
	private static final Map<ServerLevel, Long> NEXT = new WeakHashMap<>();

	private DoorTease() {
	}

	static void tick(ServerLevel level, Intruder me) {
		long now = level.getGameTime();
		if (now >= NEXT.getOrDefault(level, 0L) && java.util.concurrent.ThreadLocalRandom.current().nextInt(RARE) == 0) {
			if (!attempt(level, me)) {
				window(level, me);
			}
		}
	}

	/** Без редкости и отдыха: только сами условия */
	static boolean hidden(ServerLevel level, Intruder me) {
		Act act = me.act();
		if (act != null && (act.attack() || act.strikes() || !act.opensDoors())) {
			return false;
		}
		if (me.reaches() || me.getDeltaMovement().horizontalDistance() > .15 || Sight.anyoneSees(level, me.position())) {
			return false;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && !player.isSleeping() && player.distanceToSqr(me) < 128 * 128
					&& shows(level, player.getEyePosition(), me.position())) {
				return false;
			}
		}
		return true;
	}

	/** Виден хоть краем, в том числе сквозь стекло: середина и всё вокруг неё */
	private static boolean shows(ServerLevel level, Vec3 eye, Vec3 feet) {
		return Sight.figure(level, eye, feet) || around(feet).anyMatch(point -> Sight.clear(level, eye, point, 1));
	}

	private static Stream<Vec3> around(Vec3 feet) {
		return DoubleStream.of(.5, 1.6, 2.7, 3.5).boxed().flatMap(y -> IntStream.range(0, 8)
				.mapToObj(i -> feet.add(Math.cos(i * Math.PI / 4) * WIDE, y, Math.sin(i * Math.PI / 4) * WIDE)));
	}

	/** Приоткрытая створка даст заглянуть в проём: за ним он не должен оказаться ни с чьей точки */
	private static boolean inGap(ServerLevel level, Intruder me, BlockPos door) {
		AABB doorway = new AABB(door).expandTowards(0, 1, 0);
		return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator())
				.anyMatch(p -> around(me.position()).anyMatch(point -> doorway.clip(p.getEyePosition(), point).isPresent()));
	}

	static boolean attempt(ServerLevel level, Intruder me) {
		if (!hidden(level, me)) {
			return false;
		}
		BlockPos feet = BlockPos.containing(me.getX(), me.getY() + .2, me.getZ());
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, 0, -3), feet.offset(3, 0, 3))) {
			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) {
				continue;
			}
			Vec3 door = Vec3.atBottomCenterOf(pos);
			if (me.position().subtract(door).horizontalDistance() > ARM || clearance(me.position(), door, state.getValue(DoorBlock.FACING)) < HEAD
					|| !reaches(level, me, pos, state.getValue(DoorBlock.FACING)) || !someoneBehind(level, me, pos, state) || inGap(level, me, pos)) {
				continue;
			}
			if (SlowDoors.ajar(level, pos.immutable())) {
				BlockPos low = pos.immutable();
				NEXT.put(level, level.getGameTime() + REST);
				Omens.Later.in(level, SlowDoors.AJAR_OPEN + SlowDoors.AJAR_HOLD, () -> SlowDoors.shut(level, low));
				return true;
			}
		}
		return false;
	}

	static boolean window(ServerLevel level, Intruder me) {
		BlockPos hand = me.blockPosition().above();
		for (BlockPos pos : BlockPos.betweenClosed(hand.offset(-3, 0, -3), hand.offset(3, 0, 3))) {
			if (!Frost.glass(level.getBlockState(pos)) || !canTap(level, me, pos)) {
				continue;
			}
			BlockPos pane = pos.immutable();
			NEXT.put(level, level.getGameTime() + REST);
			tap(level, pane, .27f);
			if (level.random.nextBoolean()) {
				Omens.Later.in(level, 7 + level.random.nextInt(5), () -> {
					if (canTap(level, me, pane)) {
						tap(level, pane, .16f);
					}
				});
			}
			return true;
		}
		return false;
	}

	static boolean canTap(ServerLevel level, Intruder me, BlockPos pane) {
		Vec3 glass = pane.getCenter();
		Vec3 hand = me.position().add(0, 1.5, 0);
		if (!me.isAlive() || me.level() != level || !ru.slaviki.horror.park.Atlas.live(level, pane) || !Frost.glass(level.getBlockState(pane))
				|| hand.distanceTo(glass) > ARM || !hidden(level, me)) {
			return false;
		}
		BlockHitResult hit = level.clip(new ClipContext(hand, glass, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
		if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(pane) || hit.getDirection().getAxis().isVertical()) {
			return false;
		}
		Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
		if (me.position().subtract(hit.getLocation()).dot(normal) < HEAD) {
			return false;
		}
		boolean listener = false;
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isSpectator()) {
				continue;
			}
			Vec3 to = player.getEyePosition().subtract(glass);
			if (to.length() < CLOSE) {
				return false;
			}
			if (Party.plays(player) && !player.isSleeping() && to.length() <= FAR && to.dot(normal) < -.5
					&& Sight.clear(level, player.getEyePosition(), glass)) {
				listener = true;
			}
		}
		return listener;
	}

	private static void tap(ServerLevel level, BlockPos pane, float gain) {
		level.playSound(null, pane, IntruderSounds.KNOCK_GLASS, SoundSource.BLOCKS, gain, .91f + level.random.nextFloat() * .15f);
	}

	/** Он у этого проёма, а не за стеной от него. Сама створка в нише, и косяк сбоку её заслоняет - поэтому смотрит на место перед ней */
	private static boolean reaches(ServerLevel level, Intruder me, BlockPos door, Direction facing) {
		Vec3 front = Vec3.atCenterOf(door);
		front = front.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(side(me.position(), Vec3.atBottomCenterOf(door), facing) ? .9 : -.9));
		return level.clip(new ClipContext(me.position().add(0, 1, 0), front, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me)).getType() == HitResult.Type.MISS;
	}

	/** Живой человек рядом по другую сторону створки, и никто не стоит вплотную */
	private static boolean someoneBehind(ServerLevel level, Intruder me, BlockPos pos, BlockState state) {
		Direction facing = state.getValue(DoorBlock.FACING);
		Vec3 middle = Vec3.atBottomCenterOf(pos);
		boolean mine = side(me.position(), middle, facing), found = false;
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			double far = player.position().distanceTo(middle);
			if (far < CLOSE) {
				return false;
			}
			found |= Party.plays(player) && !player.isSleeping() && far <= FAR && Math.abs(player.getY() - pos.getY()) < 2.5 && side(player.position(), middle, facing) != mine;
		}
		return found;
	}

	/** По какую сторону от закрытой створки: она стоит у грани, противоположной facing */
	private static boolean side(Vec3 at, Vec3 middle, Direction facing) {
		return offset(at, middle, facing) > 0;
	}

	private static double offset(Vec3 at, Vec3 middle, Direction facing) {
		return (at.x - middle.x) * facing.getStepX() + (at.z - middle.z) * facing.getStepZ() + .40625;
	}

	/** Сколько от него до ближней плоскости створки (толщина 3/16) */
	private static double clearance(Vec3 at, Vec3 middle, Direction facing) {
		return Math.abs(offset(at, middle, facing)) - .09375;
	}
}
