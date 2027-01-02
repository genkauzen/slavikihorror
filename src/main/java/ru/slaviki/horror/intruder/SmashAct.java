package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.GearState;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;

/** Идёт к камере нарочно, а не мимоходом. Охотнее всего к той, в которую прямо сейчас смотрят. Сама сцена - в Smash */
public final class SmashAct extends Act {
	public static final String ID = "camera";
	private final BlockPos camera;
	private final Vec3 first;
	private Smash smash;

	SmashAct(ServerLevel level, ServerPlayer target, BlockPos camera) {
		super(ID, level, target);
		this.camera = camera;
		this.first = level.getBlockEntity(camera) instanceof TripodEntity tripod ? Smash.first(level, tripod) : null;
	}

	/** Камера, за которую стоит взяться: та, что на экране у цели, иначе её же ближайшая. null - нет такой */
	private static BlockPos pick(Stage s) {
		BlockPos live = Watch.camera(s.target());
		if (live != null) {
			return s.level().isPositionEntityTicking(live) ? live : null;
		}
		BlockPos best = null;
		for (GearState.Tablet tablet : GearState.of(s.level().getServer()).tablets()) {
			for (GearState.Cam cam : tablet.cams) {
				BlockPos pos = cam.pos.pos();
				if (cam.pos.dimension() == s.level().dimension() && cam.works(s.level().getGameTime()) && pos.closerToCenterThan(s.target().position(), 60)
						&& s.level().isPositionEntityTicking(pos) && (best == null || pos.distSqr(s.target().blockPosition()) < best.distSqr(s.target().blockPosition()))) {
					best = pos;
				}
			}
		}
		return best;
	}

	static double weight(Stage s) {
		if (s.light() > .6 || !Smash.due(s.level()) || pick(s) == null) {
			return 0;
		}
		return Watch.camera(s.target()) != null ? 2.2 : .3;
	}

	static SmashAct plan(Stage s) {
		BlockPos pos = pick(s);
		if (pos == null || !(s.level().getBlockEntity(pos) instanceof TripodEntity tripod) || tripod.headless() || Sight.nearest(s.level(), pos.getCenter()) <= 9
				|| ru.slaviki.horror.two.Chapter.safe(s.level(), pos)) {
			return null;
		}
		SmashAct act = new SmashAct(s.level(), s.target(), pos);
		return act.first == null || !Stage.afoot(s.level(), act.first) ? null : act;
	}

	@Override
	public Vec3 stage() {
		return first;
	}

	/** Выходит сбоку от кадра и входит в него ногами: из воздуха посреди картинки не появляется. Пусто - пусть ищет режиссёр */
	@Override
	public List<Vec3> entries() {
		if (!(level.getBlockEntity(camera) instanceof TripodEntity tripod)) {
			return List.of();
		}
		record Way(Vec3 at, double worth) {
		}
		List<Way> ways = new ArrayList<>();
		for (int i = 0; i < 120 && ways.size() < 12; i++) {
			float yaw = random.nextFloat() * 360;
			BlockPos column = BlockPos.containing(Vec3.atCenterOf(camera).add(Vec3.directionFromRotation(0, yaw).scale(30 + random.nextInt(24))));
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			Vec3 at = Vec3.atBottomCenterOf(feet);
			if (Math.abs(at.y - camera.getY()) < 16 && Sight.standable(level, feet) && Sight.nearest(level, at) > 28 && !Sight.anyoneSees(level, at) && !Watch.films(level, at)) {
				ways.add(new Way(at, random.nextInt(60) + Math.abs(Math.abs(Mth.wrapDegrees(yaw - tripod.yaw())) - 80)));
			}
		}
		return ways.stream().sorted(Comparator.comparingDouble(Way::worth)).limit(6).map(Way::at).toList();
	}

	/** Ближе скольких блоков к камере чужой взгляд его уже не останавливает */
	private static final double BUSY = 12;

	/** Занят камерой и на взгляды не отвлекается, иначе сбоку этого никто бы не увидел. Сорвать сцену можно, подойдя вплотную, а после захвата нельзя */
	@Override
	protected boolean posing() {
		return smash != null && (me.feasts() != null || camera.closerToCenterThan(me.position(), BUSY));
	}

	/** Камера в руке: доест, даже если тот, к кому он шёл, вышел из игры */
	@Override
	protected boolean shared() {
		return smash != null && smash.holds();
	}

	@Override
	protected void run() {
		if (smash == null) {
			smash = Smash.at(level, me, camera);
			if (smash == null) {
				fail();
				return;
			}
		}
		if (!smash.tick()) {
			return;
		}
		Smash done = smash;
		smash = null;
		if (done.ate()) {
			scared(.5f);
			leave(Intruder.WALK);
		} else if (done.refused()) {
			fail();
		} else {
			leave(cornered(5) ? Intruder.RUN : Intruder.WALK);
		}
	}

	/** Ударили, ослепили, позвали прочь: камера на штативе цела, а та, что в руке, уже нет */
	@Override
	protected void leave(double pace) {
		undo();
		super.leave(pace);
	}

	@Override
	protected void undo() {
		if (smash != null) {
			smash.stop();
			smash = null;
		}
	}
}
