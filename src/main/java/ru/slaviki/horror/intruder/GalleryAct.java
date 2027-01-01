package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.ShutterBlock;

/**
 * Мостик вышки. Люк остался открытым - он поднимается тихо, а шаги слышны уже вокруг комнаты. Обходит окна и захлопывает ставни одну за другой,
 * у последнего окна стоит лицом к стеклу. Потом дёргает ручку и уходит, а люк за собой закрывает.
 * Закрытый люк держит его внизу: там он только слушает ({@link StairsAct}).
 */
public final class GalleryAct extends Act {
	public static final String ID = "gallery";
	private static final int SLAM = 16, FACE = 46, RATTLE = 60;

	private enum Step { COME, CLIMB, RISE, ROUND, WINDOW, DOOR, BACK, DOWN }

	private final List<BlockPos> steps;
	private final BlockPos hatch;
	private final List<House.Opening> windows;
	private final House.Opening door;
	private final House house;
	/** Где он встаёт на мостике, выйдя из люка */
	private final Vec3 landing;
	private Step step = Step.COME;
	private int window;
	private boolean hurries;

	private GalleryAct(Stage s, StairsAct stairs, Vec3 landing, List<House.Opening> windows, House.Opening door) {
		super(ID, s.level(), s.target());
		steps = stairs.steps();
		hatch = stairs.hatch();
		house = s.house();
		this.landing = landing;
		this.windows = windows;
		this.door = door;
	}

	/** null - не вышка, люк закрыт или обходить нечего */
	static GalleryAct plan(Stage s) {
		StairsAct stairs = s.house() == null ? null : StairsAct.plan(s);
		if (stairs == null || !open(s.level().getBlockState(stairs.hatch()))) {
			return null;
		}
		Vec3 landing = landing(s, stairs.hatch());
		if (landing == null) {
			return null;
		}
		// от люка в одну сторону по кругу, чтобы по шагам было слышно, какое окно следующее
		Vec3 middle = s.house().bounds.getCenter();
		boolean back = s.random().nextBoolean();
		double from = angle(landing, middle);
		List<House.Opening> windows = new ArrayList<>(s.house().openings.stream().filter(o -> o.kind() == House.Kind.WINDOW && !o.shut(s.level())).toList());
		windows.sort(Comparator.comparingDouble(o -> Math.floorMod((int) ((back ? -1 : 1) * (angle(o.center(), middle) - from)), 360)));
		House.Opening door = s.house().openings.stream().filter(o -> o.kind() == House.Kind.DOOR).findFirst().orElse(null);
		return windows.isEmpty() && door == null ? null : new GalleryAct(s, stairs, landing, windows, door);
	}

	private static double angle(Vec3 at, Vec3 middle) {
		return Math.toDegrees(Math.atan2(at.z - middle.z, at.x - middle.x));
	}

	private static boolean open(BlockState state) {
		return state.getBlock() instanceof HatchBlock && state.getValue(TrapDoorBlock.OPEN);
	}

	private static Vec3 landing(Stage s, BlockPos hatch) {
		return BlockPos.betweenClosedStream(hatch.offset(-3, 1, -3), hatch.offset(3, 1, 3)).filter(p -> Sight.standable(s.level(), p) && !s.house().contains(p))
				.map(Vec3::atBottomCenterOf).filter(p -> p.distanceTo(Vec3.atCenterOf(hatch)) > 1.2)
				.min(Comparator.comparingDouble(p -> p.distanceTo(Vec3.atCenterOf(hatch)))).orElse(null);
	}

	/** Обходит снаружи: напрямик к дальним окнам ближе сквозь комнату, но войти он может только налётом, это уже другая сцена */
	@Override
	protected boolean opensDoors() {
		return false;
	}

	@Override
	public Vec3 stage() {
		return Vec3.atBottomCenterOf(steps.getFirst());
	}

	@Override
	protected void run() {
		switch (step) {
			case COME -> {
				if (cornered(8)) {
					leave(Intruder.RUN);
				} else if (sneak(stage(), Intruder.WALK, 1)) {
					to(Step.CLIMB);
				}
			}
			case CLIMB -> {
				if (!open(level.getBlockState(hatch))) {
					// закрыли перед ним: стоит под крышкой и уходит
					scared(.2f);
					to(Step.DOWN);
				} else if (StairsAct.walk(me, steps, true, 1, at)) {
					to(Step.RISE);
				} else if (at > 700) {
					fail();
				}
			}
			case RISE -> {
				if (!open(level.getBlockState(hatch))) {
					to(Step.DOWN);
				} else if (arriveSoft(landing, Intruder.CREEP, .9)) {
					// до сих пор было тихо, а теперь доски мостика
					me.steps(Intruder.Steps.HEAVY);
					level.playSound(null, hatch, ru.slaviki.horror.story.StoryInit.MAST, net.minecraft.sounds.SoundSource.BLOCKS, 1.2f, .85f);
					wake();
					scared(.2f);
					to(windows.isEmpty() ? Step.DOOR : Step.ROUND);
				} else if (at > 200) {
					to(Step.DOWN);
				}
			}
			case ROUND -> {
				House.Opening now = windows.get(window);
				if (arriveSoft(now.stand(level, .9), Intruder.WALK * .8, .8)) {
					to(Step.WINDOW);
				} else if (at > 160) {
					after();
				}
			}
			case WINDOW -> window(windows.get(window));
			case DOOR -> door();
			case BACK -> {
				if (arriveSoft(landing, hurries ? Intruder.RUN : Intruder.WALK, 1) || at > 200) {
					to(Step.DOWN);
				}
			}
			case DOWN -> {
				if (me.getY() > hatch.getY() - .6 && at < 200) {
					// с досок в проём и на ступени под ним
					me.look(Vec3.atCenterOf(hatch), 14);
					me.shuffle(Vec3.atBottomCenterOf(hatch), .15);
				} else if (StairsAct.walk(me, steps, false, hurries ? Intruder.RUN : Intruder.WALK, at) || at > 900) {
					leave(hurries ? Intruder.RUN : Intruder.CREEP);
				} else if (me.getY() < hatch.getY() - 2.2 && open(level.getBlockState(hatch))) {
					HatchBlock.shut(level, hatch);      // утром люк закрыт, хотя никто его не закрывал
				}
			}
		}
	}

	/** У окна: взгляд внутрь и удар ставнями. Последнее окно, или то, за которым стоят, - сначала лицом к лицу. */
	private void window(House.Opening now) {
		me.turnTo(now.center(), 14);
		ServerPlayer inside = level.players().stream().filter(p -> !p.isSpectator() && house.contains(p.blockPosition()) && p.position().distanceTo(now.center()) < 4.5 && Sight.clear(level, me.eyes(), p.getEyePosition()))
				.min(Comparator.comparingDouble(me::distanceToSqr)).orElse(null);
		boolean stays = window == windows.size() - 1 || inside != null;
		int slam = stays ? FACE : SLAM;
		me.look(inside != null ? inside.getEyePosition() : now.center().add(0, .4, 0), 16);
		if (at == 4) {
			me.bend(stays ? .15f : .3f);
		}
		if (stays && at == slam - 12) {
			me.face(.35f, .2f);
			if (inside != null && Sight.looks(inside, me.eyes(), 40)) {
				sting(inside);
				scared(.3f);
			}
		}
		if (at == slam - 5) {
			me.raiseHand((float) (now.center().y + .3 - me.getY()));
		}
		if (at == slam) {
			me.tap();
			BlockPos shutter = now.pos().relative(now.out());
			if (!ShutterBlock.slam(level, shutter)) {
				level.playSound(null, now.pos(), IntruderSounds.KNOCK_GLASS, net.minecraft.sounds.SoundSource.HOSTILE, 1.1f, .8f);
			}
			scared(.15f);
		}
		if (at >= slam + 10) {
			me.raiseHand(0);
			me.bend(0);
			me.face(0, 0);
			me.look(null, 10);
			after();
		}
	}

	private void after() {
		to(++window < windows.size() ? Step.ROUND : door != null ? Step.DOOR : Step.BACK);
	}

	/** Дёргает ручку. Дальше либо уходит, либо, когда охота уже началась, входит. */
	private void door() {
		if (me.position().distanceTo(door.stand(level, .7)) > 1.1 && at < 160) {
			arriveSoft(door.stand(level, .7), Intruder.WALK * .8, .9);
			tried = at;
			return;
		}
		int spent = at - tried;
		hold(door.stand(level, .7));
		me.turnTo(door.center(), 16);
		me.look(door.center(), 16);
		if (spent == 6) {
			me.raiseHand((float) (door.center().y - me.getY()));
		}
		if (spent == 14 || spent == 22 || spent == 27 || spent == 44) {
			me.tap();
			level.playSound(null, door.pos(), spent == 44 ? IntruderSounds.KNOCK_WOOD : IntruderSounds.HANDLE, net.minecraft.sounds.SoundSource.HOSTILE, 1.1f, spent == 44 ? .7f : .95f + random.nextFloat() * .1f);
			scared(.05f);
		}
		if (spent > RATTLE) {
			me.raiseHand(0);
			Memory memory = Memory.of(level);
			if (memory.phase(level) > 2 && !memory.calm(level) && random.nextInt(5) < 2) {
				follow(BurstAct.ID);
			} else {
				to(Step.BACK);
			}
		}
	}

	private int tried;

	private void to(Step next) {
		step = next;
		next();
	}

	String state() {
		return step + " " + at + ", окно " + window + " из " + windows.size() + ", выходит к " + BlockPos.containing(landing).subtract(hatch).toShortString();
	}
}
