package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.story.Vigil;

/**
 * Второй щелчок. Все вернулись и закрыли за собой дверь, а она открывается и закрывается ещё раз. Рука настоящая: он поднялся следом
 * через незакрытый люк и стоит у косяка. Закрыли люк, вышли на мостик, встали у двери - уходит, так и не тронув её.
 */
public final class SecondClickAct extends Act {
	public static final String ID = "click";
	/** Столько тиков в комнате должно быть спокойно, прежде чем он возьмётся за дверь */
	private static final int QUIET = 30, PATIENCE = 20 * 45;
	private static final int OPENS = 10, SHUTS = 26, GOES = 40;

	private enum Step { COME, CLIMB, RISE, WAIT, CLICK, DOWN }

	private final List<BlockPos> steps;
	private final BlockPos hatch, door;
	private final House house;
	private final Towers.Tower tower;
	private final Vec3 spot;
	private Step step = Step.COME;
	private int quiet;
	private boolean hurries, holds, under;

	private SecondClickAct(Stage s, StairsAct stairs, House.Opening door, Towers.Tower tower, Vec3 spot) {
		super(ID, s.level(), s.target());
		steps = stairs.steps();
		hatch = stairs.hatch();
		house = s.house();
		this.door = door.pos();
		this.tower = tower;
		this.spot = spot;
	}

	static SecondClickAct plan(Stage s) {
		House house = s.house();
		if (house == null || !house.contains(s.target().blockPosition()) || Memory.of(s.level()).gone(s.level())) {
			return null;
		}
		Towers.Tower tower = Towers.of(s.level()).near(s.target().blockPosition(), 12);
		House.Opening door = house.openings.stream().filter(o -> o.kind() == House.Kind.DOOR && shut(s.level().getBlockState(o.pos()))).findFirst().orElse(null);
		if (tower == null || tower.terminals.isEmpty() || !tower.talks() || door == null || !home(s.level().players(), house)) {
			return null;
		}
		StairsAct stairs = StairsAct.plan(s);
		if (stairs == null || !open(s.level().getBlockState(stairs.hatch()))) {
			return null;
		}
		Vec3 aside = door.beside(s.level(), .7);
		return new SecondClickAct(s, stairs, door, tower, aside != null ? aside : door.stand(s.level(), .7));
	}

	private static boolean open(BlockState hatch) {
		return hatch.getBlock() instanceof HatchBlock && hatch.getValue(TrapDoorBlock.OPEN);
	}

	private static boolean shut(BlockState state) {
		return state.getBlock() instanceof DoorBlock && DoorBlock.isWoodenDoor(state) && !state.getValue(DoorBlock.OPEN);
	}

	/** Все, кто не ушёл далеко, внутри: на мостике и на лестнице никого */
	private static boolean home(List<ServerPlayer> people, House house) {
		Vec3 middle = house.bounds.getCenter();
		return people.stream().filter(p -> p.isAlive() && !p.isSpectator() && Math.hypot(p.getX() - middle.x, p.getZ() - middle.z) < 64)
				.allMatch(p -> house.contains(p.blockPosition()));
	}

	/** Дверь трогает только сам, в свой черёд: открытая по дороге к косяку так и осталась бы настежь, и щелчка не случилось бы */
	@Override
	protected boolean opensDoors() {
		return false;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return Vec3.atBottomCenterOf(steps.getFirst());
	}

	@Override
	public void begin(Intruder body) {
		super.begin(body);
		me.steps(Intruder.Steps.SILENT);
	}

	@Override
	protected void run() {
		switch (step) {
			case COME -> {
				if (!home(level.players(), house) || cornered(6)) {
					leave(Intruder.RUN);
				} else if (sneak(stage(), Intruder.WALK, 1)) {
					to(Step.CLIMB);
				}
			}
			case CLIMB -> {
				if (given()) {
					down();
				} else if (StairsAct.walk(me, steps, true, 1, at)) {
					to(Step.RISE);
				} else if (at > 700) {
					fail();
				}
			}
			case RISE -> {
				if (given() || at > 260) {
					down();
				} else if (arriveSoft(spot, Intruder.CREEP, .7)) {
					// ступени под ним стонут, под людьми молчат: это слышно раньше двери
					level.playSound(null, hatch, StoryInit.MAST, SoundSource.BLOCKS, .8f, .85f);
					to(Step.WAIT);
				}
			}
			case WAIT -> {
				listen();
				if (given() || at > PATIENCE) {
					down();
				} else if ((quiet = calm() ? quiet + 1 : 0) > QUIET) {
					to(Step.CLICK);
				}
			}
			case CLICK -> click();
			case DOWN -> {
				if (!under && at < 240) {
					// обратно тем же путём, что пришёл: сбоку в проём не протиснуться, мешает откинутая крышка
					under = arriveSoft(Vec3.atBottomCenterOf(steps.getLast()), hurries ? Intruder.RUN : Intruder.WALK, .9);
				} else if (me.getY() > hatch.getY() - .6 && at < 440) {
					me.look(Vec3.atCenterOf(hatch), 14);
					me.shuffle(Vec3.atBottomCenterOf(hatch), .15);
				} else if (StairsAct.walk(me, steps, false, hurries ? Intruder.RUN : Intruder.WALK, at) || at > 900) {
					leave(hurries ? Intruder.RUN : Intruder.WALK);
				}
			}
		}
	}

	/** Затея сорвалась: люк перекрыли до него или кто-то вышел */
	private boolean given() {
		return step.compareTo(Step.WAIT) < 0 && !open(level.getBlockState(hatch)) || !home(level.players(), house);
	}

	private void down() {
		hurries = !home(level.players(), house);
		me.gesture(Gesture.NONE);
		me.bend(0);
		me.look(null, 12);
		to(Step.DOWN);
	}

	private void listen() {
		hold(spot);
		Vec3 leaf = Vec3.atCenterOf(door).add(0, .4, 0);
		me.turnTo(leaf, 10);
		me.look(leaf, 10);
		me.bend(.45f);
	}

	/** Дверь закрыта, у неё никого и никто на неё не смотрит */
	private boolean calm() {
		Vec3 leaf = Vec3.atCenterOf(door);
		return shut(level.getBlockState(door)) && level.players().stream().filter(p -> !p.isSpectator())
				.noneMatch(p -> p.position().distanceTo(leaf) < 2.6 || Sight.looks(p, leaf.add(0, .5, 0), 20));
	}

	private void click() {
		listen();
		if (at == OPENS - 6) {
			me.gesture(Gesture.WORK, (float) (door.getY() + 1.05 - me.getY()));
		}
		if (at == OPENS) {
			if (!shut(level.getBlockState(door)) || !home(level.players(), house)) {
				down();
				return;
			}
			holds = true;
			swing(true);
		}
		if (at == SHUTS) {
			swing(false);
			holds = false;
			scared(.3f);
			Vigil.of(level.getServer()).clicked(level, tower, Recorder.people(level, tower));
		}
		if (at == SHUTS + 6) {
			me.gesture(Gesture.NONE);
		}
		if (at > GOES) {
			down();
		}
	}

	private void swing(boolean open) {
		BlockState state = level.getBlockState(door);
		if (state.getBlock() instanceof DoorBlock block && state.getValue(DoorBlock.OPEN) != open) {
			block.setOpen(me, level, state, door, open);
		}
	}

	/** Дверь за собой закрывает, даже если его спугнули с рукой на ней */
	@Override
	protected void undo() {
		if (holds) {
			holds = false;
			swing(false);
		}
	}

	private void to(Step next) {
		step = next;
		next();
	}

	String state() {
		return step + " " + at + ", тихо " + quiet;
	}
}
