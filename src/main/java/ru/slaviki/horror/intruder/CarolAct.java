package ru.slaviki.horror.intruder;

import java.util.Comparator;
import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Колядки: в дверь стучат, за ней поют, в окно видно маску зайца. Открыли и дали любую еду - кланяется и до утра не трогает.
 * Не открыли - поёт под каждым окном. Открыли и ничего не дали - входит.
 * Приёмы: почти правильно; обычай, у которого есть условие.
 */
public final class CarolAct extends Act {
	public static final String ID = "carol";

	private enum Part { COME, KNOCK, SING, MEET, BOW, ROUND, ENTER }

	private static final int KNOCKS = 3, APART = 14;
	/** Песня под дверью, ожидание угощения и куплет под окном */
	private static final int SONG = 20 * 20, ASKS = 20 * 12, VERSE = 20 * 9;
	private static final int WINDOWS = 4;

	private final House house;
	private final House.Opening door;
	private final Vec3 stand;
	private final List<House.Opening> windows;
	private Part part = Part.COME;
	private int window;
	private boolean sings, met;

	private CarolAct(Stage s, House.Opening door) {
		super(ID, s.level(), s.target());
		this.door = door;
		house = s.house();
		stand = door.stand(level, 1.35);
		windows = house.openings.stream().filter(o -> o.kind() == House.Kind.WINDOW && Sight.standable(level, net.minecraft.core.BlockPos.containing(o.stand(level, 1.4))))
				.sorted(Comparator.comparingDouble(o -> o.center().distanceTo(door.center()))).limit(WINDOWS).toList();
	}

	private static House.Opening door(Stage s) {
		return s.house() == null ? null : s.house().openings.stream().filter(o -> o.kind() == House.Kind.DOOR && closed(s.level().getBlockState(o.pos())))
				.min(Comparator.comparingDouble(o -> o.center().distanceTo(s.target().position()))).orElse(null);
	}

	private static boolean closed(BlockState state) {
		return state.getBlock() instanceof DoorBlock && !state.getValue(DoorBlock.OPEN);
	}

	static double weight(Stage s) {
		return s.inside() && s.night() && !StairsAct.tower(s) && !Wheels.deadly(s.level()) && door(s) != null ? 1.3 * Math.max(.4, s.drawn()) : 0;
	}

	static CarolAct plan(Stage s) {
		House.Opening door = !s.force() && StairsAct.tower(s) ? null : door(s);
		if (door == null) {
			return null;
		}
		CarolAct act = new CarolAct(s, door);
		return s.force() || Stage.afoot(s.level(), act.stand) ? act : null;
	}

	@Override
	protected boolean posing() {
		return part != Part.COME;
	}

	@Override
	protected boolean shared() {
		return true;
	}

	/** Дверь - часть сцены: сам он её не открывает, пока не войдёт */
	@Override
	protected boolean opensDoors() {
		return part == Part.ENTER;
	}

	@Override
	public Vec3 stage() {
		return stand;
	}

	boolean waitsTreat() {
		return part == Part.MEET;
	}

	private void to(Part now) {
		part = now;
		next();
	}

	/** Поёт: звук один на куплет, строка внизу экрана - тем, кто в доме */
	private void sing(Vec3 at, int verse) {
		level.playSound(null, at.x, at.y + 1.5, at.z, IntruderSounds.CAROL, SoundSource.HOSTILE, 1.4f, 1);
		Component line = Component.translatable("hud.slavikihorror.carol." + verse % 4);
		level.players().stream().filter(p -> house.contains(p.blockPosition()) || p.position().distanceTo(at) < 14).forEach(p -> p.displayClientMessage(line, true));
		wake();
	}

	private ServerPlayer near() {
		return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).min(Comparator.comparingDouble(p -> p.distanceToSqr(me))).orElse(target);
	}

	@Override
	protected void run() {
		me.guise(Intruder.Guise.HARE);
		me.steps(part == Part.COME && me.position().distanceTo(stand) > 16 ? Intruder.Steps.SILENT : Intruder.Steps.PLAYER);
		if (part != Part.COME && part != Part.BOW && part != Part.ENTER && treat()) {
			return;
		}
		switch (part) {
			case COME -> {
				if (!closed(level.getBlockState(door.pos()))) {
					fail();
					return;
				}
				me.shoes(true);
				if (arrive(stand, Intruder.CREEP * 1.15, .9)) {
					to(Part.KNOCK);
				}
			}
			case KNOCK -> {
				facing();
				me.raiseHand((float) (door.pos().getY() + 1.5 - me.getY()));
				int since = at - 10, n = since / APART;
				if (since >= 0 && since % APART == 0 && n < KNOCKS) {
					me.tap();
				}
				if (since >= 0 && since % APART == 2 && n < KNOCKS) {
					sound(IntruderSounds.KNOCK_WOOD, door.center(), 1, 1.15f);
					wake();
				}
				if (opened()) {
					return;
				}
				if (since > KNOCKS * APART + 8) {
					me.raiseHand(0);
					scared(.1f);
					to(Part.SING);
				}
			}
			case SING -> {
				facing();
				sways();
				if (at % VERSE == 10) {
					sing(stand, at / VERSE);
				}
				if (opened()) {
					return;
				}
				if (at > SONG) {
					scared(.1f);
					sings = false;
					to(Part.ROUND);
				}
			}
			case MEET -> {
				// стоит с протянутой ладонью и ждёт угощения. Голову под маской склоняет набок
				ServerPlayer one = near();
				hold(stand);
				me.turnTo(one.position(), 10);
				me.look(one.getEyePosition(), 7);
				me.raiseHand(1.3f);
				me.bend(.12f);
				me.face(0, at > 60 ? .22f : 0);
				if (at == 4) {
					one.displayClientMessage(Component.translatable("hud.slavikihorror.carol.ask"), true);
				}
				if (closed(level.getBlockState(door.pos())) && at > 10) {
					// захлопнули перед носом: поёт дальше, но уже под окнами
					me.raiseHand(0);
					me.face(0, 0);
					scared(.15f);
					sings = false;
					to(Part.ROUND);
				} else if (at > ASKS) {
					me.raiseHand(0);
					scared(.35f);
					to(Part.ENTER);
				}
			}
			case BOW -> {
				hold(me.position());
				me.raiseHand(0);
				me.face(0, 0);
				me.bend(at < 34 ? Math.min(.55f, at * .025f) : Math.max(0, .55f - (at - 34) * .03f));
				if (at == 12) {
					level.sendParticles(ParticleTypes.SNOWFLAKE, me.getX(), me.getY() + 2.6, me.getZ(), 18, .3, .2, .3, .02);
				}
				if (at > 56) {
					ends("угостили");
					settled();
					leave(Intruder.WALK);
				}
			}
			case ROUND -> round();
			case ENTER -> enter();
		}
	}

	private void facing() {
		me.getNavigation().stop();
		me.shuffle(stand, .09);
		me.turnTo(door.center(), 9);
		me.look(door.center().add(0, 1, 0), 7);
	}

	/** Покачивается в такт */
	private void sways() {
		me.face(.06f + .05f * (float) Math.sin(at * .35), .12f * (float) Math.sin(at * .11));
	}

	/** Открыли дверь: он всё ещё здесь, в маске, и ждёт */
	private boolean opened() {
		if (closed(level.getBlockState(door.pos()))) {
			return false;
		}
		me.raiseHand(0);
		if (!met) {
			met = true;
			sting(near());
			scared(.35f);
		}
		to(Part.MEET);
		return true;
	}

	/** Под каждым окном по куплету, маска вровень со стеклом */
	private void round() {
		if (window >= windows.size()) {
			ends("не открыли");
			leave(Intruder.CREEP);
			return;
		}
		House.Opening one = windows.get(window);
		Vec3 spot = one.stand(level, 1.4);
		if (!sings) {
			if (arriveSoft(spot, Intruder.WALK, .9) && me.position().distanceTo(spot) < 1.2) {
				sings = true;
				next();
			} else if (at > 20 * 14) {
				window++;       // к этому окну не подойти
				next();
			}
			return;
		}
		if (at == 1) {
			sing(spot, window);
		}
		me.getNavigation().stop();
		me.shuffle(spot, .09);
		me.bend(Intruder.EyeHeight.bendFor(one.pos().getY() + .5 - one.floor()));
		me.turnTo(one.facing(me.position()), 12);
		me.look(near().getEyePosition(), 6);
		sways();
		if (at == 40 && level.players().stream().anyMatch(p -> Sight.looks(p, me.eyes(), 35))) {
			scared(.15f);
		}
		if (at > VERSE || one.shut(level) && at > 30) {
			me.bend(0);
			sings = false;
			window++;
			next();
		}
	}

	/** Ничего не дали: входит сам */
	private void enter() {
		if (at == 1) {
			Memory memory = Memory.of(level);
			ends("ничего не дали");
			if (memory.phase(level) >= 3 && !memory.peaceful(level)) {
				prey = near();
				follow(HuntAct.ID);
				return;
			}
		}
		// в тихую ночь не тронет: пройдёт в дом, возьмёт своё место посреди комнаты и постоит
		Vec3 in = door.center().subtract(Vec3.atLowerCornerOf(door.out().getNormal()).scale(3));
		Vec3 to = new Vec3(in.x, door.pos().getY(), in.z);
		me.look(near().getEyePosition(), 8);
		if (arriveSoft(to, Intruder.CREEP, 1) || at > 20 * 8) {
			me.getNavigation().stop();
			if (at > 20 * 13) {
				scared(.3f);
				leave(Intruder.CREEP);
			}
		}
	}

	private static boolean food(ItemStack stack) {
		return !stack.isEmpty() && stack.has(DataComponents.FOOD);
	}

	/** Еду можно дать в руку или положить на порог */
	@Override
	boolean offered(ServerPlayer by, ItemStack stack) {
		if (part == Part.COME || part == Part.BOW || leaves() || !food(stack)) {
			return false;
		}
		stack.consume(1, by);
		thanks();
		return true;
	}

	private boolean treat() {
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, me.getBoundingBox().inflate(2.6, 1, 2.6))) {
			if (item.isAlive() && food(item.getItem()) && item.getOwner() instanceof ServerPlayer) {
				ItemStack left = item.getItem().copy();
				left.shrink(1);
				if (left.isEmpty()) {
					item.discard();
				} else {
					item.setItem(left);
				}
				thanks();
				return true;
			}
		}
		return false;
	}

	private void thanks() {
		sound(SoundEvents.ITEM_PICKUP, me.position(), .5f, .7f);
		Roadbook.of(level).feed(level);
		scared(.05f);
		to(Part.BOW);
	}
}
