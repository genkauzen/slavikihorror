package ru.slaviki.horror.intruder;

import java.util.Comparator;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * Счёт: мелом на двери дома, где ночуют, число жильцов. На одного больше. Мелок он роняет тут же, на снег.
 * Стёрли - просто стёрли. Исправили верно - этой ночью он проходит мимо.
 * Приёмы: почти правильно; правило, которое надо угадать.
 */
public final class ChalkAct extends Act {
	public static final String ID = "chalk";
	private static final int WRITES = 54;

	private final House house;
	private final House.Opening door;
	private final BlockPos mark;
	private final Vec3 stand;
	private boolean there;

	private ChalkAct(Stage s, House.Opening door) {
		super(ID, s.level(), s.target());
		this.door = door;
		house = s.house();
		mark = mark(level, door);
		stand = door.stand(level, 1.3);
	}

	/** Середина двери, а если она утоплена в проём - стена рядом на той же высоте. null - писать не на чем */
	private static BlockPos mark(ServerLevel level, House.Opening door) {
		BlockPos on = level.getBlockState(door.pos()).getBlock() instanceof DoorBlock && level.getBlockState(door.pos()).getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? door.pos() : door.pos().above();
		BlockPos front = on.relative(door.out());
		for (BlockPos at : new BlockPos[]{front, front.relative(door.out().getClockWise()), front.relative(door.out().getCounterClockWise())}) {
			if (ChalkBlock.room(level, at, door.out())) {
				return at;
			}
		}
		return null;
	}

	private static House.Opening door(Stage s) {
		return s.house() == null ? null : s.house().openings.stream().filter(o -> o.kind() == House.Kind.DOOR && closed(s.level().getBlockState(o.pos())) && mark(s.level(), o) != null)
				.min(Comparator.comparingDouble(o -> o.center().distanceTo(s.target().position()))).orElse(null);
	}

	private static boolean closed(BlockState state) {
		return state.getBlock() instanceof DoorBlock && !state.getValue(DoorBlock.OPEN);
	}

	static double weight(Stage s) {
		if (!s.inside() || !s.night() || StairsAct.tower(s)) {
			return 0;
		}
		Roadbook book = Roadbook.of(s.level());
		return book.chalkOf == Roadbook.tonight(s.level()) || door(s) == null ? 0 : 1.1;
	}

	static ChalkAct plan(Stage s) {
		House.Opening door = !s.force() && StairsAct.tower(s) ? null : door(s);
		if (door == null) {
			return null;
		}
		ChalkAct act = new ChalkAct(s, door);
		return s.force() || Stage.afoot(s.level(), act.stand) ? act : null;
	}

	@Override
	protected boolean listens() {
		return true;
	}

	@Override
	protected boolean opensDoors() {
		return false;
	}

	@Override
	public Vec3 stage() {
		return stand;
	}

	BlockPos mark() {
		return mark;
	}

	@Override
	protected void run() {
		if (cornered(5) && level.players().stream().anyMatch(p -> !house.contains(p.blockPosition()) && p.distanceTo(me) < 6)) {
			scared(.4f);
			foiled("застали у двери");
			leave(Intruder.RUN);
			return;
		}
		if (!there) {
			me.steps(Intruder.Steps.SILENT);
			me.look(door.center().add(0, 1, 0), 8);
			if (sneak(stand, me.position().distanceTo(stand) < 14 ? Intruder.CREEP : Intruder.WALK, 1)) {
				there = true;
				next();
			}
			return;
		}
		if (at < WRITES && (!closed(level.getBlockState(door.pos())) || !level.getBlockState(mark).isAir())) {
			ends("дверь открыли");
			leave(Intruder.RUN);
			return;
		}
		me.getNavigation().stop();
		me.shuffle(stand, .09);
		me.turnTo(door.center(), 10);
		me.look(mark.getCenter(), 8);
		me.gesture(Gesture.STUDY, (float) (mark.getY() + .5 - me.getY()));
		if (at == 14 || at == 30 || at == 44) {
			sound(SoundEvents.CALCITE_HIT, mark.getCenter(), .7f, 1.5f);      // мел скребёт по доскам: изнутри слышно
			wake();
		}
		if (at == WRITES) {
			int count = Math.min(ChalkBlock.MOST, ChalkBlock.lodgers(level, mark) + 1);
			level.setBlock(mark, Props.CHALK_MARK.defaultBlockState().setValue(ChalkBlock.FACING, door.out()).setValue(ChalkBlock.COUNT, Math.max(2, count)), 3);
			Roadbook.of(level).marked(level, mark);
			Vec3 drop = door.stand(level, .8);
			ItemEntity chalk = new ItemEntity(level, drop.x, drop.y + .1, drop.z, new ItemStack(Props.CHALK), 0, 0, 0);
			chalk.setUnlimitedLifetime();
			level.addFreshEntity(chalk);
			scared(.2f);
			ends("написал " + count);
		}
		if (at > WRITES + 16) {
			me.gesture(Gesture.NONE);
			leave(Intruder.CREEP);
		}
	}
}
