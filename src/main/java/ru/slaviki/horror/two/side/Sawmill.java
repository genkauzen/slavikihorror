package ru.slaviki.horror.two.side;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.TwoInit;

/**
 * Кто пилит. Лесопилка включается в два часа ночи. Три улики: рубильник, верёвка через блок, ворота на ветру.
 * Ветер качает створку, верёвка дёргает рубильник. Снимаете верёвку - и пила всё равно заводится ещё раз, а следы есть.
 */
final class Sawmill extends Side {
	private static final int FROM = 19500, TO = 23000;

	Sawmill() {
		super("saw", Place.LESOPILKA, "night", "clues", "untie");
	}

	private BlockPos saw() {
		return mark("site_mill", "saw");
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "clues" -> {
				all.put("switch", mark("site_mill", "switch"));
				all.put("rope", local("site_mill", 0, 3, -1));
				all.put("gate", local("site_mill", -15, 2, -1));
			}
			case "untie" -> all.put("rope", local("site_mill", 0, 3, -1));
			default -> {
			}
		}
		return all;
	}

	@Override
	protected void tick(Scene s, String step) {
		boolean runs = s.clock() >= FROM && s.clock() < TO;
		if (runs && s.every(12) && !step.equals("untie")) {
			s.sound(saw(), SoundEvents.UI_STONECUTTER_TAKE_RESULT, 2.5f, .5f);
			puff(s, ParticleTypes.CRIT, saw(), 4, .3);
		}
		if (step.equals("night") && runs && s.every(20) && !s.near(saw(), 30).isEmpty()) {
			s.near(saw(), 30).forEach(p -> s.tell(p, "saw.runs"));
			s.next();
		}
		if (step.equals("untie") && s.here().getBoolean("off") && s.spent() > 0) {
			long since = s.now - s.here().getLong("offAt");
			if (since == 80) {
				s.sound(saw(), SoundEvents.UI_STONECUTTER_TAKE_RESULT, 3, .5f);
				s.tracks(local("site_mill", -16, 1, 4), saw(), Shape.BARE, 0);
				s.near(saw(), 30).forEach(p -> s.tell(p, "saw.again"));
				s.haunt(s.nearest(saw(), 30), false, "stare", "prowl");
			}
			if (since >= 140) {
				s.next();
			}
		}
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (!s.hold(player, id + spot, 30)) {
			return true;
		}
		if (step.equals("untie")) {
			if (!s.here().getBoolean("off")) {
				s.here().putBoolean("off", true);
				s.here().putLong("offAt", s.now);
				s.sound(pos, TwoInit.ROPE, 1, 1);
				s.tell(player, "saw.untied");
			}
			return true;
		}
		s.here().putBoolean("seen." + spot, true);
		s.clue(pos, "saw." + spot);
		if (s.here().getBoolean("seen.switch") && s.here().getBoolean("seen.rope") && s.here().getBoolean("seen.gate")) {
			s.ask(player, "saw", 4, player.blockPosition());
		}
		return true;
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("clues")) {
			return;
		}
		if (choice == 2) {
			s.tell(player, "saw.right");
			s.next();
		} else {
			s.tell(player, "saw.wrong");
			if (s.once("mistake")) {
				s.debt(Shift.Sign.EXPOSED);
			}
		}
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return saw();
	}

	@Override
	protected int[] count(Scene s, String step) {
		if (!step.equals("clues")) {
			return null;
		}
		int seen = 0;
		for (String name : new String[]{"switch", "rope", "gate"}) {
			seen += s.here().getBoolean("seen." + name) ? 1 : 0;
		}
		return new int[]{seen, 3};
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:mittens");
		one(s, item("minecraft:stripped_spruce_log", 32));
		one(s, item("minecraft:coal", 16));
		s.chapter.gift("saw");
		s.radio(60, "vera", "saw.end");
	}
}
