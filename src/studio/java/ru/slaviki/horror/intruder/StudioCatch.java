package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/** Для съёмки: подбегает к игроку и делает с ним то, что сказано */
public final class StudioCatch extends Act {
	private final Fate fate;
	private boolean done;

	private StudioCatch(ServerPlayer target, Fate fate) {
		super("studio_catch", target.serverLevel(), target);
		this.fate = fate;
	}

	/** catch wound|kill|eat|tear|drag [блоков спереди, 0 - из-за ближайшей двери] */
	public static void start(ServerPlayer target, String fate, double far, float side) {
		Vec3 at = target.position().add(Vec3.directionFromRotation(0, side).scale(far));
		if (far == 0) {
			at = behindDoor(target);
			target.connection.teleport(target.getX(), target.getY(), target.getZ(),
					(float) Math.toDegrees(Math.atan2(at.z - target.getZ(), at.x - target.getX())) - 90, 2);
		}
		Intruder body = IntruderInit.TYPE.create(target.serverLevel());
		body.moveTo(at.x, target.getY(), at.z, side + 180, 0);
		body.setYBodyRot(side + 180);
		body.setYHeadRot(side + 180);
		String how = fate.toUpperCase(java.util.Locale.ROOT);
		forcedEnd = null;
		for (End end : End.values()) {
			if (end.name().equals(how)) {
				forcedEnd = end;
			}
		}
		new StudioCatch(target, forcedEnd != null || how.equals("KILL") ? Fate.KILL : Fate.WOUND).begin(body);
		target.serverLevel().addFreshEntity(body);
	}

	/** Уже сидит в кроне: дальше играет настоящий трюк */
	public static void hang(ServerPlayer target, Vec3 perch) {
		Intruder body = IntruderInit.TYPE.create(target.serverLevel());
		body.moveTo(perch.x, perch.y, perch.z, 0, 0);
		new DropAct(target.serverLevel(), target, perch, true).begin(body);
		target.serverLevel().addFreshEntity(body);
	}

	/** Распахивает ближайшую дверь и ставит за неё: появиться посреди комнаты он не может */
	private static Vec3 behindDoor(ServerPlayer target) {
		var level = target.serverLevel();
		BlockPos door = BlockPos.findClosestMatch(target.blockPosition(), 14, 1, pos -> level.getBlockState(pos).getBlock() instanceof DoorBlock
				&& level.getBlockState(pos).getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER).orElseThrow();
		var state = level.getBlockState(door);
		((DoorBlock) state.getBlock()).setOpen(null, level, state, door, true);
		Vec3 middle = Vec3.atBottomCenterOf(door), out = Vec3.atLowerCornerOf(state.getValue(DoorBlock.FACING).getNormal());
		return middle.add(out.scale(out.dot(middle.subtract(target.position())) > 0 ? 1.3 : -1.3));
	}

	@Override
	public Vec3 stage() {
		return target.position();
	}

	@Override
	public boolean attack() {
		return true;
	}

	@Override
	protected void run() {
		me.reach(true);
		me.steps(Intruder.Steps.HEAVY);
		me.look(target.getEyePosition(), 30);
		if (at % 5 == 1) {
			me.go(target.position(), Intruder.RUN);
		}
		if (!done && me.distanceTo(target) < 2.1) {
			done = true;
			grab(target, fate);
		}
	}
}
