package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.park.ParkInit;

/**
 * Ключ: вынимает его из оставленной машины и вешает рядом, на виду: на столб, на ручку двери, на ветку. Или сливает половину бака: пятно и следы.
 * Он не отнимает, он показывает, что был здесь и никуда не торопился.
 */
public final class KeyAct extends Act {
	public static final String ID = "key";
	private static final double GAP = 18, REACH = 30;
	private static final int WORKS = 20 * 4;
	/** Меньше этого сливать незачем: домой всё равно надо доехать */
	private static final double LEAST = 12;

	private enum Part { COME, WORK, CARRY, HANG }

	/** Куда повесить: точка в воздухе и откуда до неё дотянуться */
	record Hook(Vec3 at, Vec3 stand) {
	}

	private final Wheels.Car car;
	private final Vec3 door;
	private final Hook hook;
	private Part part = Part.COME;
	private ItemStack key = ItemStack.EMPTY;

	private KeyAct(Stage s, Wheels.Car car, Vec3 door, Hook hook) {
		super(ID, s.level(), s.target());
		this.car = car;
		this.door = door;
		this.hook = hook;
	}

	private static Wheels.Car left(Stage s) {
		Wheels.Car car = Roadbook.of(s.level()).parked(s.level(), s.target(), s.force() ? 12 : GAP, s.force());
		return car != null && (car.key() || car.fuel() > LEAST) ? car : null;
	}

	/** В смертельный мороз без машины не выжить: тогда не трогает */
	static double weight(Stage s) {
		return s.light() < .5 && !Wheels.deadly(s.level()) && Wheels.ridden(s.target()) == null && left(s) != null ? 1.3 : 0;
	}

	static KeyAct plan(Stage s) {
		Wheels.Car car = left(s);
		Vec3 door = car == null ? null : Wheels.door(s.level(), car, -1);
		if (door == null) {
			return null;
		}
		boolean key = car.key() && (car.fuel() <= LEAST || s.random().nextInt(3) > 0);
		Hook hook = key ? hook(s, car.at()) : null;
		if (hook == null && car.fuel() <= LEAST) {
			return null;
		}
		return new KeyAct(s, car, door, hook);
	}

	/** Лучшее место: до него недалеко от машины и его видно от неё */
	static Hook hook(Stage s, Vec3 from) {
		Hook best = null;
		double top = 0;
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(from).offset((int) -REACH, -4, (int) -REACH), BlockPos.containing(from).offset((int) REACH, 6, (int) REACH))) {
			double far = pos.getCenter().distanceTo(from);
			if (far < 5 || far > REACH || !ru.slaviki.horror.park.Atlas.live(s.level(), pos)) {
				continue;
			}
			BlockState state = s.level().getBlockState(pos);
			double worth = state.isAir() ? 0 : state.is(ParkInit.POLE) || state.is(ParkInit.POST) || state.is(BlockTags.FENCES) ? 3
					: state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? 2.6
					: state.getBlock() instanceof LeavesBlock ? 1.4 : state.is(BlockTags.LOGS) ? 1.2 : 0;
			if (worth == 0 || worth + 1 <= top) {
				continue;
			}
			Hook hook = on(s, pos.immutable(), from);
			if (hook == null) {
				continue;
			}
			worth += Sight.clear(s.level(), from.add(0, 1.6, 0), hook.at, 1) ? 1 : 0;
			worth -= far / 60;
			if (worth > top) {
				top = worth;
				best = hook;
			}
		}
		return best;
	}

	/** Сторона, обращённая к машине, на высоте руки человека */
	private static Hook on(Stage s, BlockPos pos, Vec3 from) {
		Vec3 to = from.subtract(pos.getCenter());
		Direction side = Direction.getNearest(to.x, 0, to.z);
		if (side.getAxis().isVertical()) {
			return null;
		}
		BlockPos front = pos.relative(side);
		if (!s.level().getBlockState(front).getCollisionShape(s.level(), front).isEmpty() || !s.level().getBlockState(front).getFluidState().isEmpty()) {
			return null;
		}
		BlockPos floor = front;
		for (int down = 0; down < 3 && !Sight.standable(s.level(), floor); down++) {
			floor = floor.below();
		}
		double high = pos.getY() + .35 - floor.getY();
		if (!Sight.standable(s.level(), floor) || high < .3 || high > 2) {
			return null;
		}
		Vec3 at = Vec3.atLowerCornerWithOffset(pos, .5 + side.getStepX() * .64, Math.max(.35, 1.15 - (pos.getY() - floor.getY())), .5 + side.getStepZ() * .64);
		return new Hook(at, Vec3.atBottomCenterOf(floor).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.3)));
	}

	@Override
	public Vec3 stage() {
		return door;
	}

	Hook hook() {
		return hook;
	}

	@Override
	protected void run() {
		if (part != Part.HANG && Sight.nearest(level, me.position()) < 9 && Sight.anyoneSees(level, me.position())) {
			// застали у машины: ключ падает там, где он стоял
			scared(.4f);
			foiled("застали у машины");
			leave(Intruder.RUN);
			return;
		}
		switch (part) {
			case COME -> {
				if (!car.empty() || car.body().isRemoved()) {
					ends("вернулись раньше");
					leave(Intruder.CREEP);
				} else if (sneak(door, Intruder.WALK, 1.2, true)) {
					part = Part.WORK;
					next();
				} else if (at > 20 * 60) {
					leave(Intruder.CREEP);
				}
			}
			case WORK -> {
				me.turnTo(car.at(), 15);
				me.look(car.inside(), 10);
				me.gesture(Gesture.WORK, 1.1f);
				if (at == 20) {
					sound(SoundEvents.CHAIN_HIT, door, .5f, 1.5f);
				}
				if (at < WORKS) {
					return;
				}
				me.gesture(Gesture.NONE);
				if (hook != null) {
					key = Wheels.takeKey(car);
				}
				if (!key.isEmpty()) {
					part = Part.CARRY;
					next();
				} else if (car.fuel() > LEAST) {
					drain();
				} else {
					fail();
				}
			}
			case CARRY -> {
				me.raiseHand(1.2f);
				if (arriveSoft(hook.stand, Intruder.WALK, 1)) {
					part = Part.HANG;
					next();
				} else if (at > 20 * 30) {
					drop(me.position().add(0, .6, 0));
					leave(Intruder.CREEP);
				}
			}
			case HANG -> {
				me.getNavigation().stop();
				me.turnTo(hook.at, 15);
				me.look(hook.at, 10);
				me.raiseHand((float) (hook.at.y - me.getY()));
				if (at == 18) {
					drop(hook.at);
					sound(SoundEvents.CHAIN_PLACE, hook.at, .6f, 1.7f);
					scared(.25f);
					ends("ключ висит");
				}
				if (at > 34) {
					leave(Intruder.CREEP);
				}
			}
		}
	}

	private void drop(Vec3 at) {
		if (!key.isEmpty()) {
			Props.hang(level, at, key);
			key = ItemStack.EMPTY;
		}
	}

	private void drain() {
		Wheels.fuel(car, car.fuel() / 2);
		int spots = 0;
		BlockPos under = BlockPos.containing(door);
		for (BlockPos pos : BlockPos.withinManhattan(under, 2, 1, 2)) {
			BlockState state = level.getBlockState(pos);
			if (spots < 4 && (state.isAir() || state.is(Blocks.SNOW)) && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
				level.setBlock(pos.immutable(), Props.FUEL_STAIN.defaultBlockState(), 3);
				spots++;
			}
		}
		sound(IntruderSounds.SIPHON, door, .9f, 1);
		scared(.25f);
		ends("слил бензин");
		leave(Intruder.CREEP);
	}

	/** Ключ не пропадает ни при каком конце: остаётся висеть там, где он был */
	@Override
	protected void undo() {
		if (me != null) {
			drop(me.position().add(0, .9, 0));
		}
	}

	@Override
	protected void leave(double pace) {
		undo();
		super.leave(pace);
	}
}
