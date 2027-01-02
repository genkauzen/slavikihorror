package ru.slaviki.horror.frost;

import java.util.UUID;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import ru.slaviki.horror.frost.Exposure.Phase;

public class FrostTests implements FabricGameTest {
	private static void check(boolean ok, String reason) {
		if (!ok) throw new AssertionError(reason);
	}

	private static void calendar() {
		for (long seed = -50; seed <= 50; seed++) {
			long first = 300, last = first;
			check(!Exposure.scheduled(seed, first, first, first), "Первый день главы");
			check(Exposure.scheduled(seed, first, first + 1, first + 1), "Заказ на завтра");
			check(!Exposure.scheduled(seed, first, first + 1, Long.MIN_VALUE), "Отмена заказа");
			for (long day = first; day < first + 500; day++) {
				if (!Exposure.scheduled(seed, first, day, Long.MIN_VALUE)) continue;
				check(day > first && (last == first || day - last >= 4 && day - last <= 6), "Интервал между ночами");
				last = day;
			}
			check(last > first + 493, "Расписание не должно обрываться");
		}
		for (int t = 0; t < 24000; t++) {
			check(Exposure.phase(false, t) == Phase.CLEAR, "Обычная ночь");
			Phase phase = Exposure.phase(true, t);
			check(phase == (t < 6000 ? Phase.CLEAR : t < 12000 ? Phase.WARNING : t < 13000 ? Phase.DUSK
					: t < 23000 ? Phase.PEAK : Phase.DAWN), "Граница фазы " + t);
		}
	}

	private static void damage() {
		for (Phase phase : Phase.values()) {
			var body = new Exposure();
			body.seconds = 120;
			check(body.step(phase, 0, 1) == (phase == Phase.PEAK), "Урон вне пика");
			for (int second = 0; second < 15; second++) check(!body.step(phase, 1, 1), "Урон в тепле");
			check(body.seconds == 0, "Не отогрелся за 15 с");
		}
		for (int factor : new int[]{1, 2}) {
			var body = new Exposure();
			for (int i = 1; i < 120 * factor + 12; i++) {
				boolean hit = body.step(Phase.PEAK, 0, factor);
				check(hit == (i >= 120 * factor && i % 3 == 0), "Урон на секунде " + i);
				check((body.seconds >= 60) == (i >= 60 * factor), "Срок замедления");
			}
		}
	}

	private static void separate() {
		var a = new Exposure();
		var b = new Exposure();
		for (int i = 1; i <= 120; i++) {
			check(a.step(Phase.PEAK, 0, 1) == (i == 120), "Снаружи");
			check(!b.step(Phase.PEAK, i > 90 ? 1 : 0, 1), "У костра");
		}
		check(a.seconds == 120 && b.seconds == 0, "Общий холод на двоих");
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void schedule(GameTestHelper test) {
		calendar();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void peak(GameTestHelper test) {
		damage();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void players(GameTestHelper test) {
		separate();
		UUID a = new UUID(0, 1), b = new UUID(0, 2);
		Frosts data = new Frosts();
		for (int i = 0; i < 119; i++) {
			check(!data.advance(a, Phase.PEAK, 0, 1), "Ранний урон");
			check(!data.advance(b, Phase.PEAK, 0, 2), "Костюм");
		}
		var registries = test.getLevel().registryAccess();
		data = Frosts.load(data.save(new CompoundTag(), registries), registries);
		check(data.advance(a, Phase.PEAK, 0, 1), "Выход сбросил холод");
		check(!data.advance(b, Phase.PEAK, 1, 2), "Урон в кабине");
		check(data.seconds(a) == 120 && data.seconds(b) == 51.5f, "Состояния смешались");
		test.succeed();
	}

	public static void main(String[] args) {
		calendar();
		damage();
		separate();
		System.out.println("Мороз: 3 проверки пройдены");
	}
}
