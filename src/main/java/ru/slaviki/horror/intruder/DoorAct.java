package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Дверь, которую вы оставили открытой, закрыта. Открываете - захлопывается: её держат изнутри. */
public final class DoorAct extends Act {
	public static final String ID = "door";
	/** Столько ждёт хозяина и столько тиков даёт двери побыть открытой */
	private static final int WAITS = 20 * 50, HOLD = 7;
	/** А если рядом никого не слышно и не видно, столько: держать дверь не от кого */
	private static final int BORED = 20 * 25;
	private static final double NEAR = 16;

	private enum Part { COME, SHUT, WAIT, FACE }

	private final House.Opening door;
	private final House house;
	private final Vec3 in;
	/** Сколько раз ещё захлопнет */
	private int slams;
	private Part part = Part.COME;
	private int open;
	/** Когда в последний раз замечал кого-то рядом */
	private int comes;

	private DoorAct(Stage s, House.Opening door) {
		super(ID, s.level(), s.target());
		this.door = door;
		house = s.house();
		in = inside(door);
		slams = 1 + random.nextInt(2);
	}

	private static Vec3 inside(House.Opening door) {
		return door.stand(.5).subtract(Vec3.atLowerCornerOf(door.out().getNormal()).scale(2.1)).with(net.minecraft.core.Direction.Axis.Y, door.pos().getY());
	}

	static double weight(Stage s) {
		return s.house() != null && !StairsAct.tower(s) && !s.inside() && s.night() && s.outside() && gap(s) != null ? 1.4 : 0;
	}

	/** Открытая дверь пустого дома, к которой хозяин ещё не вернулся */
	private static House.Opening gap(Stage s) {
		if (s.level().players().stream().anyMatch(p -> !p.isSpectator() && s.house().contains(p.blockPosition()))) {
			return null;
		}
		return s.house().openings.stream().filter(o -> o.kind() == House.Kind.DOOR && open(s.level().getBlockState(o.pos())) && DoorBlock.isWoodenDoor(s.level().getBlockState(o.pos())))
				.filter(o -> s.target().position().distanceTo(o.center()) > 9 && s.target().position().distanceTo(o.center()) < 60)
				.filter(o -> Sight.standable(s.level(), BlockPos.containing(inside(o)))).findFirst().orElse(null);
	}

	private static boolean open(BlockState state) {
		return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.OPEN);
	}

	static DoorAct plan(Stage s) {
		House.Opening door = s.house() == null || !s.force() && StairsAct.tower(s) ? null : gap(s);
		return door == null ? null : new DoorAct(s, door);
	}

	@Override
	protected boolean posing() {
		return part != Part.COME;
	}

	@Override
	protected boolean shared() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return door.stand(1.2);
	}

	private void slam() {
		BlockState state = level.getBlockState(door.pos());
		if (state.getBlock() instanceof DoorBlock block && open(state)) {
			block.setOpen(me, level, state, door.pos(), false);
		}
	}

	@Override
	protected void run() {
		if (!(level.getBlockState(door.pos()).getBlock() instanceof DoorBlock)) {
			leave(Intruder.CREEP);      // дверь сломали
			return;
		}
		switch (part) {
			case COME -> {
				if (level.players().stream().anyMatch(p -> !p.isSpectator() && (house.contains(p.blockPosition()) || p.position().distanceTo(door.center()) < 6))) {
					leave(Intruder.CREEP);      // не успел: хозяин уже дома
				} else if (sneak(in, Intruder.WALK, .7, true)) {
					part = Part.SHUT;
					next();
				} else if (at > 20 * 60) {
					leave(Intruder.CREEP);
				}
			}
			case SHUT -> {
				me.turnTo(door.center(), 20);
				if (at == 12) {
					slam();
					scared(.1f);
					part = Part.WAIT;
					next();
				}
			}
			case WAIT -> {
				hold(in);
				me.turnTo(door.center(), 20);
				me.look(door.center().add(0, .4, 0), 10);
				open = open(level.getBlockState(door.pos())) ? open + 1 : 0;
				if (open == 0) {
					comes = cornered(NEAR) ? at : comes;
					if ((at > WAITS || at - comes > BORED) && !Sight.anyoneSees(level, me.position())) {
						ends("не дождался");
						leave(Intruder.CREEP);
					}
					return;
				}
				if (slams > 0 && open >= HOLD) {
					slams--;
					slam();
					sound(IntruderSounds.KNOCK_WOOD, door.center(), 1.2f, .75f);
					scared(.3f);
					at = comes = 0;
				} else if (slams == 0 && open >= 3) {
					part = Part.FACE;       // отпустил: теперь он прямо за порогом
					next();
				}
			}
			case FACE -> {
				ServerPlayer who = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && p.distanceTo(me) < 7)
						.min((a, b) -> Double.compare(a.distanceToSqr(me), b.distanceToSqr(me))).orElse(null);
				if (who != null) {
					me.turnTo(who.position(), 30);
					me.look(who.getEyePosition(), 30);
				}
				me.face(.3f, .2f);
				boolean seen = who != null && Sight.looks(who, me.eyes(), 45);
				if (seen && at > 6 || at > 60) {
					if (seen) {
						sting(who);
						scared(.6f);
						if (Memory.of(level).phase(level) > 2 && random.nextBoolean()) {
							follow(HuntAct.ID);
							return;
						}
					}
					leave(Intruder.RUN);
				}
			}
		}
	}

	/** Для тестов */
	boolean waits() {
		return part == Part.WAIT;
	}

	boolean faces() {
		return part == Part.FACE;
	}

	BlockPos where() {
		return door.pos();
	}
}
