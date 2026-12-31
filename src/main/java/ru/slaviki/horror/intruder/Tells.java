package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.Tea;

/**
 * Чем он себя выдаёт в чужом облике. Лицо и голос верные, а привычки нет: дверь закрывает дважды, чай держит и не пьёт.
 * Это честные улики: они бывают только у него. Всё, что о них нужно знать, написано в записке смотрителя.
 */
final class Tells {
	/** Столько чай горячий, потом он ставит полную кружку обратно */
	private static final int COOLS = 20 * 60;

	private final Act act;
	private BlockPos passing, door;
	private int shuts, tea;
	private boolean twice, rummaged;

	Tells(Act act) {
		this.act = act;
	}

	/** Лишний шаг: звук чужих ботинок из-под того, кто уже стоит. Чуть тяжелее обычного */
	static void step(Intruder me) {
		var under = me.level().getBlockState(me.getOnPos()).getSoundType();
		me.level().playSound(null, me.getX(), me.getY(), me.getZ(), under.getStepSound(), SoundSource.PLAYERS, under.getVolume() * .4f, under.getPitch() * .8f);
	}

	/** Слишком тихий и низкий шорох у сундука: будто вещь перебирает не человек */
	static void rummage(Intruder me, BlockPos chest) {
		me.level().playSound(null, chest.getX() + .5, chest.getY() + .7, chest.getZ() + .5, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, .35f, .72f);
	}

	/** Уже выдал себя дверью */
	boolean shutTwice() {
		return twice;
	}

	/** Уже выдал себя странной вознёй у сундука */
	boolean rummaged() {
		return rummaged;
	}

	void markRummaged() {
		rummaged = true;
	}

	/** true - занят привычкой, сцена ждёт */
	boolean tick() {
		Intruder me = act.me;
		if (me.mimic() == null) {
			return false;
		}
		tea(me);
		if (door != null) {
			return shut(me);
		}
		doorway(me);
		return door != null;
	}

	// ---------- дверь ----------

	private void doorway(Intruder me) {
		BlockState here = me.level().getBlockState(me.blockPosition());
		if (here.getBlock() instanceof DoorBlock) {
			passing = here.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? me.blockPosition() : me.blockPosition().below();
			return;
		}
		if (passing == null) {
			return;
		}
		double far = me.position().distanceTo(Vec3.atBottomCenterOf(passing));
		if (far > 3) {
			passing = null;
		} else if (far > 1.15 && open(me, passing) && free(me)) {
			door = passing;
			passing = null;
			shuts = 0;
		}
	}

	private static boolean open(Intruder me, BlockPos pos) {
		BlockState state = me.level().getBlockState(pos);
		return state.getBlock() instanceof DoorBlock && DoorBlock.isWoodenDoor(state) && state.getValue(DoorBlock.OPEN);
	}

	/** В проёме никого: дверью никого не бьёт */
	private boolean free(Intruder me) {
		BlockPos pos = door == null ? passing : door;
		return me.level().players().stream().noneMatch(p -> p.position().distanceTo(Vec3.atBottomCenterOf(pos)) < 1.2);
	}

	/** Закрыл до щелчка, открыл и закрыл ещё раз */
	private boolean shut(Intruder me) {
		me.getNavigation().stop();
		me.look(Vec3.atCenterOf(door).add(0, .5, 0), 16);
		me.turnTo(Vec3.atCenterOf(door), 14);
		shuts++;
		if (shuts == 10 || shuts == 24 || shuts == 36) {
			BlockState state = me.level().getBlockState(door);
			boolean opens = shuts == 24;
			if (!(state.getBlock() instanceof DoorBlock block) || !free(me)) {
				door = null;
				return false;
			}
			me.swing(InteractionHand.MAIN_HAND);
			block.setOpen(me, me.level(), state, door, opens);
			twice |= shuts == 36;
		}
		if (shuts > 46) {
			door = null;
		}
		return door != null;
	}

	// ---------- чай ----------

	private void tea(Intruder me) {
		if (!me.getMainHandItem().is(Tea.TEA)) {
			tea = 0;
			return;
		}
		tea++;
		if (tea < COOLS && tea % 12 == 0) {
			act.level.sendParticles(ParticleTypes.WHITE_SMOKE, me.getX(), me.getEyeY() - .5, me.getZ(), 1, .12, .05, .12, .005);
		}
		if (tea > COOLS + 60) {
			// остыл. Ставит обратно полную
			ItemEntity cup = new ItemEntity(act.level, me.getX(), me.getY() + .3, me.getZ(), me.getMainHandItem().copy(), 0, .05, 0);
			act.level.addFreshEntity(cup);
			me.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			tea = 0;
		}
	}
}
