package ru.slaviki.horror.intruder;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Просто уйти: запасной конец, когда продолжить сцену не вышло */
final class AwayAct extends Act {
	AwayAct(ServerLevel level, ServerPlayer target) {
		super("away", level, target);
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return target.position();
	}

	@Override
	protected void run() {
		leave(Intruder.WALK);
	}
}
