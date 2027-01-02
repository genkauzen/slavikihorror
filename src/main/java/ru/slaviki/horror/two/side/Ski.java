package ru.slaviki.horror.two.side;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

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
 * Лыжня «Снежинки»: спуск по вешкам на время. Первый заезд пишет тень, второй - гонка с ней.
 * Ночью тень уже не ваша: это он, быстрее и с босыми следами.
 */
final class Ski extends Side {
	/** Старт, вешки, финиш в координатах чертежа подъёмника */
	private static final int[][] GATES = {{-4, 13, -16}, {-6, 8, -6}, {-2, 5, 4}, {-6, 2, 12}, {-4, 1, 19}};
	private static final int LIMIT = 20 * 60, COUNTDOWN = 60;

	Ski() {
		super("ski", Place.SNEZHINKA, "first", "ghost");
	}

	private BlockPos gate(int i) {
		return local("site_lift", GATES[i][0], GATES[i][1], GATES[i][2]);
	}

	/** Все вешки видны сразу: мерцают */
	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		for (int i = 0; i < GATES.length; i++) {
			all.put("gate" + i, gate(i));
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		return false;
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return gate(s.here().getBoolean("go") ? s.get("next") : 0);
	}

	@Override
	protected void tick(Scene s, String step) {
		if (!s.here().hasUUID("runner")) {
			if (s.every(5)) {
				ServerPlayer at = s.nearest(gate(0), 2);
				if (at != null) {
					UUID who = at.getUUID();
					s.here().putUUID("runner", who);
					s.here().putLong("start", s.now + COUNTDOWN);
					s.here().putInt("next", 1);
					s.sound(gate(0), TwoInit.CHIME, 1, .8f);
					s.tell(at, "ski.ready");
				}
			}
			return;
		}
		UUID who = s.here().getUUID("runner");
		ServerPlayer runner = s.crew.stream().filter(p -> p.getUUID().equals(who)).findFirst().orElse(null);
		long run = s.now - s.here().getLong("start");
		if (runner == null || run > LIMIT) {
			abort(s, runner);
			return;
		}
		if (run < 0) {
			if (Scene.flat(runner, gate(0)) > 3) {
				s.tell(runner, "ski.early");
				abort(s, null);
			} else if (run % 20 == 0) {
				s.sound(runner, SoundEvents.NOTE_BLOCK_HAT.value(), 1, 1);
			}
			return;
		}
		if (run == 0) {
			s.here().putBoolean("go", true);
			s.sound(gate(0), SoundEvents.NOTE_BLOCK_BELL.value(), 2, 1.2f);
			s.tell(runner, "ski.go");
			if (step.equals("ghost") && s.dark()) {
				s.tracks(gate(0), gate(4), Shape.BARE, 2);
				s.haunt(runner, false, "stare", "prowl");
			}
		}
		if (step.equals("ghost") && s.every(2)) {
			ghost(s, run);
		}
		int next = s.get("next");
		if (next < GATES.length && Scene.flat(runner, gate(next)) < 3) {
			s.here().putInt("next", next + 1);
			s.sound(runner, SoundEvents.EXPERIENCE_ORB_PICKUP, .6f, 1 + next * .15f);
			if (next + 1 == GATES.length) {
				finish(s, step, runner, run);
			}
		}
	}

	/** Сколько тиков отведено тени: днём чуть медленнее вас, ночью быстрее */
	private static long shadow(Scene s) {
		return Math.max(20, s.data().getLong("best") * (s.dark() ? 92 : 105) / 100);
	}

	private void ghost(Scene s, long run) {
		double way = Math.min(1, run / (double) shadow(s)) * (GATES.length - 1);
		int leg = Math.min(GATES.length - 2, (int) way);
		var a = gate(leg).getBottomCenter();
		var at = a.add(gate(leg + 1).getBottomCenter().subtract(a).scale(way - leg));
		s.level.sendParticles(s.dark() ? ParticleTypes.SMOKE : ParticleTypes.SNOWFLAKE, at.x, at.y + 1, at.z, 5, .15, .5, .15, 0);
	}

	private void finish(Scene s, String step, ServerPlayer runner, long run) {
		String seconds = run / 20 + "," + run % 20 / 2;
		if (step.equals("first")) {
			s.data().putLong("best", Math.max(1, run));
			s.clue(gate(4), "ski.first", seconds);
			s.next();
		} else if (run < shadow(s)) {
			s.clue(gate(4), s.dark() ? "ski.beat.night" : "ski.beat", seconds);
			s.next();
		} else {
			s.tell(runner, "ski.lost", seconds);
			if (s.dark()) {
				s.debt(Shift.Sign.HUNT);
			}
			abort(s, null);
		}
	}

	private static void abort(Scene s, ServerPlayer runner) {
		if (runner != null) {
			s.tell(runner, "ski.slow");
		}
		s.here().remove("runner");
		s.here().remove("go");
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:ski_mask");
		all(s, "slaviki_wear:snow_coat");
		s.radio(60, "vera", "ski.end");
	}
}
