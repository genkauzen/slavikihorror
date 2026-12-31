package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Шаги по крыше: залез по стене, прошёл над головой, постоял ровно над человеком, спрыгнул */
public final class RoofAct extends Act {
	public static final String ID = "roof";
	private Ledge ledge;
	private int walks = 2;
	private int stage;
	private Vec3 goal;

	private RoofAct(Stage s, Ledge ledge) {
		super(ID, s.level(), s.target());
		this.ledge = ledge;
	}

	static RoofAct plan(Stage s) {
		AABB box = s.house().bounds;
		for (int i = 0; i < 16; i++) {
			Direction in = Direction.Plane.HORIZONTAL.getRandomDirection(s.random());
			// вдоль стены берёт любое место, не только середину
			double along = .15 + s.random().nextDouble() * .7;
			double x = in.getStepX() == 0 ? box.minX + box.getXsize() * along : in.getStepX() > 0 ? box.minX - 4 : box.maxX + 4;
			double z = in.getStepZ() == 0 ? box.minZ + box.getZsize() * along : in.getStepZ() > 0 ? box.minZ - 4 : box.maxZ + 4;
			Ledge ledge = Ledge.find(s.level(), BlockPos.containing(x, box.minY, z), in, 7);
			if (ledge != null) {
				return new RoofAct(s, ledge);
			}
		}
		return null;
	}

	@Override
	public Vec3 stage() {
		return ledge.foot();
	}

	@Override
	protected void run() {
		switch (stage) {
			case 0 -> {
				if (arrive(ledge.foot(), Intruder.CREEP * 1.1, 1.2)) {
					stage = 1;
					next();
				}
			}
			case 1 -> {
				if (me.haul(ledge)) {
					stage = 2;
					goal = above();
					me.steps(Intruder.Steps.HEAVY);
					if (ru.slaviki.horror.story.Towers.of(level).near(me.blockPosition(), 12) != null) {
						level.playSound(null, me.blockPosition(), ru.slaviki.horror.story.StoryInit.MAST, net.minecraft.sounds.SoundSource.BLOCKS, 1.4f, .9f + random.nextFloat() * .1f);
					}
					scared(.25f);
					next();
				} else if (at > 260) {
					fail();
				}
			}
			default -> {
				if (at == 14 && !me.go(goal, Intruder.WALK * .7)) {
					// крыша крутая: до верха ещё одна ступень, лезет и на неё
					Vec3 way = goal.subtract(me.position());
					Ledge next = Ledge.find(level, me.blockPosition(), Direction.getNearest(way.x, 0, way.z), 6);
					if (next != null) {
						ledge = next;
						stage = 0;
						next();
						return;
					}
				}
				if (at > 14 && arriveSoft(goal, Intruder.WALK * .7, .9) && at > 60 + random.nextInt(50)) {
					if (--walks > 0) {
						goal = above();
						next();
					} else {
						leave(Intruder.WALK);
					}
				}
				if (at > 260) {
					leave(Intruder.WALK);
				}
			}
		}
	}

	/** Крыша точно над тем местом, где он слышит человека */
	private Vec3 above() {
		Vec3 where = me.senses().of(target).where;
		if (where == null) {
			where = target.position();
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(where.add(random.nextGaussian() * 1.5, 0, random.nextGaussian() * 1.5)));
		return Vec3.atBottomCenterOf(top);
	}
}
