package ru.slaviki.horror.story;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Куда человек сейчас идёт по заданию. Двойник ведёт туда же: за тем, кто и так идёт по пути, идут охотнее всего */
public final class GoalSpot {
	private GoalSpot() {
	}

	/** null - цель без места. Высота не известна, берётся высота самого человека */
	public static BlockPos of(ServerLevel level, ServerPlayer player) {
		if (player.level() != level) {
			return null;
		}
		CompoundTag lead = Lead.of(level, Story.of(level), player);
		return lead.contains("X") ? new BlockPos(lead.getInt("X"), player.getBlockY(), lead.getInt("Z")) : null;
	}
}
