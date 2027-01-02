package ru.slaviki.horror.two.side;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.two.Scene;

/**
 * Номерная станция. По рации идут пары цифр: строка и слово. Ключ - книжка стихов в избе-читальне Нижних Елей.
 * Складываются «вода», «камень», «ведро» - это колодец. Копать там; не там - он услышит.
 */
final class Numbers extends Side {
	/** Полка с нужной книгой по счёту */
	private static final int SHELF = 2;

	Numbers() {
		super("numbers", Place.NIZHNIE, "listen", "book", "decode", "dig");
	}

	private BlockPos desk() {
		return local("fir_reader", -2, 1, -2);
	}

	private BlockPos cache() {
		return local("ked_well", 0, 0, 2);
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "listen" -> all.put("desk", desk());
			case "book" -> {
				for (int i = 0; i < 4; i++) {
					all.put("shelf" + i, local("fir_reader", -3 + i, 2, -3));
				}
			}
			case "decode" -> all.put("desk", desk());
			default -> all.put("dig", cache());
		}
		return all;
	}

	private static void broadcast(Scene s) {
		s.radio(20, "kolya", "numbers.call");
		s.radio(80, "kolya", "numbers.code");
	}

	@Override
	protected void tick(Scene s, String step) {
		if (step.equals("listen") && s.every(400) && !s.near(desk(), 30).isEmpty()) {
			broadcast(s);
		}
		if (step.equals("dig") && s.every(30) && !s.near(cache(), 20).isEmpty()) {
			puff(s, ParticleTypes.SNOWFLAKE, cache().above(), 3, .4);
		}
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		switch (step) {
			case "listen" -> {
				if (s.hold(player, id + spot, 40)) {
					broadcast(s);
					s.give(player, note("numbers.code"));
					s.next();
				}
			}
			case "book" -> {
				if (s.hold(player, id + spot, 20)) {
					int i = spot.charAt(5) - '0';
					s.sound(pos, SoundEvents.BOOK_PAGE_TURN, 1, 1);
					if (i == SHELF) {
						s.give(player, note("numbers.poem"));
						s.next();
					} else {
						s.tell(player, "numbers.tale" + (i % 3));
					}
				}
			}
			case "decode" -> {
				if (s.tap(player, id + spot)) {
					s.ask(player, "numbers", 4, player.blockPosition());
				}
			}
			default -> {
				if (s.hold(player, id + spot, 60)) {
					s.sound(pos, SoundEvents.SHOVEL_FLATTEN, 1, .7f);
					puff(s, ParticleTypes.SNOWFLAKE, pos.above(), 25, .3);
					s.give(player, note("numbers.cache"));
					s.next();
				}
			}
		}
		return true;
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("decode")) {
			return;
		}
		if (choice == 0) {
			s.tell(player, "numbers.right");
			s.next();
		} else {
			s.tell(player, "numbers.wrong");
			if (s.once("mistake")) {
				s.debt(Shift.Sign.EXPOSED);
				s.haunt(player, false, "stare", "prowl");
			}
		}
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:aviators");
		one(s, item("minecraft:iron_ingot", 16));
		one(s, item("minecraft:coal", 24));
		one(s, item("minecraft:golden_carrot", 8));
		s.chapter.gift("numbers");
		s.clue(cache(), "numbers.voice");
		s.radio(80, "kolya", "numbers.end");
	}
}
