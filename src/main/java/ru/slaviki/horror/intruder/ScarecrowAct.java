package ru.slaviki.horror.intruder;

import net.minecraft.world.phys.Vec3;

/**
 * Ф1: днём посреди поляны стоит чучело: висит локтями на перекладине, которой нет, голова на груди. Вчера его не было. Пока смотрят, это просто чучело.
 * Каждый раз, когда все отвернулись, оно ближе. Подошёл вплотную - голова поднимается.
 */
public final class ScarecrowAct extends Act {
	public static final String ID = "scarecrow";
	/** Ближе этого само не подходит */
	private static final double CLOSEST = 9;
	private final Vec3 first;
	private Vec3 place;
	private int noticed;
	private int unseen;
	private int moves;
	private int awake;

	public ScarecrowAct(Stage s, Vec3 at) {
		super(ID, s.level(), s.target());
		first = place = at;
	}

	static ScarecrowAct plan(Stage s) {
		Vec3 eye = s.target().getEyePosition();
		// на открытом месте: его должны заметить сами
		Vec3 at = Stage.spot(s.level(), s.target().position(), 20, 34, p -> Sight.anyoneSees(s.level(), p) || Sight.nearest(s.level(), p) < 18
				|| !Sight.clear(s.level(), eye, p.add(0, 2.8, 0), 1) || !Sight.clear(s.level(), eye, p.add(0, 1.2, 0), 1) || !open(s, p) ? 0 : 1 + s.random().nextDouble());
		return at == null ? null : new ScarecrowAct(s, at);
	}

	/** Локтям есть где торчать */
	private static boolean open(Stage s, Vec3 p) {
		return s.level().noCollision(new net.minecraft.world.phys.AABB(p.x - 1.9, p.y + 1.1, p.z - 1.9, p.x + 1.9, p.y + 4, p.z + 1.9));
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return first;
	}

	@Override
	public Vec3 entry() {
		return first;
	}

	@Override
	protected void run() {
		double near = Sight.nearest(level, me.position());
		if (awake > 0) {
			// подошли: руки ещё висят, а голова уже смотрит. Потом они падают, и только потом он срывается с места
			me.look(target.getEyePosition(), awake < 24 ? 2.5f : 14);
			me.face(awake > 30 ? .5f : 0, awake > 14 ? .3f : 0);
			if (awake == 39) {
				me.cross(false);
			}
			if (++awake > 46) {
				scared(.7f);
				if (Memory.of(level).phase(level) > 2 && level.getBrightness(net.minecraft.world.level.LightLayer.SKY, me.blockPosition()) - level.getSkyDarken() < 7) {
					follow(HuntAct.ID);
				} else {
					leave(Intruder.RUN);
				}
			}
			return;
		}
		me.cross(true);
		me.steps(Intruder.Steps.SILENT);
		hold(place);
		if (at == 1) {
			face();
		}
		me.look(me.position().add(Vec3.directionFromRotation(0, me.getYRot()).scale(1.4)).add(0, .4, 0), 30);
		me.face(0, .22f);
		if (watcher(35) != null) {
			unseen = 0;
			if (++noticed == 8) {
				scared(.15f);
			}
			if (near < 5) {
				awake = 1;
				sting(target);
			}
			return;
		}
		if (near > 75 && unseen > 40 && !Sight.anyoneSees(level, me.position())) {
			leave(Intruder.CREEP);
			return;
		}
		if (++unseen < 45 || noticed < 12 || Sight.anyoneSees(level, me.position())) {
			if (at > 20 * 150 && unseen > 40) {
				leave(Intruder.CREEP);      // так и не заметили
			}
			return;
		}
		if (moves >= 4 || near < CLOSEST + 2) {
			// в последний раз обернулись, а поляна пуста: это страшнее, чем если бы он бросился
			scared(.35f);
			leave(Intruder.RUN);
			return;
		}
		Vec3 eye = target.getEyePosition();
		double now = me.distanceTo(target);
		Vec3 next = Stage.spot(level, me.position().lerp(target.position(), Math.min(.6, 6 / now)), 0, 5, p -> {
			double far = p.distanceTo(target.position());
			return far > now - 3 || far < CLOSEST || Sight.nearest(level, p) < CLOSEST || Sight.anyoneSees(level, p) || !Sight.clear(level, eye, p.add(0, 2.8, 0), 1) ? 0 : 1 + random.nextDouble();
		});
		unseen = 0;
		if (next != null) {
			moves++;
			place = next;
			noticed = 0;
			scared(.12f);
			me.moveTo(next.x, next.y, next.z);
			face();
		}
	}

	/** Лицом к человеку, но всем телом сразу: чучело не поворачивается */
	private void face() {
		Vec3 to = target.position().subtract(me.position());
		float yaw = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90;
		me.setYRot(yaw);
		me.setYBodyRot(yaw);
		me.setYHeadRot(yaw);
	}
}
