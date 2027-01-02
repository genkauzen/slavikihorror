package ru.slaviki.horror.two.side;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Scene;

/**
 * Последний сеанс в «Заре». Плёнка из бочки, проектор в будке, зал. На экране нарисованные кадры: пустой зал, потом вы в нём,
 * потом за вами кто-то. Обернуться или смотреть дальше - решает тот, кто сидит с листом.
 */
final class Cinema extends Side {
	/** Кадров всего, на последнем выбор */
	private static final int FRAMES = 3;

	Cinema() {
		super("cinema", Place.ZARYANSK, "reel", "load", "watch");
	}

	private BlockPos screen() {
		return local("city_zarya", 0, 1, -6);
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		return switch (step) {
			case "reel" -> points("reel", local("city_zarya", 8, 1, 8));
			case "load" -> points("projector", mark("city_zarya", "projector"));
			default -> points("seat", local("city_zarya", 3, 1, 0), "seat2", local("city_zarya", -3, 1, 0));
		};
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		switch (step) {
			case "reel" -> {
				if (s.hold(player, id + spot, 30)) {
					s.sound(pos, SoundEvents.ARMOR_EQUIP_CHAIN.value(), 1, .8f);
					s.tell(player, "cinema.reel");
					s.next();
				}
			}
			case "load" -> {
				if (s.hold(player, id + spot, 60)) {
					s.sound(pos, SoundEvents.LEVER_CLICK, 1, .6f);
					s.next();
				}
			}
			default -> {
				if (s.tap(player, id + spot)) {
					frame(s, player);
				}
			}
		}
		return true;
	}

	private void frame(Scene s, ServerPlayer player) {
		int at = Math.min(FRAMES - 1, s.get("frame"));
		s.sound(player, SoundEvents.LEVER_CLICK, .7f, 1.6f);
		s.ask(player, "sidecinema" + at, at == FRAMES - 1 ? 2 : 1, player.blockPosition());
	}

	@Override
	protected void tick(Scene s, String step) {
		if (step.equals("watch") && s.every(3) && !s.near(screen(), 20).isEmpty()) {
			// луч из будки
			BlockPos from = mark("city_zarya", "projector").above();
			double part = s.level.random.nextDouble();
			var at = from.getCenter().lerp(screen().above(3).getCenter(), part);
			s.level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 1, .1 + part, .1 + part, .1, 0);
		}
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("watch")) {
			return;
		}
		if (s.get("frame") < FRAMES - 1) {
			s.add("frame");
			frame(s, player);
			return;
		}
		if (choice == 0) {
			s.gust(screen(), 24);
			s.tracks(local("city_zarya", -10, 1, 5), local("city_zarya", 0, 1, 2), Shape.BARE, 0);
			s.clue(screen(), "cinema.turned");
			s.haunt(player, true, "stare", "prowl", "knock");
			s.debt(Shift.Sign.VISIT);
		} else {
			s.clue(screen(), "cinema.kept");
		}
		s.next();
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:kokoshnik");
		one(s, note("cinema"));
		one(s, item("slaviki_fest:bauble_purple", 6));
		s.chapter.gift("cinema");
	}
}
