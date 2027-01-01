package ru.slaviki.horror.intruder;

import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.SlowDoors;
import ru.slaviki.horror.story.HisTower;
import ru.slaviki.horror.story.StoryInit;

/**
 * Хозяин вернулся. В его вышке захлопнулась дверь и погас свет, а снизу по лестнице уже идут тяжёлые шаги, не торопясь.
 * Ответ честный: успеть к спуску против двери. Кто ушёл, тому он только смотрит вслед с мостика. Кто остался, того ловит у стола.
 */
public final class HostAct extends Act {
	public static final String ID = "host";
	/** Столько стоит в дверях: последняя секунда, чтобы проскочить */
	private static final int DOORWAY = 36;

	enum Step { COME, CLIMB, RISE, DOOR, ENTER, HOST, WATCH }

	private final HisTower.Place place;
	private final List<BlockPos> steps;
	private final BlockPos hatch;
	private final Vec3 landing, porch;
	private Step step = Step.COME;

	private HostAct(Stage s, HisTower.Place place, StairsAct stairs, Vec3 landing, Vec3 porch) {
		super(ID, s.level(), s.target());
		this.place = place;
		steps = stairs.steps();
		hatch = stairs.hatch();
		this.landing = landing;
		this.porch = porch;
	}

	/** null - цель не в его вышке или к ней не подняться */
	static HostAct plan(Stage s) {
		HisTower.Place place = HisTower.place(s.level(), s.target().blockPosition());
		return place == null ? null : plan(s, place);
	}

	static HostAct plan(Stage s, HisTower.Place place) {
		House.Scan scan = new House.Scan(s.level(), place.room());
		while (!scan.tick(2000)) {
			// комната маленькая
		}
		if (scan.result() == null) {
			return null;
		}
		StairsAct stairs = StairsAct.plan(new Stage(s.level(), s.target(), scan.result(), s.phase(), s.light(), s.force(), s.person()));
		if (stairs == null) {
			return null;
		}
		Vec3 middle = Vec3.atBottomCenterOf(place.room());
		Vec3 landing = BlockPos.betweenClosedStream(stairs.hatch().offset(-3, 1, -3), stairs.hatch().offset(3, 1, 3)).filter(p -> Sight.standable(s.level(), p) && !scan.result().contains(p))
				.map(Vec3::atBottomCenterOf).filter(p -> p.distanceTo(Vec3.atCenterOf(stairs.hatch())) > 1.2).min(Comparator.comparingDouble(p -> p.distanceTo(Vec3.atCenterOf(stairs.hatch())))).orElse(null);
		Vec3 door = Vec3.atBottomCenterOf(place.door()), out = door.subtract(middle);
		// дверь стоит в стене, а не напротив середины: наружу - по той оси, что длиннее
		Vec3 way = Math.abs(out.x) > Math.abs(out.z) ? new Vec3(Math.signum(out.x), 0, 0) : new Vec3(0, 0, Math.signum(out.z));
		return landing == null ? null : new HostAct(s, place, stairs, landing, door.add(way.scale(1.2)));
	}

	/** Остался за столом с ним наедине: это выбор человека, и тихая ночь его не отменяет */
	@Override
	protected boolean dares() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return Vec3.atBottomCenterOf(steps.getFirst());
	}

	@Override
	protected boolean posing() {
		return step.ordinal() >= Step.DOOR.ordinal();
	}

	@Override
	protected boolean shared() {
		return true;
	}

	Step state() {
		return step;
	}

	private ServerPlayer guest() {
		return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && place.inside(p.blockPosition())).min(Comparator.comparingDouble(me::distanceToSqr)).orElse(null);
	}

	private boolean anyone() {
		return level.players().stream().anyMatch(p -> p.isAlive() && !p.isSpectator() && p.blockPosition().distSqr(place.room()) < 90 * 90);
	}

	@Override
	protected void run() {
		if (step.ordinal() < Step.WATCH.ordinal() && !anyone()) {
			leave(Intruder.WALK);
			return;
		}
		switch (step) {
			case COME -> {
				// у себя дома он не крадётся
				me.steps(Intruder.Steps.HEAVY);
				if (arriveSoft(stage(), Intruder.WALK, 1)) {
					level.playSound(null, steps.getFirst(), StoryInit.MAST, SoundSource.BLOCKS, 1.6f, .8f);
					scared(.2f);
					to(Step.CLIMB);
				} else if (at > 20 * 60) {
					fail();
				}
			}
			case CLIMB -> {
				me.steps(Intruder.Steps.HEAVY);
				if (at % 90 == 45) {
					level.playSound(null, me.blockPosition(), StoryInit.MAST, SoundSource.BLOCKS, 1.4f, .85f);
				}
				if (me.getY() > hatch.getY() - 5) {
					BlockState lid = level.getBlockState(hatch);
					if (lid.getBlock() instanceof HatchBlock && !lid.getValue(TrapDoorBlock.OPEN)) {
						// свой люк он открывает сам, запирать его бесполезно
						level.setBlock(hatch, lid.setValue(TrapDoorBlock.OPEN, true).setValue(HatchBlock.AJAR, false), 3);
						level.playSound(null, hatch, net.minecraft.sounds.SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1, .6f);
					}
				}
				if (StairsAct.walk(me, steps, true, Intruder.WALK, at)) {
					to(Step.RISE);
				} else if (at > 900) {
					fail();
				}
			}
			case RISE -> {
				if (arriveSoft(landing, Intruder.WALK, .9)) {
					to(guest() == null ? Step.WATCH : Step.DOOR);
				} else if (at > 200) {
					leave(Intruder.WALK);
				}
			}
			case DOOR -> {
				if (guest() == null) {
					to(Step.WATCH);
				} else if (arriveSoft(porch, Intruder.WALK * .8, .8) || at > 160) {
					to(Step.ENTER);
				}
			}
			case ENTER -> {
				hold(porch);
				me.turnTo(place.room().getCenter(), 12);
				me.look(place.room().getCenter().add(0, 1, 0), 8);
				me.bend(.4f);
				if (at == 8 && level.getBlockState(place.door()).getBlock() instanceof DoorBlock) {
					SlowDoors.open(level, place.door(), me, 30);
				}
				ServerPlayer guest = guest();
				if (at == 26 && guest != null) {
					me.look(guest.getEyePosition(), 20);
					me.face(0, .25f);
					sting(guest);
					scared(.4f);
				}
				if (at > DOORWAY) {
					me.face(0, 0);
					to(guest == null ? Step.WATCH : Step.HOST);
				}
			}
			case HOST -> {
				ServerPlayer guest = guest();
				if (guest == null) {
					to(Step.WATCH);
					return;
				}
				prey = guest;
				me.look(guest.getEyePosition(), 20);
				me.reach(me.distanceTo(guest) < 4);
				if (catchIfClose(guest)) {
					return;
				}
				if (arriveSoft(guest.position(), Intruder.WALK * 1.1, 1.6) && at > 40 || at > 20 * 14) {
					// залез туда, куда не дотянуться: хозяин подождёт снаружи
					me.reach(false);
					scared(.2f);
					leave(Intruder.WALK);
				}
			}
			case WATCH -> {
				// провожает взглядом с мостика: видел, запомнил
				me.reach(false);
				ServerPlayer near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).min(Comparator.comparingDouble(me::distanceToSqr)).orElse(target);
				if (at < 90 && place.zip() != null) {
					arriveSoft(Vec3.atBottomCenterOf(place.zip()), Intruder.WALK, 1.8);
				} else {
					me.getNavigation().stop();
				}
				me.look(near.getEyePosition(), 6);
				if (at > 50 && watcher(30) != null) {
					sting(near);
					scared(.02f);
				}
				if (guest() != null && at > 40) {
					to(Step.DOOR);      // вернулись, пока он здесь
				} else if (at > 20 * 12 || near.distanceTo(me) < 4 && at > 20) {
					scared(.2f);
					if (near.distanceTo(me) >= 4 || !catchIfClose(near)) {
						leave(Intruder.WALK);
					}
				}
			}
		}
	}

	private void to(Step next) {
		step = next;
		next();
	}
}
