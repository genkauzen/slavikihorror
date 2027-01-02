package ru.slaviki.horror.intruder;

import java.util.EnumSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.torch.Torches;
import ru.slaviki.horror.voice.Speech;

/**
 * Т70: на поляне ходит друг, который на самом деле далеко. Занят тем же, чем обычно занят тот: ходит с его шагом, копает, осматривается.
 * Чем дольше на него смотришь, особенно в трубу, тем хуже кончится.
 */
public final class MimicAct extends Act {
	public static final String ID = "mimic";
	private final ServerPlayer friend;
	private final Hands hands;
	private Vec3 center;
	private Vec3 goal;
	private int task;
	private boolean there;
	private double stared;
	private int ending = -1;
	private int shown, meets, tasks;
	/** Сколько тиков подряд его не замечают, и подходил ли уже ближе */
	private int unseen;
	private boolean closer;
	private boolean greeted, called;
	private BlockPos dug, chest;
	private BlockState was;
	private Vec3 chestStand;
	private boolean chestOpen, chestDropped, chestDone;
	private ItemStack chestItem = ItemStack.EMPTY;

	private MimicAct(Stage s, ServerPlayer friend, Vec3 center) {
		super(ID, s.level(), s.target());
		this.friend = friend;
		hands = new Hands(this, friend);
		this.center = center;
	}

	/** Кого можно изобразить: он в игре, но далеко и цель его не видит. По команде - любой, хоть сам смотрящий. */
	static ServerPlayer absent(Stage s) {
		return s.level().getServer().getPlayerList().getPlayers().stream()
				.filter(p -> p != s.target() && ru.slaviki.horror.two.Chapter.copies(s.level().getServer(), p.getUUID()) && p.isAlive() && !p.isSpectator() && (p.level() != s.level() || p.distanceToSqr(s.target()) > 48 * 48 && !Sight.clear(s.level(), s.target().getEyePosition(), p.getEyePosition())))
				// кого не видели дольше всех: про него и думают «где он ходит»
				.max(java.util.Comparator.comparingLong(p -> Habits.unseen(s.target(), p))).orElse(s.force() ? s.target() : null);
	}

	static MimicAct plan(Stage s) {
		ServerPlayer friend = absent(s);
		// открытое место, которое видно от цели, лучше у огня: иначе в темноте его никто не заметит
		Vec3 at = friend == null ? null : Stage.spot(s.level(), ground(s), 18, 42, p -> {
			if (!Sight.clear(s.level(), s.target().getEyePosition(), p.add(0, 1.4, 0), 1)) {
				return 0;
			}
			return 1 + s.level().getMaxLocalRawBrightness(BlockPos.containing(p)) * .3 + s.random().nextDouble();
		});
		return at == null ? null : new MimicAct(s, friend, at);
	}

	private static Vec3 ground(net.minecraft.server.level.ServerLevel level, ServerPlayer target) {
		return level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.blockPosition()).getBottomCenter();
	}

	/** С вышки его видно внизу, а не на высоте комнаты */
	private static Vec3 ground(Stage s) {
		Vec3 at = s.target().position();
		return s.inside() && StairsAct.tower(s) ? new Vec3(at.x, StairsAct.ground(s), at.z) : at;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return center;
	}

	@Override
	public void begin(Intruder body) {
		super.begin(body);
		me.disguise(friend);
		me.steps(Intruder.Steps.PLAYER);
	}

	@Override
	protected void run() {
		var real = level.getServer().getPlayerList().getPlayer(friend.getUUID());      // после смерти это уже другой объект
		if (meets > 0) {
			// настоящий вышел на глаза: замер на миг и бежит в том же лице
			me.look((meets < 12 && real != null ? real : target).getEyePosition(), 26);
			if (++meets > 26) {
				leave(DoubleAct.SPRINT);
				me.steps(Intruder.Steps.PLAYER);
			}
			return;
		}
		if (friend != target && (real == null || real.level() == level && real.distanceToSqr(target) < 26 * 26)) {
			// настоящий вернулся или вышел из игры
			ends("хозяин вернулся");
			restore();
			me.getNavigation().stop();
			me.setShiftKeyDown(false);
			if (Sight.looks(target, me.position().add(0, 1.4, 0), 70)) {
				scared(.4f);
				meets = 1;
			} else {
				leave(DoubleAct.PACE);
				me.steps(Intruder.Steps.PLAYER);
			}
			return;
		}
		if (there && ending < 0 && converses()) {
			return;
		}
		boolean watched = Sight.looks(target, me.position().add(0, 1.4, 0), target.isScoping() ? 5 : 14);
		if (watched) {
			stared += target.isScoping() ? 3 : 1;
		}
		unseen = watched || !there ? 0 : unseen + 1;
		if (unseen > 20 * 25 && !closer && ending < 0) {
			closer = true;
			Vec3 near = Stage.spot(level, ground(level, target), 14, 22, p -> Sight.clear(level, target.getEyePosition(), p.add(0, 1.4, 0), 1) ? 1 + random.nextDouble() : 0);
			if (near != null) {
				// не заметили: доделает то же самое ближе, а не простоит вечер за спиной
				restore();
				center = near;
				there = false;
				next();
			}
		}
		if (ending >= 0) {
			finish(watched);
			return;
		}
		if (there && ++shown > 20 * 90) {
			ends("не заметили");
			leave(Intruder.WALK);      // никто не поверил и никто не подошёл
			return;
		}
		if (me.distanceTo(target) < 9) {
			scared(.6f);
			reveal();
			return;
		}
		if (!there) {
			if (arrive(center, Intruder.WALK * 1.1, 2)) {
				there = true;
				pick();
			}
			return;
		}
		if (stared > 20 * 9 && at > 20) {
			// заметил, что смотрят: бросил дело, выпрямился и уставился в ответ
			ending = random.nextInt(3);
			me.getNavigation().stop();
			next();
			return;
		}
		if (chest == null) {
			hands.tick();
		}
		act();
		if (at > 20 * 14) {
			pick();
		}
	}

	private void pick() {
		restore();
		// чаще просто ходит и стоит, как люди. Машет приседанием, только если так делает сам друг, и один раз
		Habits.Manner manner = manner();
		if (!chestDone && tasks > 0 && random.nextFloat() < .4f) {
			BlockPos box = Bait.findContainer(level, BlockPos.containing(center), 10, 3);
			if (box == null) {
				box = Bait.findContainer(level, me.blockPosition(), 8, 3);
			}
			Vec3 stand = box == null ? null : Bait.beside(level, box, me.position());
			if (stand != null) {
				chest = box;
				chestStand = stand;
				task = 5;
				tasks++;
				goal = stand;
				next();
				return;
			}
		}
		int roll = random.nextInt(100);
		// первым делом копает и кладёт землю на место: так люди не делают, и это видно издалека
		task = tasks++ == 0 && level.getBlockState(me.blockPosition().below()).is(BlockTags.DIRT) ? 1 : roll < 34 ? 0 : roll < 56 ? 1 : roll < 64 && manner.ducks > 2.5f && !greeted ? 2 : roll < 88 ? 3 : 4;
		greeted |= task == 2;
		goal = null;
		for (int i = 0; i < 12 && goal == null; i++) {
			goal = ground(center.add(random.nextGaussian() * 5, 0, random.nextGaussian() * 5));
		}
		if (goal == null) {
			goal = me.position();
		}
		next();
	}

	private Habits.Manner manner() {
		return Memory.of(level).person(friend).manner;
	}

	/** Прыгает на ходу так же часто, как настоящий, и не чаще */
	private void hop() {
		if (me.onGround() && me.getNavigation().isInProgress() && random.nextFloat() * 1200 < manner().hops) {
			me.getJumpControl().jump();
		}
	}

	private int heard, waves;
	/** До стольких блоков слышно, если крикнуть */
	private static final double EARSHOT = 34;

	/**
	 * Его окликнули. Зачем он на поляне: вытащить человека из дома к себе. Поэтому машет, зовёт и отходит, но сам не подходит.
	 * true - занят ответом
	 */
	private boolean converses() {
		Speech.Said last = me.distanceTo(target) > EARSHOT ? null : Speech.of(target);
		if (last != null && last.number() > heard) {
			heard = last.number();
			switch (last.sense()) {
				case ACCUSES -> {
					// понял, что узнали. Дальше притворяться незачем
					ending = 2;
					restore();
					next();
					return true;
				}
				case REFUSES, DANGER, STOP -> waves = 0;
				default -> {
					restore();
					waves = 60;
				}
			}
		}
		if (waves <= 0) {
			return false;
		}
		waves--;
		me.getNavigation().stop();
		me.turnTo(target.position(), 12);
		me.look(target.getEyePosition(), 14);
		if (waves == 46 || waves == 38) {
			me.swing(InteractionHand.MAIN_HAND);
		} else if (waves == 24) {
			Voices.Bank.get().playIntent(level, friend.getUUID(), target, me.eyes(), .9f, false, "come");
		} else if (waves == 0) {
			// отходит на несколько шагов дальше от дома, туда, где темнее: пусть идут за ним
			Vec3 away = me.position().subtract(target.position()).multiply(1, 0, 1).normalize();
			Vec3 to = ground(me.position().add(away.scale(7)));
			if (to != null) {
				center = to;
				goal = to;
				task = 0;
			}
			next();
		}
		return true;
	}

	/** Обычные дела живого игрока */
	private void act() {
		switch (task) {
			case 0 -> {
				// идёт или бежит, как привык
				hop();
				if (arriveSoft(goal, manner().runs > .5f ? DoubleAct.SPRINT : DoubleAct.PACE, 1.2)) {
					pick();
				}
			}
			case 1 -> {
				// копает землю под ногами рядом и кладёт обратно
				if (dug == null && arriveSoft(goal, Intruder.WALK, 1.2)) {
					BlockPos below = me.blockPosition().relative(Direction.fromYRot(me.getYRot())).below();
					if (level.getBlockState(below).is(BlockTags.DIRT)) {
						dug = below;
						was = level.getBlockState(below);
						next();
					} else {
						pick();
					}
				} else if (dug != null) {
					me.look(Vec3.atCenterOf(dug), 14);
					if (at < 26 && at % 4 == 0) {
						me.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
						sound(was.getSoundType().getHitSound(), Vec3.atCenterOf(dug), .6f, .6f);
					} else if (at == 26) {
						level.levelEvent(2001, dug, Block.getId(was));
						level.setBlock(dug, Blocks.AIR.defaultBlockState(), 2);
					} else if (at == 62) {
						restore();
						me.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
					} else if (at > 80) {
						pick();
					}
				}
			}
			case 2 -> {
				// привет: присел дважды и ждёт ответа
				me.look(target.getEyePosition(), 14);
				me.setShiftKeyDown(at > 8 && at < 26 && at % 10 < 5);
				if (at > 60) {
					me.setShiftKeyDown(false);
					pick();
				}
			}
			case 3 -> {
				// стоит и оглядывается
				if (at % 26 == 0 && random.nextFloat() * 20 < manner().turns) {
					me.look(me.eyes().add(random.nextGaussian() * 6, random.nextGaussian(), random.nextGaussian() * 6), 18);
				}
				if (at == 40 && friend != target && !called && Sight.looks(target, me.position().add(0, 1.4, 0), 35)) {
					// окликает один раз и того, кто уже на него смотрит
					called = Voices.Bank.get().play(level, friend.getUUID(), EnumSet.of(Voices.Mood.CALL), me.eyes(), target, .9f) > 0;
				}
				if (at > 90) {
					pick();
				}
			}
			case 4 -> {
				// присел у земли и что-то разглядывает
				if (arriveSoft(goal, DoubleAct.PACE, 1.2)) {
					me.look(goal.add(me.getViewVector(1).multiply(1, 0, 1)), 8);
					me.setShiftKeyDown(at < 70);
					if (at > 90) {
						pick();
					}
				}
			}
			default -> rummageChest();
		}
	}

	@Override
	protected void undo() {
		restore();
	}

	private void rummageChest() {
		if (chest == null || !Bait.isContainer(level, chest)) {
			pick();
			return;
		}
		if (!chestOpen) {
			if (arriveSoft(chestStand, DoubleAct.PACE, 1.2)) {
				me.getNavigation().stop();
				Bait.lid(level, chest, true);
				chestOpen = true;
				chestDropped = false;
				chestItem = ItemStack.EMPTY;
				next();
			} else if (at > 20 * 10) {
				pick();
			}
			return;
		}
		Vec3 box = Vec3.atCenterOf(chest);
		me.getNavigation().stop();
		me.turnTo(box, 12);
		me.look(box, 10);
		me.bend(.35f);
		if (at == 18) {
			chestItem = level.getBlockEntity(chest) instanceof Container c ? Bait.sampleBait(c, random) : Bait.fallbackBait(random);
			me.setItemInHand(InteractionHand.MAIN_HAND, chestItem.copyWithCount(1));
			me.swing(InteractionHand.MAIN_HAND);
			Tells.rummage(me, chest);
		} else if (at == 44 && !chestDropped) {
			Bait.dropBait(level, box.add(0, .5, 0), chestItem, target.position());
			me.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			chestDropped = true;
		} else if (at == 62) {
			Bait.lid(level, chest, false);
			chestOpen = false;
			chestDone = true;
			chest = null;
			chestItem = ItemStack.EMPTY;
			me.bend(0);
		} else if (at > 78) {
			pick();
		}
	}

	private void restore() {
		if (dug != null && level.getBlockState(dug).isAir()) {
			level.setBlock(dug, was, 3);
			sound(was.getSoundType().getPlaceSound(), Vec3.atCenterOf(dug), .8f, .8f);
		}
		dug = null;
		if (chestOpen || !chestItem.isEmpty()) {
			if (chest != null) {
				if (!chestDropped && !chestItem.isEmpty()) {
					Bait.dropBait(level, Vec3.atCenterOf(chest).add(0, .5, 0), chestItem, target.position());
				}
				if (chestOpen) {
					Bait.lid(level, chest, false);
				}
			}
			me.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			me.bend(0);
		}
		chest = null;
		chestStand = null;
		chestOpen = false;
		chestDropped = false;
		chestItem = ItemStack.EMPTY;
	}

	private void finish(boolean watched) {
		if (at < 38) {
			me.setShiftKeyDown(false);
			me.turnTo(target.position(), 12);
			me.look(target.getEyePosition(), 6);
			return;
		}
		if (at == 38) {
			restore();
			scared(.4f);
		}
		switch (ending) {
			case 0 -> {
				// тушит ближайший огонь и пропадает вместе со светом
				BlockPos torch = at == 38 ? Torches.near(level, me.blockPosition(), 9) : null;
				if (torch != null) {
					goal = Vec3.atBottomCenterOf(torch);
				} else if (at == 38) {
					ends("засмотрелись");
					leave(Intruder.RUN);
					return;
				}
				ends("засмотрелись");
				if (at > 160) {
					leave(Intruder.RUN);      // огонь за стеной
				} else if (arriveSoft(goal, Intruder.WALK * 1.2, 2.2)) {
					Torches.snuff(level, BlockPos.containing(goal));
					scared(.3f);
					leave(Intruder.RUN);
				}
			}
			case 1 -> reveal();
			default -> {
				// так и бежит к дому в чужом облике
				me.steps(Intruder.Steps.HEAVY);
				if (at % 8 == 0) {
					me.go(target.position(), Intruder.RUN);
				}
				if (me.distanceTo(target) < 8 || at > 20 * 12) {
					scared(.4f);
					reveal();
				}
			}
		}
	}

	/** Сбрасывает чужое лицо */
	private void reveal() {
		ends("сбросил лицо");
		restore();
		me.setShiftKeyDown(false);
		me.mimic(null);
		me.face(.8f, 0);
		sound(IntruderSounds.RUSH, me.position(), 1.6f, .7f);
		if (Memory.of(level).phase(level) > 2) {
			follow(HuntAct.ID);
		} else {
			leave(Intruder.RUN);
		}
	}

	@Override
	protected void leave(double pace) {
		restore();
		me.setShiftKeyDown(false);
		super.leave(pace);
	}
}
