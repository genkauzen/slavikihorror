package ru.slaviki.horror.story;

import java.util.Locale;
import java.util.function.Predicate;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatType;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import ru.slaviki.horror.night.Night;

/** Одно поручение на день. Сначала дела смены ({@link Duty}), между ними обычные хлопоты: большинство считается по обычной статистике игры, поэтому следить за блоками не надо. */
public enum Errand {
	/** Пропавший лыжник: вешки в снегу, на развилке одна лыжня чужая */
	SKIER(1),
	/** Три костра до темноты */
	FIRES(1, 3, true),
	/** Ночная перекличка по рации */
	ROLL_CALL(1),
	/** Вечером рвётся провод вдоль тропы: один остаётся у щитка, другой идёт считать столбики */
	LINE(1),
	/** Посмотреть, что ночью сняла фотоловушка */
	PHOTO(1),
	/** Свежий холм, на табличке имя одного из вас. Раскопать или обойти */
	GRAVE(2),
	/** В лесу накрыт стол на одного больше, чем вас */
	SUPPER(1),
	/** Снеговики у дома: все смотрят в лес, один на вас */
	SNOWMEN(1),
	/** Книга жильцов на пне. Вычеркнуть можно одного */
	BOOK(2),
	/** Вечером в лесу играет музыка, и перед ней стоит пустой стул */
	MUSIC(1),
	/** просто подняться в кабину */
	CHECK_TOWER(1, 1),
	FIREWOOD(1, 16),
	MARKER(1, 1, stat -> used(stat, item -> item.builtInRegistryHolder().is(TagKey.create(Registries.ITEM, id("markers"))))),
	FIND_NOTE(1, 1),
	LIGHT_LAMPS(1, 3, stat -> used(stat, item -> item == Items.LANTERN || item == Items.TORCH || item == Items.FLINT_AND_STEEL || item == Items.CAMPFIRE
			|| item == StoryInit.CAGE_LAMP.asItem() || item == StoryInit.DESK_LAMP.asItem() || item == StoryInit.GARLAND.asItem()
			|| item.builtInRegistryHolder().is(ItemTags.CANDLES))),
	REFUEL(1, 1),
	WRITE_LINE(2, 1),
	BREAD(1, 3, stat -> is(stat, Stats.ITEM_CRAFTED, item -> item == Items.BREAD)),
	HOT_MEAL(1, 4, stat -> is(stat, Stats.ITEM_CRAFTED, item -> item == Items.COOKED_BEEF || item == Items.COOKED_PORKCHOP || item == Items.COOKED_CHICKEN
			|| item == Items.COOKED_MUTTON || item == Items.COOKED_RABBIT || item == Items.COOKED_COD || item == Items.COOKED_SALMON || item == Items.BAKED_POTATO)),
	FISH(1, 2, stat -> stat.equals(Stats.CUSTOM.get(Stats.FISH_CAUGHT))),
	COAL(1, 8, stat -> is(stat, Stats.BLOCK_MINED, block -> block.builtInRegistryHolder().is(BlockTags.COAL_ORES))),
	IRON(1, 5, stat -> is(stat, Stats.BLOCK_MINED, block -> block.builtInRegistryHolder().is(BlockTags.IRON_ORES))),
	PATCH_WALLS(1, 12, stat -> used(stat, item -> item.builtInRegistryHolder().is(ItemTags.PLANKS))),
	CLOSE_SHUTTERS(1, 2),
	WATER(1, 1, stat -> used(stat, item -> item == Items.BUCKET)),
	RING_BELL(2, 1, stat -> stat.equals(Stats.CUSTOM.get(Stats.BELL_RING))),
	TWO_TOWERS(2, 2);

	/** С какого акта может выпасть */
	public final int act;
	public final int goal;
	/** Настоящее дело с местом в мире, а не хлопоты по хозяйству */
	public final boolean duty;
	private final Predicate<Stat<?>> stat;

	Errand(int act) {
		this(act, 1, true);
	}

	Errand(int act, int goal, boolean duty) {
		this.act = act;
		this.goal = goal;
		this.duty = duty;
		stat = done -> false;
	}

	Errand(int act, int goal) {
		this(act, goal, stat -> false);
	}

	Errand(int act, int goal, Predicate<Stat<?>> stat) {
		this.act = act;
		this.goal = goal;
		this.stat = stat;
		duty = false;
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(StoryInit.ID, path);
	}

	@SuppressWarnings("unchecked")
	private static <T> boolean is(Stat<?> stat, StatType<T> type, Predicate<T> value) {
		return stat.getType() == type && value.test((T) stat.getValue());
	}

	private static boolean used(Stat<?> stat, Predicate<Item> item) {
		return is(stat, Stats.ITEM_USED, item);
	}

	/** Засчитать ли это действие */
	boolean counts(ServerLevel level, Stat<?> done) {
		return stat.test(done) && (this != LIGHT_LAMPS || dusk(level));
	}

	/** Вечер и ночь: лампы зажигают и ставни закрывают к темноте */
	static boolean dusk(ServerLevel level) {
		return Night.daylight(level.getDayTime()) < .9f && Math.floorMod(level.getDayTime(), 24000L) > 10000;
	}

	/** Можно ли дать его сегодня */
	boolean fits(ServerLevel level, Story story, Towers towers) {
		return act <= story.act() && switch (this) {
			case ROLL_CALL -> level.players().stream().anyMatch(Duty::onAir);
			case LINE -> towers.all().stream().anyMatch(tower -> tower.alive() && Duty.span(level, tower).size() >= 4);
			case PHOTO -> !ru.slaviki.horror.story.trail.TrapBlock.known(level).isEmpty();
			case CHECK_TOWER, FIREWOOD -> !towers.all().isEmpty();
			case TWO_TOWERS -> towers.all().size() > 1;
			case REFUEL, WRITE_LINE, RING_BELL -> towers.living() > 0;
			case FIND_NOTE -> story.notesLeft();
			default -> true;
		};
	}
}
