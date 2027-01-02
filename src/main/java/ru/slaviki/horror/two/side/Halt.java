package ru.slaviki.horror.two.side;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.TwoInit;

/**
 * Полустанок. Ночь в купе поезда на станции. Трижды под дверью проводник: «билеты!».
 * Первый раз - сунуть билет. Второй - назвать вагон с билета. Третий - сказать, сколько вас: он всегда предлагает на одного больше.
 */
final class Halt extends Side {
	private static final int CHECKS = 3, BETWEEN = 20 * 45, SEAT = 6;

	Halt() {
		super("halt", Place.STANCIYA, "board", "night", "morning");
	}

	private BlockPos coupe() {
		return mark("site_train", "coupe1");
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		return step.equals("night") ? Map.of() : points("coupe", coupe());
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (!s.hold(player, id + spot, 40)) {
			return true;
		}
		if (step.equals("board")) {
			s.give(player, note("halt"));
			s.sound(pos, SoundEvents.WOOL_PLACE, 1, .8f);
			s.tell(player, s.dark() ? "halt.settled" : "halt.wait");
			s.next();
		} else {
			s.sound(pos, TwoInit.GLASSES, 1, 1);
			s.give(player, note("halt.punched"));
			s.next();
		}
		return true;
	}

	@Override
	protected void tick(Scene s, String step) {
		if (!step.equals("night") || !s.every(20) || !s.dark() || s.near(coupe(), SEAT).isEmpty()) {
			return;
		}
		s.hush(100);
		if (!s.here().contains("next")) {
			s.here().putInt("next", 30);     // дать устроиться
		}
		if (s.get("stay") < s.get("next")) {
			s.add("stay");
			return;
		}
		ServerPlayer one = s.nearest(coupe(), SEAT);
		int check = s.get("passed");
		s.sound(coupe(), StoryInit.KNOCK, 1.5f + .3f * s.get("angry"), .7f);
		s.radio(10, one, "stranger", "halt.call" + check);
		s.ask(one, "sidehalt" + check, check == 2 ? 5 : 3, one.blockPosition());
		// не ответили - придёт ещё раз
		s.here().putInt("stay", 0);
		s.here().putInt("next", 30);
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("night")) {
			return;
		}
		int check = s.get("passed");
		boolean right = switch (check) {
			case 0 -> choice == 0;
			case 1 -> choice == 1;          // вагон 7
			default -> choice + 1 == s.near(coupe(), SEAT).size();
		};
		if (!right) {
			s.here().putInt("angry", s.get("angry") + 1);
			s.here().putInt("next", 15);
			s.sound(coupe(), TwoInit.HANDLE, 2, .6f);
			s.tell(player, "halt.wrong");
			if (s.once("debt")) {
				s.debt(Shift.Sign.VISIT);
			}
			return;
		}
		s.sound(coupe(), SoundEvents.BOOK_PAGE_TURN, 1, .6f);
		s.tell(player, "halt.gone");
		s.here().putInt("next", BETWEEN / 20);
		if (s.add("passed") >= CHECKS) {
			s.next();
		}
	}

	@Override
	protected int[] count(Scene s, String step) {
		return step.equals("night") ? new int[]{s.get("passed"), CHECKS} : null;
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return coupe();
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:sheepskin");
		one(s, item("minecraft:honey_bottle", 6));
		s.radio(60, "tikhon", "halt.end");
	}
}
