package ru.slaviki.horror.two.side;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.frost.News;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.TwoInit;

/**
 * Зонд. На «Вершине» наполнить шар и пустить, когда флюгер смотрит от скалы (на юг). Пустишь на скалу - порвётся, надо заново.
 * Через минуту прибор пишет прогноз на три дня в сводку, а в ответ зонд присылает ещё и стук.
 */
final class Zond extends Side {
	/** Сколько тиков ветер держит одно направление; 0 - север, по часовой */
	private static final int TURN = 300, WAIT = 20 * 40;

	Zond() {
		super("zond", Place.VERSHINA, "fill", "wind", "read");
	}

	private static int wind(Scene s) {
		return (int) (s.now / TURN % 8);
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		BlockPos balloon = mark("site_peak", "balloon");
		return switch (step) {
			case "fill" -> points("balloon", balloon);
			case "wind" -> points("balloon", balloon, "vane", mark("site_peak", "vane"));
			default -> points("barograph", mark("site_peak", "barograph"));
		};
	}

	@Override
	protected void tick(Scene s, String step) {
		BlockPos balloon = mark("site_peak", "balloon");
		if (!step.equals("read") && s.every(10)) {
			puff(s, ParticleTypes.CLOUD, balloon.above(), Math.min(12, 2 + s.get("filled") * 4), .3);
		}
		if (step.equals("read") && s.data().getLong("ready") > 0 && s.now >= s.data().getLong("ready") && s.once("knock")) {
			s.sound(mark("site_peak", "barograph"), TwoInit.METAL_KNOCK, 1, 1.4f);
			s.near(balloon, 30).forEach(p -> s.tell(p, "zond.ready"));
		}
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		switch (spot) {
			case "vane" -> {
				if (s.tap(player, id + spot)) {
					player.displayClientMessage(Component.translatable("two.see.zond.wind", Component.translatable("two.side." + wind(s))), true);
					s.sound(pos, SoundEvents.CHAIN_STEP, 1, 1.2f);
				}
			}
			case "balloon" -> {
				if (step.equals("fill")) {
					if (s.hold(player, id + spot, 30)) {
						s.sound(pos, TwoInit.STEAM, .7f, 1.4f);
						if (s.add("filled") >= 3) {
							s.next();
						}
					}
				} else if (s.hold(player, id + "go", 20)) {
					release(s, player, pos);
				}
			}
			case "barograph" -> {
				if (s.now < s.data().getLong("ready")) {
					s.tap(player, id + spot);
					s.tell(player, "zond.wait");
				} else if (s.hold(player, id + spot, 40)) {
					News.topic("two.news.zond");
					s.give(player, note("zond"));
					s.sound(pos, SoundEvents.BOOK_PAGE_TURN, 1, .8f);
					s.radio(30, "peak", "zond.forecast");
					s.radio(140, "peak", "zond.knock");
					s.next();
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private void release(Scene s, ServerPlayer player, BlockPos pos) {
		int wind = wind(s);
		if (wind >= 3 && wind <= 5) {
			puff(s, ParticleTypes.END_ROD, pos.above(4), 30, 1.5);
			s.sound(pos, SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.5f, .6f);
			s.tell(player, "zond.gone");
			s.data().putLong("ready", s.now + WAIT);
			s.next();
		} else {
			s.sound(pos, SoundEvents.ITEM_BREAK, 1.5f, .5f);
			s.tell(player, "zond.torn");
			s.here().putInt("filled", 0);
			s.go("fill");
		}
	}

	@Override
	protected int[] count(Scene s, String step) {
		return step.equals("fill") ? new int[]{s.get("filled"), 3} : null;
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:ushanka");
		s.chapter.gift("zond");
	}
}
