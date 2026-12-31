package ru.slaviki.horror.intruder.path;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Ledge;

/** Готовая дорога по клеткам. ticks - сколько идти, open и watched - сколько клеток на виду и под взглядом. */
public record Route(List<Step> steps, boolean arrives, double ticks, int open, int watched) {
	public enum Move { WALK, DROP, LEDGE, LADDER, LEAP }

	/** Клетка и то, как в неё попадают из предыдущей */
	public record Step(BlockPos pos, Move move, Ledge ledge, byte seen) {
		public Vec3 feet() {
			return Vec3.atBottomCenterOf(pos);
		}
	}

	public BlockPos end() {
		return steps.getLast().pos;
	}
}
