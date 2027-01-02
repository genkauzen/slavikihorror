package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.home.WardrobeEntity;

/**
 * Сюрприз: пока вас нет дома, он залезает в ваш же шкаф и ждёт. Скрипит дверцей, когда рядом ходят, и это честный знак.
 * Открыли - он там. Не открыли - выйдет, когда все уйдут. Из шкафа сам не бросается: решает тот, кто взялся за ручку.
 */
public final class ClosetAct extends Act {
	public static final String ID = "closet";
	private static final int PATIENCE = 20 * 60 * 4;
	/** Так редко одному человеку: второй раз за вечер это уже не сюрприз */
	private static final long REST = 72000;

	private enum Step { COME, WAIT, OUT }

	private final BlockPos base;
	private final Vec3 front;
	private Step step = Step.COME;
	private int creaks;

	private ClosetAct(Stage s, BlockPos base, Vec3 front) {
		super(ID, s.level(), s.target());
		this.base = base;
		this.front = front;
	}

	static double weight(Stage s) {
		long ago = s.level().getGameTime() - s.person().shown.getOrDefault(ID, Long.MIN_VALUE / 2);
		return s.house() != null && s.phase() > 0 && !s.underground() && ago > REST && !StairsAct.tower(s) && find(s) != null ? 1.4 : 0;
	}

	/** Пустой закрытый шкаф в доме, где сейчас никого */
	private static WardrobeEntity find(Stage s) {
		AABB box = s.house().bounds;
		if (Sight.nearest(s.level(), box.getCenter()) < 18) {
			return null;
		}
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.getMinPosition()), BlockPos.containing(box.getMaxPosition()))) {
			if (ru.slaviki.horror.park.Atlas.live(s.level(), pos) && s.level().getBlockState(pos).getBlock() instanceof WardrobeBlock && s.level().getBlockEntity(pos) instanceof WardrobeEntity wardrobe
					&& wardrobe.hides() && !Hiding.occupied(s.level(), pos)) {
				return wardrobe;
			}
		}
		return null;
	}

	/** Для тестов и съёмки: в этот шкаф */
	static ClosetAct into(Stage s, WardrobeEntity wardrobe) {
		return new ClosetAct(s, wardrobe.getBlockPos().immutable(), wardrobe.front());
	}

	static ClosetAct plan(Stage s) {
		WardrobeEntity wardrobe = s.house() == null ? null : find(s);
		if (wardrobe == null) {
			return null;
		}
		Vec3 front = wardrobe.front();
		return front == null || !s.level().isPositionEntityTicking(wardrobe.getBlockPos()) ? null : new ClosetAct(s, wardrobe.getBlockPos().immutable(), front);
	}

	@Override
	public Vec3 stage() {
		return front;
	}

	@Override
	protected boolean upstairs() {
		return true;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	private WardrobeEntity wardrobe() {
		return level.getBlockEntity(base) instanceof WardrobeEntity one ? one : null;
	}

	boolean waits() {
		return step == Step.WAIT;
	}

	@Override
	protected void run() {
		WardrobeEntity wardrobe = wardrobe();
		if (wardrobe == null) {
			emerges();
			leave(Intruder.RUN);      // шкаф сломали
			return;
		}
		Vec3 middle = wardrobe.middle();
		switch (step) {
			case COME -> {
				if (Sight.nearest(level, me.position()) < 14 || Sight.anyoneSees(level, me.position())) {
					ends("хозяева вернулись раньше");
					leave(Intruder.WALK);
				} else if (sneak(front, Intruder.WALK, 1.3, true)) {
					wardrobe.set(0, 0);
					wardrobe.set(1, 0);
					me.getNavigation().stop();
					me.setInvisible(true);      // дверцы закрыты, а тело шире шкафа: сквозь доски торчать нечему
					me.setSilent(true);
					me.setNoGravity(true);
					me.moveTo(middle.x, middle.y, middle.z);
					to(Step.WAIT);
				} else if (at > 20 * 60) {
					fail();
				}
			}
			case WAIT -> {
				me.getNavigation().stop();
				me.setDeltaMovement(Vec3.ZERO);
				me.moveTo(middle.x, middle.y, middle.z);
				me.bend(1);
				ServerPlayer near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && p.distanceToSqr(front) < 7 * 7)
						.min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(front))).orElse(null);
				if (wardrobe.open(0) > .35f || wardrobe.open(1) > .35f) {
					prey = near == null ? target : near;
					to(Step.OUT);
					return;
				}
				if (near != null && at % 20 == 0 && random.nextInt(9) == 0 && creaks < 5) {
					creaks++;
					level.playSound(null, front.x, front.y + 1, front.z, HomeInit.WARDROBE_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, .28f, .7f);
				}
				if (at > PATIENCE && near == null && !Sight.anyoneSees(level, front)) {
					ends(creaks > 0 ? "не открыли" : "не дождался");
					emerges();
					leave(Intruder.WALK);
				}
			}
			case OUT -> {
				ServerPlayer who = prey();
				if (at == 1) {
					wardrobe.burst();
					emerges();
					me.look(who.getEyePosition(), 90);
					me.turnTo(who.position(), 90);
					me.face(1, .1f);
					me.bend(.5f);
					scared(.8f);
					sting(who);
					peak();
					if (fresh(who) && me.distanceTo(who) < 5) {
						jumpscare(who, 0);
					} else {
						sound(IntruderSounds.LUNGE, me.eyes(), 1.4f, 1);
					}
				}
				me.turnTo(who.position(), 30);
				me.look(who.getEyePosition(), 40);
				if (at > 16) {
					ends("открыли шкаф");
					settled();
					if (Memory.of(level).phase(level) > 3 && !Memory.of(level).peaceful(level) && random.nextInt(3) == 0) {
						follow(HuntAct.ID);
					} else {
						leave(Intruder.RUN);
						leapAway(true);
					}
				}
			}
		}
	}

	/** Снова в полный рост перед дверцами */
	private void emerges() {
		if (me == null || !me.isInvisible()) {
			return;
		}
		me.setInvisible(false);
		me.setSilent(false);
		me.setNoGravity(false);
		me.moveTo(front.x, front.y, front.z);
		me.bend(0);
	}

	@Override
	protected void leave(double pace) {
		emerges();
		super.leave(pace);
	}

	@Override
	protected void undo() {
		emerges();
	}

	private void to(Step next) {
		step = next;
		next();
	}
}
