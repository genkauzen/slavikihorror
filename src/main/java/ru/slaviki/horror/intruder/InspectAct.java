package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.story.StoryInit;

/**
 * Осмотр: на виду сидит у вещи, которую оставили люди, и водит по ней когтем. Заметили - рука замирает, голова медленно поднимается
 * на смотрящего, и он уходит, не торопясь. Саму вещь не трогает: страшно то, что она его занимает.
 */
public final class InspectAct extends Act {
	public static final String ID = "inspect";
	private static final double MIN = 9, MAX = 30;
	/** Сколько ждёт зрителя и сколько смотрит в ответ */
	private static final int PATIENCE = 20 * 40, STARES = 46;

	private enum Step { COME, STUDY, FREEZE, STARE }

	private final BlockPos thing;
	private final Vec3 stand, middle;
	private Step step = Step.COME;
	private int seen, bored, lidTick;
	private boolean lidRollDone, lidOpen, lidDropped;
	private BlockPos lidTarget;
	private ItemStack lidItem = ItemStack.EMPTY;

	private InspectAct(Stage s, BlockPos thing, Vec3 stand) {
		super(ID, s.level(), s.target());
		this.thing = thing;
		this.stand = stand;
		middle = thing.getCenter();
	}

	/** Вещь людей под открытым небом. Дверь, стена или дерево сюда не входят */
	static boolean curious(BlockState state) {
		Block block = state.getBlock();
		return block == Things.TRIPOD || block == Things.SENSOR_BLOCK || block == Things.MARKER || block == StoryInit.SNOWMAN || block == StoryInit.GENERATOR || block instanceof CampfireBlock
				|| block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof CraftingTableBlock || block instanceof LanternBlock && !state.getValue(LanternBlock.HANGING)
				|| block instanceof TorchBlock && block != Blocks.REDSTONE_TORCH || state.is(BlockTags.BEDS);
	}

	static double weight(Stage s) {
		return !s.underground() && s.light() < .6 && s.phase() > 0 ? .8 : 0;
	}

	static InspectAct plan(Stage s) {
		Vec3 eye = s.target().getEyePosition();
		InspectAct best = null;
		double top = 0;
		int far = (int) MAX;
		for (BlockPos at : BlockPos.betweenClosed(s.target().blockPosition().offset(-far, -12, -far), s.target().blockPosition().offset(far, 6, far))) {
			if (!ru.slaviki.horror.park.Atlas.live(s.level(), at) || !curious(s.level().getBlockState(at)) || s.house() != null && s.house().contains(at)) {
				continue;
			}
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos feet = at.relative(side);
				Vec3 stand = Vec3.atBottomCenterOf(feet).add(side.getStepX() * .35, 0, side.getStepZ() * .35);
				double away = stand.distanceTo(s.target().position());
				// его должны увидеть: и голову, и руки у вещи
				if (away < MIN || away > MAX || !s.level().isPositionEntityTicking(feet) || !Sight.standable(s.level(), feet) || !s.level().canSeeSky(feet)
						|| !Sight.clear(s.level(), eye, stand.add(0, 1.7, 0), 1) || !Sight.clear(s.level(), eye, stand.add(0, .9, 0), 1)) {
					continue;
				}
				double value = 1 + s.random().nextDouble() - Math.abs(away - 16) * .03;
				if (value > top) {
					top = value;
					best = new InspectAct(s, at.immutable(), stand);
				}
			}
		}
		return best;
	}

	@Override
	public Vec3 stage() {
		return stand;
	}

	@Override
	protected boolean posing() {
		return step != Step.COME;
	}

	@Override
	protected void run() {
		if (!curious(level.getBlockState(thing))) {
			if (step == Step.COME) {
				fail();
			} else {
				leave(Intruder.WALK);
			}
			return;
		}
		ServerPlayer near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(me))).orElse(target);
		if (step != Step.COME && near.distanceTo(me) < 6) {
			// подошли вплотную: отпрыгивает, на снегу остаётся след
			closeLid();
			scared(.35f);
			if (!leapAway(true)) {
				leave(Intruder.RUN);
			}
			return;
		}
		float hand = (float) (middle.y + .1 - me.getY());
		switch (step) {
			case COME -> {
				if (sneak(stand, me.position().distanceTo(stand) < 9 ? Intruder.CREEP : Intruder.WALK, .7)) {
					to(Step.STUDY);
				}
			}
			case STUDY -> {
				rest();
				me.bend(.75f);
				// водит когтем, потом щупает обеими руками, потом опять один палец
				boolean both = at % 160 > 104;
				me.gesture(both ? Gesture.WORK : Gesture.STUDY, hand);
				me.look(middle.add(0, .1, 0), 7);
				if (both && at % 160 == 124) {
					var kind = level.getBlockState(thing).getSoundType();
					sound(kind.getHitSound(), middle, .5f, .7f);
				}
				seen = watcher(28) != null ? seen + 1 : 0;
				if (!lidRollDone && at == 28 && seen < 8) {
					lidRollDone = true;
					BlockPos box = Bait.isContainer(level, thing) ? thing
							: level.getBlockState(thing).getBlock() instanceof CraftingTableBlock ? Bait.findContainer(level, thing, 3, 1) : null;
					if (box != null && random.nextFloat() < .35f) {
						lidTarget = box;
						lidOpen = true;
						lidDropped = false;
						lidTick = 0;
						lidItem = level.getBlockEntity(box) instanceof Container c ? Bait.sampleBait(c, random) : Bait.fallbackBait(random);
						Bait.lid(level, box, true);
					}
				}
				if (lidOpen) {
					lidTick++;
					if (lidTick == 18 && !lidDropped) {
						Bait.dropBait(level, Vec3.atCenterOf(lidTarget).add(0, .55, 0), lidItem, target.position());
						lidDropped = true;
					}
					if (lidTick >= 36) {
						closeLid();
					}
				}
				if (seen > 14 && at > 30) {
					closeLid();
					to(Step.FREEZE);
				} else if (at > PATIENCE || ++bored > PATIENCE) {
					closeLid();
					leave(Intruder.CREEP);
				}
			}
			case FREEZE -> {
				// рука застыла, спина не шевелится: он понял раньше, чем обернулся
				rest();
				me.bend(.75f);
				me.gesture(Gesture.STUDY, hand);
				me.look(middle.add(0, .1, 0), 2);
				if (at > 16) {
					scared(.3f);
					to(Step.STARE);
				}
			}
			case STARE -> {
				rest();
				me.bend(Math.max(.1f, .75f - at * .016f));
				if (at == 1) {
					me.gesture(Gesture.NONE);
				}
				me.look(near.getEyePosition(), at < 20 ? 3.5f : 6);
				me.face(0, at > 24 ? .12f : 0);
				if (at == 16) {
					sting(near);
				}
				if (at > STARES) {
					scared(.15f);
					leave(Intruder.WALK);
				}
			}
		}
	}

	@Override
	protected void undo() {
		closeLid();
	}

	private void closeLid() {
		if (lidOpen && lidTarget != null) {
			if (!lidDropped && !lidItem.isEmpty()) {
				Bait.dropBait(level, Vec3.atCenterOf(lidTarget).add(0, .55, 0), lidItem, target.position());
			}
			Bait.lid(level, lidTarget, false);
		}
		lidOpen = false;
		lidDropped = false;
		lidItem = ItemStack.EMPTY;
	}

	Step state() {
		return step;
	}

	private void rest() {
		me.getNavigation().stop();
		me.shuffle(stand, .09);
		me.turnTo(middle, 9);
	}

	private void to(Step next) {
		step = next;
		next();
	}
}
