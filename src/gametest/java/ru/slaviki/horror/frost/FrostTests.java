package ru.slaviki.horror.frost;

import java.util.UUID;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import ru.slaviki.horror.frost.Exposure.Phase;

public class FrostTests implements FabricGameTest {
	private static void check(boolean ok, String reason) {
		if (!ok) throw new AssertionError(reason);
	}

	private static void calendar() {
		for (long seed = -50; seed <= 50; seed++) {
			long first = 300, last = first;
			check(Climate.dayKind(seed, first, first) == Climate.Kind.NORMAL, "Первые сутки главы обычные");
			check(!Exposure.scheduled(seed, first, first, first), "В первый день нет смертельной ночи");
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
		long seed = 0x1234abcdL, first = 720;
		Climate.dayKind(seed, first, first + 12);
		long serverDay = Climate.lastServerDay();
		Climate.clientDayKind(seed, first, first + 3);
		check(Climate.lastClientDay() == first + 3 && Climate.lastServerDay() == serverDay, "Клиентский календарь отдельный");
		check(Climate.dayKind(seed, first, first + 2) == Climate.clientDayKind(seed, first, first + 2), "Стороны считают один календарь");
	}

	private static void climate() {
		for (long seed = -20; seed <= 20; seed++) {
			long first = 400;
			check(Climate.dayKind(seed, first, first) == Climate.Kind.NORMAL, "Первый день не обычный");
			Climate.Kind previous = Climate.Kind.NORMAL;
			int streak = 1;
			int[] counts = new int[3];
			for (long day = first + 1; day <= first + 10_000; day++) {
				Climate.Kind kind = Climate.dayKind(seed, first, day);
				check(kind.ordinal() < 3, "Автокалендарь не выбирает особый вид");
				streak = kind == previous ? streak + 1 : 1;
				check(streak <= 2, "Три одинаковых вида подряд");
				previous = kind;
				counts[kind.ordinal()]++;
			}
			check(counts[0] > 2500 && counts[0] < 3500, "Доля оттепелей");
			check(counts[1] > 4000 && counts[1] < 5000, "Доля обычных суток");
			check(counts[2] > 2000 && counts[2] < 3000, "Доля стужи");
		}
		check(Climate.need(0) == 0 && Climate.need(-5) == 0 && Climate.need(-6) == 2 && Climate.need(-12) == 2
				&& Climate.need(-13) == 4 && Climate.need(-20) == 4 && Climate.need(-21) == 6 && Climate.need(-25) == 6, "Порог тепла");
		check(Climate.sunset(-4, -25, 12000) == -4 && Climate.sunset(-4, -25, 14400) == -25, "Границы заката");
		check(Climate.dawn(-25, -4, 0) == -25 && Climate.dawn(-25, -4, 2400) == -4, "Границы рассвета");
		float dusk = Climate.sunset(-4, -25, 13200), dawn = Climate.dawn(-25, -4, 1200);
		check(dusk < -4 && dusk > -25 && dawn < -4 && dawn > -25, "Смертельная ночь остывает и оттаивает плавно");
		check(Math.abs(Climate.sunset(-4, -25, 12000) - (-4)) < 1e-4f
				&& Math.abs(Climate.sunset(-4, -25, 14400) - (-25)) < 1e-4f
				&& Math.abs(Climate.dawn(-25, -4, 0) - (-25)) < 1e-4f
				&& Math.abs(Climate.dawn(-25, -4, 2400) - (-4)) < 1e-4f, "Без скачка на границах смертельной ночи");
	}

	private static void warmth() {
		check(Warmth.points("body", "warm_suit") == 5, "Тёплый костюм");
		check(Warmth.points("body", "sheepskin") == 4, "Тулуп");
		check(Warmth.points("body", "santa_coat") == 3 && Warmth.points("body", "snow_coat") == 3 && Warmth.points("body", "old_jacket") == 3, "Куртка");
		check(Warmth.points("hat", "ushanka") == 2 && Warmth.points("hat", "old_hat") == 2 && Warmth.points("hat", "green_hat") == 1, "Головной убор");
		check(Warmth.points("legs", "felt_boots") == 2 && Warmth.points("legs", "old_boots") == 2, "Валенки");
		check(Warmth.points("hands", "mittens") == 1 && Warmth.points("hands", "santa_mittens") == 1 && Warmth.points("face", "blue_scarf") == 1, "Варежки и шарф");
		check(Warmth.points("body", "missing_item") == 0, "Неизвестная вещь не греет");
		var exposed = new Exposure();
		exposed.step(false, 3, 6, false, true);
		check(exposed.seconds == .25, "Днём в стуже холод идёт вдвое медленнее");
		exposed.step(false, 3, 6, false, false);
		check(exposed.seconds == .75, "Холод копится по доле нехватки");
		exposed.step(false, 3, 6, false, 3f);
		check(exposed.seconds == 2.25, "Множитель укрытия ускоряет холод");
		for (int i = 0; i < 180; i++) exposed.step(false, 0, 6, false, false);
		check(exposed.exposed == 180, "Медленный шаг включается через три минуты");
		exposed.step(false, 6, 6, false, false);
		check(exposed.seconds < 120, "Достаточная одежда не накапливает холод");
	}

	private static void armorItems() {
		check(Warmth.armorPoints(new ItemStack(Items.LEATHER_CHESTPLATE)) == 1
				&& Warmth.armorPoints(new ItemStack(Items.LEATHER_BOOTS)) == 1
				&& Warmth.armorPoints(new ItemStack(Items.IRON_CHESTPLATE)) == 0
				&& Warmth.armorPoints(new ItemStack(Items.DIAMOND_HELMET)) == 0, "Только кожаная броня греет");
	}

	private static void deadlyDamage() {
		var body = new Exposure();
		body.seconds = 120;
		check(!body.step(false, 0, 6, false, false), "Шкала полна, но вне смертельной ночи урона нет");
		check(!body.step(true, 0, 6, false, false), "Полная шкала ждёт три секунды");
		check(!body.step(true, 0, 6, false, false), "Нет раннего урона");
		check(body.step(true, 0, 6, false, false), "Урон только в смертельную ночь при полной шкале");
		body.seconds = 119;
		body.critical = 0;
		check(!body.step(true, 0, 6, false, false), "Неполная шкала не ранит");
		body.seconds = 120;
		check(!body.step(true, 6, 6, true, false), "В тепле нет урона");
	}

	private static void blizzardAndFood() {
		check(ThermosItem.hotMeal("baked_potato") && ThermosItem.hotMeal("mushroom_stew")
				&& ThermosItem.hotMeal("beetroot_soup") && ThermosItem.hotMeal("cooked_beef")
				&& ThermosItem.hotMeal("deer_roast") && !ThermosItem.hotMeal("bread"), "Горячая еда");
		UUID id = new UUID(0, 9);
		Frosts data = new Frosts();
		for (int i = 0; i < 60; i++) data.advance(id, false, 0, 6, false, false);
		check(data.seconds(id) == 60, "Холод накопился до 60");
		data.relieve(id, .5f);
		check(Math.abs(data.seconds(id) - 30) < .01f, "Глоток термоса снимает половину холода");
		data.relieve(id, 1f / 3);
		check(Math.abs(data.seconds(id) - 20) < .01f, "Горячая еда снимает треть холода");
		for (long seed = -100; seed <= 100; seed++) {
			long interval = Frosts.blizzardInterval(seed, seed * 20), duration = Frosts.blizzardDuration(seed, seed * 20);
			check(interval >= 3 * 24000L && interval <= 5 * 24000L, "Интервал метели 3-5 суток");
			check(duration >= 4 * 60 * 20L && duration <= 6 * 60 * 20L, "Длительность метели 4-6 минут");
		}
		check(!ru.slaviki.horror.night.Storm.snowSpot(0, 0, true, true, false, 1), "Снег не ложится на базу");
		check(!ru.slaviki.horror.night.Storm.snowSpot(-256, -16, true, true, false, 1), "Угол базы защищён");
		check(!ru.slaviki.horror.night.Storm.snowSpot(191, 335, true, true, false, 1), "Дальний угол базы защищён");
		check(ru.slaviki.horror.night.Storm.snowSpot(192, 0, true, true, false, 4), "Дорога получает пятый слой");
		check(!ru.slaviki.horror.night.Storm.snowSpot(192, 0, true, true, false, 5), "Слои ограничены пятью");
		check(!ru.slaviki.horror.night.Storm.snowSpot(192, 0, false, true, false, 1), "Снег только на дороге");
		check(!ru.slaviki.horror.night.Storm.snowSpot(192, 0, true, false, false, 1), "Снег не падает под крышей");
		check(!ru.slaviki.horror.night.Storm.snowSpot(192, 0, true, true, true, 1), "Сюжетный блок не засыпает");
	}

	private static void thermosSips(ItemStack thermos) {
		check(ThermosItem.sips(thermos) == 0, "Новый термос пуст");
		ThermosItem.sips(thermos, 4);
		thermos = thermos.copy();
		for (int i = 0; i < 4; i++) check(ThermosItem.sip(thermos), "Глоток " + i);
		check(!ThermosItem.sip(thermos) && ThermosItem.sips(thermos) == 0, "Четыре глотка исчерпываются");
	}

	private static void thermosItem() {
		thermosSips(new ItemStack(FrostInit.THERMOS));
	}

	private static void persistence(net.minecraft.core.HolderLookup.Provider registries) {
		UUID a = new UUID(0, 1), b = new UUID(0, 2);
		Frosts data = new Frosts();
		for (int i = 0; i < 120; i++) check(!data.advance(a, true, 0, 6, false, false), "Ранний урон");
		for (int i = 0; i < 120; i++) check(!data.advance(b, true, 6, 6, false, false), "Тёплая одежда");
		data = Frosts.load(data.save(new CompoundTag(), registries), registries);
		check(!data.advance(a, true, 0, 6, false, false), "Счётчик полной шкалы сохраняется");
		check(data.advance(a, true, 0, 6, false, false), "Урон начинается на третьей секунде полной шкалы");
		check(!data.advance(a, false, 0, 6, false, false), "Вне смертельной ночи урона нет");
		check(data.seconds(a) == 120 && data.seconds(b) == 0, "Состояния игроков не смешиваются");
		// старый сейв без новых полей не должен форсить погоду или сразу включать метель
		CompoundTag legacy = new CompoundTag();
		legacy.putLong("First", 10);
		legacy.putLong("Order", Long.MIN_VALUE);
		legacy.putLong("Day", 12);
		Frosts old = Frosts.load(legacy, registries);
		CompoundTag resaved = old.save(new CompoundTag(), registries);
		check(resaved.getInt("ForcedKind") == -1 && resaved.getLong("ForcedDay") == Long.MIN_VALUE
				&& resaved.getLong("BlizzardNext") == Long.MIN_VALUE && resaved.getLong("BlizzardUntil") == Long.MIN_VALUE,
				"Старый сейв загружается без ложных значений");
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void chapterCalendar(GameTestHelper test) {
		calendar();
		climate();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void warmthAndDamage(GameTestHelper test) {
		warmth();
		armorItems();
		deadlyDamage();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void thermosAndSnow(GameTestHelper test) {
		blizzardAndFood();
		thermosItem();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void savedExposure(GameTestHelper test) {
		persistence(test.getLevel().registryAccess());
		test.succeed();
	}

	public static void main(String[] args) {
		calendar();
		climate();
		warmth();
		deadlyDamage();
		blizzardAndFood();
		persistence(null);
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		armorItems();
		thermosSips(new ItemStack(Items.GLASS_BOTTLE));
		System.out.println("Мороз: все проверки пройдены (календарь, плавность, тепло, броня, термос, еда, метель, сейв)");
	}
}
