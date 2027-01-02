package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.park.Atlas;

/**
 * Завал: впереди на лесной дороге трещит и падает сухая ель. Он стоит в стороне за стволами и ждёт, пока выйдут.
 * Ответ: топор, снегоуборщик или объезд. Не вышли - постоит и уйдёт. Ствол остаётся, пока его не уберут.
 * Приёмы: преграда там, где торопятся; ожидание сильнее удара.
 */
public final class BlockadeAct extends Act {
	public static final String ID = "blockade";
	private static final int WAITS = 20 * 60 * 3;

	private enum Part { COME, WAIT, NEAR }

	private final List<BlockPos> bed;
	private final Vec3 middle, cover;
	private Roadbook.Tree tree;
	private Part part = Part.COME;
	private int out;

	private BlockadeAct(Stage s, List<BlockPos> bed, Vec3 cover) {
		super(ID, s.level(), s.target());
		this.bed = bed;
		this.cover = cover;
		middle = Vec3.atBottomCenterOf(bed.get(bed.size() / 2));
	}

	private static boolean wooded(Ways.Lane lane) {
		return lane != null && (lane.way() == Atlas.Way.FOREST || lane.way() == Atlas.Way.DIRT);
	}

	static double weight(Stage s) {
		if (s.light() > .5 || Wheels.deadly(s.level()) || s.inside() || Ways.place(s.target().position()) != null || !wooded(Ways.lane(s.target().position(), 3)) || Roadbook.of(s.level()).blocked(s.level())) {
			return 0;
		}
		return Wheels.ridden(s.target()) != null ? 1.5 : .5;
	}

	static BlockadeAct plan(Stage s) {
		Vec3 way = Roadbook.of(s.level()).heading(s.target());
		for (double far : s.force() ? new double[]{72, 56, 42, 30, 20} : new double[]{96, 84, 72, 60, 48}) {
			Ways.Lane lane = Ways.ahead(s.target().position(), way, far);
			if (!wooded(lane) || Ways.place(lane.axis()) != null) {
				continue;
			}
			List<BlockPos> bed = Props.bed(s.level(), lane);
			if (bed.isEmpty() || bed.stream().anyMatch(pos -> Sight.anyoneSees(s.level(), Vec3.atBottomCenterOf(pos)))) {
				continue;       // дерево на глазах не возникает: слышно, как упало, а видно уже лежащим
			}
			Vec3 middle = Vec3.atBottomCenterOf(bed.get(bed.size() / 2));
			Vec3 cover = Stage.spot(s.level(), middle, 9, 18, p -> {
				Ways.Lane near = Ways.lane(p, 3);
				return near != null || Sight.anyoneSees(s.level(), p) ? 0 : (Sight.clear(s.level(), middle.add(0, 1.6, 0), p.add(0, 2.4, 0), 1) ? 1 : 2.5) + s.random().nextDouble();
			});
			if (cover != null) {
				return new BlockadeAct(s, bed, cover);
			}
		}
		return null;
	}

	@Override
	public Vec3 stage() {
		return cover;
	}

	@Override
	public List<Vec3> entries() {
		return Ways.edges(level, cover, 14);
	}

	@Override
	protected boolean shared() {
		return true;
	}

	boolean fallen() {
		return tree != null;
	}

	@Override
	protected void run() {
		me.steps(Intruder.Steps.SILENT);
		if (part == Part.COME) {
			boolean there = arriveSoft(cover, Intruder.WALK, 1.2);
			if (tree == null && (there || at > 20 * 3)) {
				if (bed.stream().anyMatch(pos -> Sight.anyoneSees(level, Vec3.atBottomCenterOf(pos)) || level.getBlockState(pos).isSolid())) {
					fail();       // уже смотрят туда или место заняли
					return;
				}
				tree = Props.fell(level, bed, Night.day(level.getDayTime()));
				level.playSound(null, middle.x, middle.y + 1, middle.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, net.minecraft.sounds.SoundSource.BLOCKS, 4, .5f);
				scared(.1f);
			}
			if (there && tree != null) {
				part = Part.WAIT;
				next();
			} else if (at > 20 * 30) {
				leave(Intruder.CREEP);
			}
			return;
		}
		ServerPlayer near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).min(java.util.Comparator.comparingDouble(p -> p.position().distanceToSqr(middle))).orElse(null);
		double far = near == null ? 999 : near.position().distanceTo(middle);
		if (part == Part.WAIT) {
			hold(cover);
			me.turnTo(middle, 8);
			me.look(near != null && far < 40 ? near.getEyePosition() : middle.add(0, 1, 0), 5);
			if (cornered(7)) {
				scared(.45f);
				foiled("нашли за деревьями");
				leave(Intruder.RUN);
				return;
			}
			if (stared(18)) {
				return;
			}
			// сидят в машине - ждёт. Вышли и подошли к стволу - его черёд
			out = near != null && far < 12 && near.getVehicle() == null ? out + 1 : 0;
			if (out > 50) {
				part = Part.NEAR;
				prey = near;
				next();
			} else if (at > WAITS) {
				ends(far < 40 ? "не вышли" : "не доехали");
				leave(Intruder.CREEP);
			}
			return;
		}
		// пока они рубят, за спиной хрустит, и дальше он берётся за того, кто вышел
		if (at == 1) {
			sound(IntruderSounds.FAR, me.position(), 1.2f, .9f);
			scared(.35f);
		}
		hold(cover);
		if (at > 30) {
			ends("вышли к дереву");
			Memory memory = Memory.of(level);
			if (memory.phase(level) >= 3 && !memory.peaceful(level) && memory.evening(level) == Evening.HUNT) {
				follow(HuntAct.ID);
			} else if (Roadbook.of(level).parked(level, prey, PassengerAct.GAP, false) != null) {
				follow(PassengerAct.ID);      // машина осталась пустой
			} else {
				follow(FollowAct.ID);
			}
		}
	}
}
