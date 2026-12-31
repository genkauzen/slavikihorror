package ru.slaviki.horror.intruder;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Вежливый гость: подошёл шагом человека, постучал три раза, ждёт. Уходит. На снегу следы ведут к двери, а обратных нет.
 * Приёмы: ожидание сильнее удара; почти правильно.
 */
public final class GuestAct extends Act {
	public static final String ID = "guest";

	private enum Part { COME, KNOCK, WAIT, MEET, GONE }

	private static final int KNOCKS = 3, APART = 16;
	private final House house;
	private final House.Opening door;
	private final Vec3 stand;
	private final int waits;
	private Part part = Part.COME;

	private GuestAct(Stage s, House.Opening door) {
		super(ID, s.level(), s.target());
		this.door = door;
		house = s.house();
		stand = door.stand(level, 1.25);
		waits = 20 * (9 + random.nextInt(8));
	}

	private static House.Opening door(Stage s) {
		return s.house() == null ? null : s.house().openings.stream().filter(o -> o.kind() == House.Kind.DOOR && closed(s.level().getBlockState(o.pos())))
				.min(java.util.Comparator.comparingDouble(o -> o.center().distanceTo(s.target().position()))).orElse(null);
	}

	private static boolean closed(BlockState state) {
		return state.getBlock() instanceof DoorBlock && !state.getValue(DoorBlock.OPEN);
	}

	static double weight(Stage s) {
		return s.inside() && s.night() && !StairsAct.tower(s) && door(s) != null ? .7 * s.drawn() : 0;
	}

	static GuestAct plan(Stage s) {
		if (!s.force() && StairsAct.tower(s)) {
			return null;
		}
		House.Opening door = door(s);
		if (door == null) {
			return null;
		}
		GuestAct act = new GuestAct(s, door);
		return s.force() || Stage.afoot(s.level(), act.stand) ? act : null;
	}

	@Override
	protected boolean posing() {
		return part != Part.COME;
	}

	@Override
	protected boolean listens() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return stand;
	}

	@Override
	protected void run() {
		Vec3 inside = door.center().subtract(Vec3.atLowerCornerOf(door.out().getNormal()).scale(3)).add(0, 1, 0);
		if (part != Part.COME && part != Part.GONE) {
			me.getNavigation().stop();
			me.shuffle(stand, .09);
			me.turnTo(door.center(), 9);
			if (part != Part.MEET && !closed(level.getBlockState(door.pos()))) {
				part = Part.MEET;       // открыли. Он всё ещё здесь
				next();
			} else if (part != Part.MEET && cornered(5) && !house.contains(target.blockPosition())) {
				scared(.3f);
				vanish();
				return;
			}
		}
		switch (part) {
			case COME -> {
				if (!closed(level.getBlockState(door.pos()))) {
					fail();
					return;
				}
				me.shoes(true);
				if (me.position().distanceTo(stand) < 16) {
					me.steps(Intruder.Steps.PLAYER);
				}
				me.look(door.center().add(0, 1, 0), 8);
				if (arrive(stand, Intruder.CREEP * 1.15, .9)) {
					part = Part.KNOCK;
					next();
				}
			}
			case KNOCK -> {
				me.bend(.2f);
				me.look(door.center().add(0, 1, 0), 8);
				me.raiseHand((float) (door.pos().getY() + 1.5 - me.getY()));
				int since = at - 24, n = since / APART;
				if (since >= 0 && since % APART == 0 && n < KNOCKS) {
					me.tap();
				}
				if (since >= 0 && since % APART == 2 && n < KNOCKS) {
					sound(IntruderSounds.KNOCK_WOOD, door.center(), 1, 1);
					wake();
				}
				if (since > KNOCKS * APART + 6) {
					me.raiseHand(0);
					scared(.2f);
					part = Part.WAIT;
					next();
				}
			}
			case WAIT -> {
				// как воспитанный человек: отступил на полшага, руки опущены, голова чуть склонена
				me.bend(.12f);
				me.look(inside, 5);
				me.face(0, at > waits / 2 ? .14f : 0);
				if (at > waits) {
					vanish();
				}
			}
			case MEET -> {
				ServerPlayer near = level.players().stream().filter(p -> !p.isSpectator()).min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(me))).orElse(target);
				me.raiseHand(0);
				me.look(near.getEyePosition(), 7);
				me.bend(Math.min(.55f, at * .02f));       // кланяется
				me.face(0, .1f);
				if (at == 6) {
					sting(near);
					scared(.6f);
				}
				if (at > 34 || at > 10 && near.distanceTo(me) < 1.7) {
					vanish();
				}
			}
			case GONE -> leave(Intruder.WALK);
		}
	}

	/** Уходит не по земле: прыжком туда, где его не видно, и следов больше не оставляет */
	private void vanish() {
		me.traceless = true;
		me.raiseHand(0);
		me.bend(0);
		me.face(0, 0);
		me.steps(Intruder.Steps.SILENT);
		scared(.15f);
		part = Part.GONE;
		next();
		if (!leapAway(true)) {
			leave(Intruder.CREEP);
		}
	}
}
