package ru.slaviki.horror.two.side;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.track.Tracks;
import ru.slaviki.horror.two.Scene;

/**
 * Пропавший водитель. Сапоги уходят от дороги, рядом появляются босые лапы, след раздваивается.
 * Настоящий идёт коротким человеческим шагом и вязнет; второй шагает длинно и ровно - это не человек.
 */
final class Driver extends Side {
	private static final int RELAY = 20 * 60 * 2;

	Driver() {
		super("driver", Place.AUTOBASE, "find", "fork", "follow");
	}

	private static BlockPos point(Scene s, String key, int dx, int dz) {
		return floor(s, key, Place.AUTOBASE.x + dx, Place.AUTOBASE.z + dz);
	}

	private static BlockPos from(Scene s) {
		return point(s, "from", 90, 45);
	}

	private static BlockPos fork(Scene s) {
		return point(s, "fork", 120, 50);
	}

	/** Где кончается ветка: настоящая - та, что выбрана в этом мире */
	private static BlockPos branch(Scene s, int side) {
		return point(s, "branch" + side, 150, side == 0 ? 25 : 80);
	}

	private static int real(Scene s) {
		var data = s.data();
		if (!data.contains("real")) {
			data.putInt("real", s.level.random.nextInt(2));
		}
		return data.getInt("real");
	}

	private static BlockPos mid(Scene s, int side) {
		BlockPos a = fork(s), b = branch(s, side);
		return floor(s, "mid" + side, (a.getX() + b.getX()) / 2, (a.getZ() + b.getZ()) / 2);
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		return switch (step) {
			case "find" -> points("boots", from(s));
			case "fork" -> points("trail0", mid(s, 0), "trail1", mid(s, 1));
			default -> points("cache", branch(s, real(s)));
		};
	}

	private void draw(Scene s, String step) {
		Tracks tracks = Tracks.of(s.level);
		BlockPos from = from(s), fork = fork(s);
		if (step.equals("find") || step.equals("fork")) {
			lay(s, tracks, from, fork, Tracks.Shape.BOOT, Tracks.HUMAN);
		}
		if (!step.equals("find")) {
			for (int side = 0; side < 2; side++) {
				boolean real = side == real(s);
				lay(s, tracks, fork, branch(s, side), Tracks.Shape.BOOT, real ? Tracks.HUMAN : Tracks.MASKED);
				if (!real) {
					lay(s, tracks, fork.offset(0, 0, 2), branch(s, side).offset(0, 0, 2), Tracks.Shape.BARE, Tracks.HIS);
				}
			}
		}
	}

	private static void lay(Scene s, Tracks tracks, BlockPos a, BlockPos b, Tracks.Shape shape, double stride) {
		if (ru.slaviki.horror.park.Atlas.live(s.level, a) && ru.slaviki.horror.park.Atlas.live(s.level, b)) {
			tracks.lay(s.level, a.getBottomCenter(), b.getBottomCenter(), shape, stride);
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		if (s.every(40) && !s.near(from(s), 100).isEmpty() && s.now - s.here().getLong("drawn") >= RELAY) {
			s.here().putLong("drawn", s.now);
			draw(s, step);
		}
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (!s.hold(player, id + spot, 30)) {
			return true;
		}
		switch (step) {
			case "find" -> {
				s.clue(pos, "driver.boots");
				s.next();
			}
			case "fork" -> {
				int side = spot.charAt(5) - '0';
				s.clue(pos, side == real(s) ? "driver.deep" : "driver.long");
				s.ask(player, "driver", 2, player.blockPosition());
				s.here().putInt("asked", side);
			}
			default -> {
				s.sound(pos, SoundEvents.CHEST_OPEN, 1, .7f);
				s.give(player, note("driver"));
				s.give(player, item("slaviki_wear:epaulette", 1));
				s.next();
			}
		}
		return true;
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("fork")) {
			return;
		}
		// 0 - идти по следу, который только что смотрели; 1 - по другому
		int picked = choice == 0 ? s.get("asked") : 1 - s.get("asked");
		if (picked == real(s)) {
			s.tell(player, "driver.right");
			s.next();
		} else {
			s.clue(player.blockPosition(), "driver.wrong");
			s.sound(player, SoundEvents.SNOW_STEP, 2, .4f);
			s.tracks(branch(s, picked), player.blockPosition(), Tracks.Shape.BARE, 0);
			if (s.once("debt")) {
				s.debt(Shift.Sign.AMBUSH);
				s.haunt(player, false, "stare", "prowl");
			}
		}
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:backpack");
		one(s, item("minecraft:bread", 12));
		s.radio(60, "semyon", "driver.end");
	}
}
