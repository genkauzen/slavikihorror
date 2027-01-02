package ru.slaviki.horror.two;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Поезд, которого нет: чёрный тепловоз с фарой и четыре вагона со светлыми окнами, в окнах сорок два силуэта.
 * Едет на запад (в сторону -x). Всё висит на одном невидимом корне, поэтому по сети ходит одна точка, а не полсотни.
 */
public final class GhostTrain {
	public static final String KIND = "train";
	/** От фары до последнего буфера; силуэтов ровно столько, сколько билетов и ещё один */
	public static final int LENGTH = 66, PEOPLE = 42;
	private static final int ENGINE = 12, CAR = 12, STEP = 13;
	/** Чуть шире настоящих вагонов: сквозь них он и проходит */
	private static final float HALF = 2.65f, HIGH = 5.3f;

	private final Display.BlockDisplay root;

	private GhostTrain(Display.BlockDisplay root) {
		this.root = root;
	}

	/** nose - середина рельсов под носом тепловоза */
	public static GhostTrain put(ServerLevel level, Vec3 nose) {
		Display.BlockDisplay root = Props.block(level, KIND, Blocks.AIR.defaultBlockState(), nose, new Vector3f(), new Vector3f(1), false);
		root.setPosRotInterpolationDuration(3);
		root.setViewRange(4);
		List<Entity> parts = new ArrayList<>();
		box(level, nose, parts, Blocks.BLACK_CONCRETE, 0, 1, -HALF, ENGINE, 3.2f, HALF * 2, false);
		box(level, nose, parts, Blocks.BLACK_CONCRETE, 1.5f, 4.2f, -2, 4, 1.4f, 4, false);
		box(level, nose, parts, Blocks.OCHRE_FROGLIGHT, -.12f, 3, -.55f, .2f, 1.1f, 1.1f, true);
		for (int s : new int[]{-1, 1}) {
			box(level, nose, parts, Blocks.OCHRE_FROGLIGHT, -.1f, 1.5f, s * 1.9f - .25f, .2f, .5f, .5f, true);
		}
		int left = PEOPLE;
		for (int car = 0; car < 4; car++) {
			float x = ENGINE + 1 + car * STEP;
			box(level, nose, parts, Blocks.BLACK_CONCRETE, x, 1, -HALF, CAR, 2, HALF * 2, false);
			box(level, nose, parts, Blocks.BLACK_CONCRETE, x, 4.2f, -HALF, CAR, HIGH - 4.2f, HALF * 2, false);
			box(level, nose, parts, Blocks.OCHRE_FROGLIGHT, x + .3f, 3, -HALF + .08f, CAR - .6f, 1.2f, HALF * 2 - .16f, true);
			int here = Math.min(left, car % 3 == 0 ? 10 : 11);
			left -= here;
			for (int i = 0; i < here; i++) {
				float at = x + .55f + i * 1.04f, tall = .78f + (i * 7 + car * 3) % 5 * .07f;
				// плечи и голова; последний в последнем вагоне стоит
				boolean last = car == 3 && i == here - 1;
				box(level, nose, parts, Blocks.BLACK_CONCRETE, at, 3, -HALF + .03f, .62f, last ? .7f : tall - .4f, HALF * 2 - .06f, false);
				box(level, nose, parts, Blocks.BLACK_CONCRETE, at + .15f, last ? 3.7f : 3 + tall - .4f, -HALF + .03f, .32f, .36f, HALF * 2 - .06f, false);
			}
		}
		parts.forEach(part -> part.startRiding(root, true));
		return new GhostTrain(root);
	}

	private static void box(ServerLevel level, Vec3 nose, List<Entity> parts, Block block, float x, float y, float z, float w, float h, float d, boolean bright) {
		Display part = Props.block(level, KIND, block.defaultBlockState(), nose, new Vector3f(x, y, z), new Vector3f(w, h, d), bright);
		part.setViewRange(4);
		parts.add(part);
	}

	public void move(Vec3 nose) {
		if (!root.isRemoved()) {
			root.setPos(nose);
		}
	}

	public void remove() {
		List.copyOf(root.getPassengers()).forEach(Entity::discard);
		root.discard();
	}
}
