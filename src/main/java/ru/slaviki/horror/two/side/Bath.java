package ru.slaviki.horror.two.side;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.two.Chapter;
import ru.slaviki.horror.two.Dummy;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Банный день. Натаскать дров, поддать пару и посчитать силуэты на полке: их на один больше, чем вас.
 * Баня потом греет: под крышей у печки не мёрзнут.
 */
final class Bath extends Side {
	private static final String KIND = "bath";
	private static final int WOOD = 3, LADLES = 4, MOST = 5;

	Bath() {
		super("bath", Place.KEDROVKA, "wood", "steam", "count");
	}

	private static BlockPos stove() {
		return Spots.local(Place.KEDROVKA, "ked_bath", 4, 1, -4);
	}

	/** Внутри парной после дела: источник тепла */
	static boolean warms(ServerLevel level, BlockPos pos) {
		return Chapter.of(level.getServer()).has("bath") && pos.closerThan(stove(), 10) && !level.canSeeSky(pos.above());
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		return switch (step) {
			case "wood" -> points(s.here().getBoolean("carry") ? "stove" : "logs", s.here().getBoolean("carry") ? stove() : local("ked_bath", -4, 1, 2));
			case "steam" -> points("water", local("ked_bath", 2, 1, -4));
			default -> points("stove", stove());
		};
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (step.equals("count")) {
			if (s.tap(player, id + spot)) {
				s.ask(player, "bath", 6, player.blockPosition());
			}
			return true;
		}
		if (!s.hold(player, id + spot, 20)) {
			return true;
		}
		switch (spot) {
			case "logs" -> {
				s.here().putBoolean("carry", true);
				s.sound(pos, SoundEvents.WOOD_PLACE, 1, .8f);
			}
			case "stove" -> {
				s.here().putBoolean("carry", false);
				s.sound(pos, SoundEvents.FIRECHARGE_USE, .8f, .7f);
				puff(s, ParticleTypes.LAVA, pos, 4, .2);
				if (s.add("wood") >= WOOD) {
					s.next();
				}
			}
			default -> {
				s.sound(pos, TwoInit.STEAM, 1.2f, 1);
				puff(s, ParticleTypes.CLOUD, stove(), 40, 1.2);
				if (s.add("ladles") >= LADLES) {
					s.next();
				}
			}
		}
		return true;
	}

	@Override
	protected void tick(Scene s, String step) {
		if (!step.equals("count")) {
			return;
		}
		if (s.loaded(stove()) && s.once("ghosts")) {
			Dummy.remove(s.level, KIND, stove(), 12);
			int number = Math.min(MOST, s.crew.size()) + 1;
			for (int i = 0; i < number; i++) {
				// на полке вдоль западной стены, потом на лавке напротив
				BlockPos seat = i < 4 ? local("ked_bath", -4, 2, -1 - i) : local("ked_bath", -6 + i, 1, 4);
				Dummy.put(s.level, KIND, seat.getBottomCenter(), i < 4 ? -90 : 180, true);
			}
			s.data().putInt("ghosts", number);
		}
		if (s.every(8) && !s.near(stove(), 14).isEmpty()) {
			puff(s, ParticleTypes.CLOUD, local("ked_bath", 0, 2, -2), 3, 1.6);
		}
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("count")) {
			return;
		}
		if (choice + 1 == s.data().getInt("ghosts")) {
			s.gust(stove(), 12);
			s.radio(40, "vera", "bath.count", s.crew.size());
			s.next();
		} else {
			s.tell(player, "bath.again");
		}
	}

	@Override
	protected int[] count(Scene s, String step) {
		return switch (step) {
			case "wood" -> new int[]{s.get("wood"), WOOD};
			case "steam" -> new int[]{s.get("ladles"), LADLES};
			default -> null;
		};
	}

	@Override
	protected void reward(Scene s) {
		s.chapter.gift("bath");
		all(s, "slaviki_wear:felt_boots");
		s.radio(120, "vera", "bath.end");
	}

	@Override
	protected void clean(Scene s) {
		Dummy.remove(s.level, KIND, stove(), 16);
	}
}
