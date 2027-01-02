package ru.slaviki.horror.intruder;

import java.util.Comparator;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.fall.Down;
import ru.slaviki.horror.home.SlowDoors;

/**
 * Вламывается в дом. Сначала слышен тяжёлый бег снаружи, потом удар в дверь, и через полсекунды она настежь: это и есть время спрятаться.
 * Увидел человека - хватает, кричит в лицо и швыряет о стену. Видел, как тот прятался, - вытаскивает. Не нашёл - значит, повезло.
 * Потом одним рывком выгребает что-нибудь из сундука или печи и убегает с этим в руке. Не убивает: это налёт, а не охота.
 */
public final class BurstAct extends Act {
	public static final String ID = "burst";

	private enum Step { COME, STORM, BANG, ENTER, RUSH, POUNCE, DRAG, SEIZE, LOOM, LOOT, SNATCH }

	/** С этого расстояния до двери уже не крадётся, а несётся, и его слышно */
	private static final double HEARD = 20;
	/** От первого удара в дверь до второго, который её выбивает */
	private static final int DOOR_HOLDS = 13;
	/** Столько озирается, ворвавшись: не видит - идёт за добычей */
	private static final int LOOKS = 24;
	/** Держит перед броском о стену */
	private static final int SEIZES = 11;

	/** Только то, чего не жалко: ничего редкого, именного, зачарованного и нужного по сюжету */
	private static final Set<Item> JUNK = Set.of(Items.COAL, Items.CHARCOAL, Items.STICK, Items.TORCH, Items.STRING, Items.BONE, Items.PAPER, Items.WHEAT,
			Items.WHEAT_SEEDS, Items.FEATHER, Items.LEATHER, Items.FLINT, Items.GLASS, Items.CANDLE, Items.COBBLESTONE, Items.ARROW, Items.BOWL, Items.SUGAR, Items.EGG);

	private final House.Opening door;
	private final Vec3 stand;
	private final House house;
	private Step step = Step.COME;
	/** Где роется и где при этом стоит */
	private BlockPos loot;
	private Vec3 beside;
	private Vec3 aim;
	private static final int WINDUP = 7;
	/** Уже швырнул: второй раз за налёт не нападает */
	private boolean struck;
	private Hiding.Spot suspect;
	private int beat;

	private BurstAct(Stage s, House.Opening door) {
		super(ID, s.level(), s.target());
		this.door = door;
		house = s.house();
		stand = door.stand(s.level(), 1.2);
	}

	/** null - нет дома или деревянной двери */
	static BurstAct plan(Stage s) {
		if (s.house() == null || !s.force() && StairsAct.tower(s) || ru.slaviki.horror.two.Chapter.safe(s.level(), s.target().blockPosition())) {
			return null;
		}
		return s.house().openings.stream().filter(o -> o.kind() == House.Kind.DOOR && DoorBlock.isWoodenDoor(s.level().getBlockState(o.pos())))
				.min(Comparator.comparingDouble(o -> away(s, o)))
				.map(o -> new BurstAct(s, o)).orElse(null);
	}

	/** Обычно ближняя к человеку дверь. Если его приучили смотреть на одно окно - самая дальняя от этого окна. */
	private static double away(Stage s, House.Opening door) {
		Plot.Scheme scheme = Memory.of(s.level()).scheme;
		return scheme.spot != null && scheme.on(s.target().getUUID()) ? -door.center().distanceToSqr(scheme.spot.getCenter()) : door.center().distanceToSqr(s.target().position());
	}

	@Override
	public Vec3 stage() {
		return stand;
	}

	@Override
	public boolean attack() {
		return true;
	}

	@Override
	boolean strikes() {
		return super.strikes() || !leaves() && me != null && me.distanceTo(target) < 9;
	}

	@Override
	protected void run() {
		Senses.Trace trace = me.senses().of(target);
		boolean sees = me.senses().sees(target) || step.ordinal() >= Step.ENTER.ordinal() && spots();
		if (!struck && step.ordinal() >= Step.ENTER.ordinal() && step != Step.POUNCE && step != Step.DRAG && step != Step.SEIZE && !target.isPassenger() && Hiding.of(target) != null && trace.hid != null) {
			suspect = trace.hid;       // залез в шкаф у него на глазах
			to(Step.DRAG);
		}
		switch (step) {
			case COME -> {
				me.look(door.center(), 20);
				if (me.position().distanceTo(stand) < HEARD) {
					me.steps(Intruder.Steps.HEAVY);
					me.go(stand, STORM);
					sound(IntruderSounds.RUSH, me.position(), 2.2f, .8f);
					to(Step.STORM);
				} else {
					arriveSoft(stand, Intruder.RUN, 1.4);
					if (at > 20 * 14) {
						leave(Intruder.WALK);
					}
				}
			}
			case STORM -> {
				me.look(door.center(), 20);
				if (arriveSoft(stand, STORM, 1.4)) {
					boolean shut = level.getBlockState(door.pos()).getBlock() instanceof DoorBlock block && !block.isOpen(level.getBlockState(door.pos()));
					if (shut) {
						bang(.5f);
						to(Step.BANG);
					} else {
						to(Step.ENTER);
					}
				} else if (at > 20 * 12) {
					leave(Intruder.WALK);
				}
			}
			case BANG -> {
				// отшатнулся и бьёт ещё раз, уже насквозь
				me.turnTo(door.center(), 40);
				me.look(door.center(), 30);
				me.shuffle(stand.add(stand.subtract(door.center()).multiply(1, 0, 1).normalize().scale(at < DOOR_HOLDS - 4 ? .7 : -.2)), .16);
				if (at >= DOOR_HOLDS) {
					me.tap();
					if (!SlowDoors.open(level, door.pos(), me, 3) && level.getBlockState(door.pos()).getBlock() instanceof DoorBlock block
							&& !block.isOpen(level.getBlockState(door.pos()))) {
						leave(Intruder.WALK);
						return;
					}
					bang(.62f);
					me.face(1, .1f);
					to(Step.ENTER);
				}
			}
			case ENTER -> enter(sees);
			case RUSH -> {
				me.look(sees ? target.getEyePosition() : trace.where.add(0, 1.4, 0), 60);
				if (sees && me.distanceTo(target) < 2.45 && Math.abs(target.getY() - me.getY()) < 1 && !walled(target)) {
					aim = target.position();
					me.getNavigation().stop();
					me.bend(.55f);
					to(Step.POUNCE);
				} else if (at % 3 == 1 && !me.go(sees ? target.position() : trace.where, Intruder.RUN * .85) && at > 20 || at > 20 * 5) {
					to(Step.LOOT);      // не достать: тогда хоть вещи
				} else if (!sees && me.position().distanceTo(trace.where) < 1.8) {
					to(Step.ENTER);     // был здесь и пропал
				}
			}
			case POUNCE -> {
				// Целится один раз. Если человек отскочил, в воздухе за ним не поворачивается.
				me.turnTo(aim, 40);
				me.look(aim.add(0, 1.4, 0), 40);
				if (at <= WINDUP) {
					me.setDeltaMovement(0, Math.min(0, me.getDeltaMovement().y), 0);
				} else if (contact(at, me.position(), aim, target.position()) && Hiding.of(target) == null && !walled(target)) {
					seize();
				} else if (at > WINDUP + 5) {
					me.bend(0);
					struck = true;
					to(Step.LOOT);
				} else {
					me.bend(.15f);
					me.shuffle(aim, .38);
					if (at == WINDUP + 1 && me.onGround()) {
						me.setDeltaMovement(me.getDeltaMovement().add(0, .14, 0));
					}
				}
			}
			case DRAG -> {
				Vec3 doors = Vec3.atCenterOf(suspect.block()).add(0, .6, 0);
				me.look(doors, 40);
				if (Hiding.of(target) != suspect || target.isPassenger()) {
					to(sees ? Step.RUSH : Step.ENTER);
				} else if (me.position().distanceTo(outside(suspect)) > (beat > 0 ? 2.5 : 1)) {
					arriveSoft(outside(suspect), STORM, .9);
					if (at > 20 * 7) {
						to(Step.LOOT);
					}
				} else if (opens(suspect, ++beat)) {
					if (dragOut(target)) seize();
				} else if (beat == 1) {
					me.reach(false);
					me.getNavigation().stop();
					me.steps(Intruder.Steps.SILENT);
					me.bend(.6f);
					me.face(0, .5f);       // замолчал у самой щели
				} else if (beat <= 9) {
					me.shuffle(outside(suspect), .3);
				}
			}
			case SEIZE -> {
				me.turnTo(target.position(), 60);
				me.look(target.getEyePosition(), 60);
				Vec3 off = me.position().subtract(target.position()).multiply(1, 0, 1);
				me.shuffle(target.position().add((off.lengthSqr() < .01 ? new Vec3(0, 0, 1) : off.normalize()).scale(2)), .6);
				target.setDeltaMovement(0, Math.min(0, target.getDeltaMovement().y), 0);
				target.hurtMarked = true;
				if (at >= SEIZES) {
					me.hold(false);
					hurl(target);
					to(Step.LOOM);
				}
			}
			case LOOM -> {
				// миг над упавшим, голова набок - и рывком к добыче
				me.look(target.position().add(0, .3, 0), 40);
				me.bend(.6f);
				me.face(.3f, .5f);
				if (at > 8) {
					to(Step.LOOT);
				}
			}
			case LOOT -> {
				if (sees && !struck) {
					to(Step.RUSH);
					return;
				}
				if (loot == null && !find()) {
					flee();
					return;
				}
				me.look(Vec3.atCenterOf(loot), 30);
				if (arriveSoft(beside, STORM, 1.3) || at > 25 && me.position().distanceTo(Vec3.atCenterOf(loot)) < 3) {
					me.getNavigation().stop();
					to(Step.SNATCH);
				} else if (at > 20 * 3) {
					flee();
				}
			}
			case SNATCH -> snatch();
		}
	}

	@Override
	protected boolean opensDoors() {
		return leaves() || step == Step.LOOT || step == Step.SNATCH;
	}

	static boolean contact(int tick, Vec3 body, Vec3 aim, Vec3 player) {
		return tick >= WINDUP + 2 && tick <= WINDUP + 6 && body.distanceTo(player) <= 1.45
				&& player.distanceTo(aim) <= 1.1 && Math.abs(player.y - body.y) < 1;
	}

	/** Разгон перед дверью */
	private static final double STORM = Intruder.RUN * 1.25;

	private void bang(float pitch) {
		me.tap();
		me.raiseHand((float) (door.center().y + .3 - me.getY()));
		later(6, () -> me.raiseHand(0));
		sound(IntruderSounds.KNOCK_WOOD, door.center(), 2, pitch);
	}

	/** Человек на виду: ворвавшись, он ищет глазами именно его, и угол зрения тут ни при чём */
	private boolean spots() {
		return Hiding.of(target) == null && me.distanceTo(target) < 18 && Sight.clear(level, me.position().add(0, 1.5, 0), target.getEyePosition());
	}

	/** Прочь через ту же дверь, без раздумий */
	private void flee() {
		leave(Intruder.RUN);
		me.steps(Intruder.Steps.HEAVY);
		sound(IntruderSounds.RUSH, me.position(), 1.6f, 1.15f);
		me.go(stand, Intruder.RUN * 1.6);
	}

	/** Влетел и озирается рывками: увидел - бросился */
	private void enter(boolean sees) {
		if (sees && !struck) {
			me.senses().hint(target, 0);
			me.reach(true);
			me.face(1, 0);
			sound(IntruderSounds.RUSH, me.position(), 1.4f, 1);
			sting(target);
			to(Step.RUSH);
			return;
		}
		if (at % 6 == 1 && me.getNavigation().isDone()) {
			Vec3 in = nearbySpot(door.center().subtract(stand).multiply(1, 0, 1).normalize().scale(3).add(door.pos().getCenter()), 0, 3,
					p -> house.contains(BlockPos.containing(p)) ? 1 + random.nextDouble() * .3 : 0);
			me.go(in == null ? door.pos().getBottomCenter() : in, STORM);
		}
		float side = at / 6 % 2 == 0 ? 55 : -55;
		Vec3 ahead = Vec3.directionFromRotation(0, me.getYRot() + (at < 6 ? 0 : side)).scale(6);
		me.look(me.eyes().add(ahead).subtract(0, 1.2, 0), 40);
		me.face(at < 10 ? .8f : 0, at / 6 % 2 == 0 ? .2f : -.2f);
		if (at > LOOKS) {
			to(Step.LOOT);
		}
	}

	/** Схватил: лицо вплотную, крик, и через полсекунды он летит в стену */
	private void seize() {
		struck = true;
		Memory memory = Memory.of(level);
		if (memory.person(target).pardoned) {
			grab(target);      // один раз уже швырнул и ушёл
			return;
		}
		memory.struck(level, target, false);
		settled();
		me.getNavigation().stop();
		me.reach(false);
		me.bend(.72f);
		me.face(1, .1f);
		me.hold(true);
		scared(.8f);
		if (fresh(target)) {
			Memory.of(level).person(target).screamedAt = level.getGameTime();
			cry(target, IntruderSounds.SCREAMER);
		} else {
			cry(target, IntruderSounds.LUNGE);
		}
		Grab.send(target, me, SEIZES, 0);
		to(Step.SEIZE);
	}

	/** Швыряет прочь от себя, в стену за спиной. Ранит слегка и никогда не добивает. */
	private void hurl(ServerPlayer who) {
		Vec3 away = who.position().subtract(me.position()).multiply(1, 0, 1);
		away = away.lengthSqr() < .01 ? Vec3.directionFromRotation(0, me.getYRot()) : away.normalize();
		me.getNavigation().stop();
		me.reach(false);
		me.raiseHand(1.8f);
		later(5, () -> me.raiseHand(0));
		who.hurt(level.damageSources().source(IntruderInit.DAMAGE, me), Math.min(3, who.getHealth() - 1));
		who.setDeltaMovement(away.x * .95, .42, away.z * .95);
		who.hurtMarked = true;
		Down.knock(who, me.getId(), 55);
		bleeds(who);
		sound(IntruderSounds.GRAB, who.position().add(0, 1, 0), 1, .9f);
		later(6, () -> sound(IntruderSounds.STEP_FLOOR, who.position(), 1.6f, .55f));
		scared(.8f);
	}

	/** Секунда на всё: крышка, рука внутрь, добыча в кулаке, и его уже нет */
	private void snatch() {
		Vec3 box = Vec3.atCenterOf(loot);
		me.turnTo(box, 40);
		me.bend(.85f);
		me.look(at < 8 ? box : target.getEyePosition(), 40);
		switch (at) {
			case 1 -> {
				lid(true);
				me.raiseHand((float) (loot.getY() + 1.1 - me.getY()));
				sound(SoundEvents.CHEST_LOCKED, box, 1, .6f);
			}
			case 3 -> {
				me.raiseHand((float) (loot.getY() + .4 - me.getY()));
				me.tap();
				sound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), box, 1.2f, .6f);
			}
			case 6 -> steal();
			case 8 -> {
				me.raiseHand(0);
				lid(false);           // молча: крик у сундука только мешал бы бегству
			}
			default -> {
				if (at > 11) {
					flee();
				}
			}
		}
	}

	/** Ближайший к нему сундук, бочка или печь, где есть что взять */
	private boolean find() {
		BlockPos from = me.blockPosition();
		BlockPos best = null;
		Vec3 bestBeside = null;
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-9, -1, -9), from.offset(9, 2, 9))) {
			var entity = level.getBlockEntity(pos);
			if (!(entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity || entity instanceof AbstractFurnaceBlockEntity)
					|| pick((Container) entity) < 0 || best != null && pos.distSqr(from) >= best.distSqr(from) || !house.contains(pos.above())) {
				continue;
			}
			for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				Vec3 spot = Vec3.atBottomCenterOf(pos.relative(side));
				if (Sight.standable(level, BlockPos.containing(spot)) && (!pos.equals(best) || spot.distanceTo(me.position()) < bestBeside.distanceTo(me.position()))) {
					best = pos.immutable();       // с ближней стороны, а не через крышку
					bestBeside = spot;
				}
			}
		}
		loot = best;
		beside = bestBeside;
		return best != null;
	}

	private static int pick(Container box) {
		for (int slot = 0; slot < box.getContainerSize(); slot++) {
			if (junk(box.getItem(slot))) {
				return slot;
			}
		}
		return -1;
	}

	static boolean junk(ItemStack stack) {
		if (stack.isEmpty() || stack.isEnchanted() || stack.getRarity() != Rarity.COMMON || stack.has(DataComponents.CUSTOM_NAME) || stack.has(DataComponents.CUSTOM_DATA)) {
			return false;
		}
		Item item = stack.getItem();
		if (stack.has(DataComponents.FOOD)) {
			return item != Items.GOLDEN_APPLE && item != Items.ENCHANTED_GOLDEN_APPLE && item != Items.GOLDEN_CARROT;
		}
		return JUNK.contains(item) || stack.is(ItemTags.PLANKS) || stack.is(ItemTags.LOGS);
	}

	private void steal() {
		if (level.getBlockEntity(loot) instanceof Container box) {
			int slot = pick(box);
			if (slot >= 0) {
				me.setItemInHand(InteractionHand.MAIN_HAND, box.removeItem(slot, 1 + random.nextInt(3)));      // уносит в кулаке у всех на виду
				box.setChanged();
				sound(SoundEvents.ITEM_PICKUP, Vec3.atCenterOf(loot), 1, .6f);
			}
		}
	}

	private void lid(boolean open) {
		var state = level.getBlockState(loot);
		if (state.getBlock() instanceof ChestBlock) {
			level.blockEvent(loot, state.getBlock(), 1, open ? 1 : 0);
			level.playSound(null, loot, open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, .8f, .8f);
		}
	}

	private void to(Step step) {
		this.step = step;
		beat = 0;
		me.reach(step == Step.RUSH || step == Step.POUNCE || step == Step.DRAG);
		next();
	}
}
