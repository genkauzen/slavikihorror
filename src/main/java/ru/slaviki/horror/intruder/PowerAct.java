package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.GeneratorBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;

/**
 * Глушит генератор: наверху гаснет свет и молчит рация, приходится спускаться. Сам прячется рядом и смотрит, кто придёт.
 * Позже ещё и вынимает предохранитель, но бросает его неподалёку.
 */
public final class PowerAct extends Act {
	public static final String ID = "power";

	private enum Step { GO, WORK, HIDE, WAIT }

	private final Towers.Tower tower;
	private final BlockPos generator;
	private final Vec3 stand;
	private final boolean steals;
	private Step step = Step.GO;
	private Vec3 lair;
	private int abandoned;

	private PowerAct(Stage s, Towers.Tower tower, Vec3 stand) {
		super(ID, s.level(), s.target());
		this.tower = tower;
		this.stand = stand;
		generator = tower.generator;
		steals = s.phase() > 1 && s.random().nextInt(5) < s.phase() - 1;
	}

	/** Работающий генератор дома, где сидит цель; null - глушить нечего или недавно уже глушил */
	static Towers.Tower powered(Stage s) {
		Towers.Tower tower = Towers.of(s.level()).near(s.target().blockPosition(), 24);
		return tower != null && tower.engine() && s.level().isPositionEntityTicking(tower.generator)
				&& Towers.cuttable(s.level(), tower) ? tower : null;
	}

	static PowerAct plan(Stage s) {
		Towers.Tower tower = powered(s);
		if (tower == null) {
			return null;
		}
		// сначала спереди, у ручки; над самим генератором навес, поэтому на шаг дальше
		Direction front = s.level().getBlockState(tower.generator).getValue(GeneratorBlock.FACING);
		for (Direction side : List.of(front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite())) {
			for (int dy : new int[]{0, 1, -1}) {
				BlockPos feet = tower.generator.relative(side, 2).above(dy);
				if (Sight.standable(s.level(), feet)) {
					return new PowerAct(s, tower, Vec3.atBottomCenterOf(feet));
				}
			}
		}
		return null;
	}

	@Override
	public Vec3 stage() {
		return stand;
	}

	@Override
	protected void run() {
		Vec3 machine = generator.getCenter();
		switch (step) {
			case GO -> {
				if (cornered(8)) {
					scared(.3f);
					leave(Intruder.RUN);
				} else if (!tower.engine()) {
					fail();
				} else if (sneak(stand, me.position().distanceTo(stand) < 12 ? Intruder.CREEP : Intruder.WALK, .9)) {
					to(Step.WORK);
				}
			}
			case WORK -> {
				me.shuffle(stand, .09);
				me.turnTo(machine, 9);
				me.look(machine, 9);
				me.bend(.55f);
				if (at == 14) {
					me.gesture(Gesture.WORK, (float) (machine.y + .2 - me.getY()));
				}
				if (at == 32) {
					me.tap();
				}
				if (at == 34) {
					if (!Towers.of(level).cut(level, tower)) {
						fail();
						return;
					}
					scared(.3f);
				}
				if (at == 52 && steals) {
					me.tap();
					steal();
				}
				if (at == 64) {
					me.gesture(Gesture.NONE);
				}
				if (at > 76) {
					me.bend(0);
					lair = hidden(level, target.getEyePosition(), machine);
					if (lair == null) {
						leave(Intruder.CREEP);
					} else {
						to(Step.HIDE);
					}
				}
			}
			case HIDE -> {
				if (visitor(machine)) {
					return;
				}
				if (abandoned(machine)) {
					return;
				}
				if (arriveSoft(lair, Intruder.WALK, 1.2)) {
					to(Step.WAIT);
				} else if (at > 400) {
					leave(Intruder.CREEP);
				}
			}
			case WAIT -> {
				hold(lair);
				me.turnTo(machine, 6);
				count(machine.add(0, .8, 0));
				if (visitor(machine) || abandoned(machine)) {
					return;
				}
				if (at > 20 * 90) {
					leave(Intruder.CREEP);      // не спустились: темнота наверху - тоже дело
				}
			}
		}
	}

	private boolean abandoned(Vec3 machine) {
		if (Sight.nearest(level, me.position()) > 65 && !Sight.anyoneSees(level, me.position())) {
			if (++abandoned > 20 * 8) {
				leave(Intruder.CREEP);
				return true;
			}
		} else {
			abandoned = 0;
		}
		return false;
	}

	/** Кто-то спустился к генератору: дальше сцена для него. true - трюк закончен. */
	private boolean visitor(Vec3 machine) {
		ServerPlayer player = comer(level, me, machine, 7);
		if (player == null) {
			return false;
		}
		prey = player;
		scared(.2f);
		follow(ambush(level));
		return true;
	}

	/** Кто подошёл к месту, у которого он ждёт. Судит глазами и ушами, а не по координатам */
	static ServerPlayer comer(net.minecraft.server.level.ServerLevel level, Intruder me, Vec3 place, double near) {
		for (ServerPlayer player : level.players()) {
			Senses.Trace trace = me.senses().of(player);
			if (player.isAlive() && !player.isSpectator() && trace.where != null && level.getGameTime() - trace.when < 40 && trace.where.distanceTo(place) < near) {
				return player;
			}
		}
		return null;
	}

	/** Чем встречает пришедшего. Чем дольше знает людей, тем чаще нападает; мирную ночь режиссёр всё равно не нарушит */
	static String ambush(net.minecraft.server.level.ServerLevel level) {
		int phase = Memory.of(level).phase(level);
		return phase > 2 && level.random.nextInt(5) < phase - 1 ? HuntAct.ID : level.random.nextBoolean() ? PeekAct.ID : FollowAct.ID;
	}

	private void steal() {
		BlockState state = level.getBlockState(generator);
		if (!(state.getBlock() instanceof GeneratorBlock) || !state.getValue(GeneratorBlock.FUSE)) {
			return;
		}
		for (int i = 0; i < 12; i++) {
			double angle = random.nextDouble() * Math.PI * 2, far = 5 + random.nextDouble() * 4;
			Vec3 spot = ground(generator.getCenter().add(Math.cos(angle) * far, 0, Math.sin(angle) * far));
			if (spot != null && Math.abs(spot.y - generator.getY()) < 4 && level.getFluidState(BlockPos.containing(spot)).isEmpty()) {
				level.setBlock(generator, state.setValue(GeneratorBlock.FUSE, false), 3);
				ItemEntity fuse = new ItemEntity(level, spot.x, spot.y + .2, spot.z, new ItemStack(StoryInit.FUSE), 0, 0, 0);
				fuse.setUnlimitedLifetime();
				level.addFreshEntity(fuse);
				sound(StoryInit.PART, generator.getCenter(), .8f, .8f);
				return;
			}
		}
	}

	/** Где ждать: генератор видно, а из дома его самого нет */
	static Vec3 hidden(net.minecraft.server.level.ServerLevel level, Vec3 eye, Vec3 machine) {
		return Stage.spot(level, machine, 11, 19, p -> {
			Vec3 head = p.add(0, 2.8, 0);
			if (Sight.nearest(level, p) < 12 || !Sight.clear(level, head, machine.add(0, 1, 0), 1)) {
				return 0;
			}
			// не посреди снега, а у ствола, стены или под елью
			int near = 0;
			for (Direction side : Direction.Plane.HORIZONTAL) {
				near += level.getBlockState(BlockPos.containing(p.add(side.getStepX(), 1.5, side.getStepZ()))).isAir() ? 0 : 1;
			}
			return (Sight.figure(level, eye, p) ? .4 : 1) + Math.min(2, near) * .7;
		});
	}

	private void to(Step next) {
		step = next;
		next();
	}
}
