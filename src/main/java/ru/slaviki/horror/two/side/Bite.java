package ru.slaviki.horror.two.side;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.TwoInit;

/**
 * Клёв. Лунка в домике на льду. Леска дёргается - тяните в этот миг (ПКМ). Две поклёвки обычные, третья тянет сильнее вас:
 * отпустить или вытащить. Оба конца закрывают дело, но по-разному.
 */
final class Bite extends Side {
	/** Как часто клюёт и сколько тиков на то, чтобы успеть */
	private static final int EVERY = 90, WINDOW = 30;

	Bite() {
		super("bite", Place.ZAOZERYE, "sit", "catch", "big");
	}

	private BlockPos hole() {
		return mark("lake_ice", "hole");
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		return points("hole", hole());
	}

	@Override
	protected void tick(Scene s, String step) {
		if (!step.equals("catch") || !s.every(EVERY) || s.near(hole(), 6).isEmpty()) {
			return;
		}
		s.here().putLong("bite", s.now + WINDOW);
		s.sound(hole(), SoundEvents.FISHING_BOBBER_SPLASH, 1.4f, 1);
		puff(s, ParticleTypes.SPLASH, hole(), 10, .2);
		s.near(hole(), 6).forEach(p -> s.tell(p, "bite.now"));
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		switch (step) {
			case "sit" -> {
				if (s.hold(player, id + "sit", 30)) {
					s.tell(player, "bite.sit");
					s.next();
				}
			}
			case "catch" -> {
				if (!s.tap(player, id + "pull")) {
					return true;
				}
				if (s.here().getLong("bite") < s.now) {
					s.tell(player, "bite.miss");
					return true;
				}
				s.here().putLong("bite", 0);
				s.sound(pos, SoundEvents.FISHING_BOBBER_RETRIEVE, 1, 1);
				s.give(player, item(s.get("fish") == 0 ? "minecraft:cod" : "minecraft:salmon", 2));
				if (s.add("fish") >= 2) {
					s.next();
				}
			}
			default -> {
				if (s.tap(player, id + "big")) {
					s.ask(player, "bite", 2, player.blockPosition());
				}
			}
		}
		return true;
	}

	@Override
	protected void enter(Scene s, String step) {
		if (step.equals("big")) {
			s.sound(hole(), TwoInit.ROPE, 2, .6f);
			s.near(hole(), 8).forEach(p -> s.tell(p, "bite.big"));
		}
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("big")) {
			return;
		}
		if (choice == 0) {
			s.clue(hole(), "bite.free");
			s.give(player, item("slaviki_wear:felt_boots", 1));
		} else {
			s.sound(hole(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 2, .5f);
			puff(s, ParticleTypes.SPLASH, hole(), 60, .6);
			s.clue(hole(), "bite.caught");
			s.give(player, note("bite"));
			s.give(player, item("minecraft:iron_ingot", 12));
			s.debt(Shift.Sign.VISIT);
			s.haunt(player, false, "stare", "prowl", "knock");
		}
		s.next();
	}

	@Override
	protected int[] count(Scene s, String step) {
		return step.equals("catch") ? new int[]{s.get("fish"), 2} : null;
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:mittens");
	}
}
