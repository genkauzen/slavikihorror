package ru.slaviki.horror.park.build;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.Property;
import ru.slaviki.horror.story.build.Parts;

/**
 * Единственный мост к блокам сторонних и соседних модов (Handcrafted 4.0.3, slaviki_hide, slaviki_home) по строковому id.
 * Ссылок на классы модов нет; если блока нет в реестре, возвращается прежняя мебель. Результаты кэшируются.
 */
public final class ModBlocks {
	private static final Map<String, Optional<BlockState>> CACHE = new ConcurrentHashMap<>();
	private static final Map<String, Boolean> PRESENT = new ConcurrentHashMap<>();

	/** Подменяется в автотестах, чтобы проверить генерацию с модом и без него */
	static Function<String, Block> lookup = ModBlocks::fromRegistry;

	private ModBlocks() {
	}

	private static Block fromRegistry(String id) {
		ResourceLocation key = ResourceLocation.tryParse(id);
		if (key == null || !BuiltInRegistries.BLOCK.containsKey(key)) {
			return null;
		}
		Block block = BuiltInRegistries.BLOCK.get(key);
		return block == Blocks.AIR ? null : block;
	}

	public static void clearCache() {
		CACHE.clear();
		PRESENT.clear();
	}

	public static boolean has(String id) {
		return PRESENT.computeIfAbsent(id, k -> lookup.apply(k) != null);
	}

	/**
	 * Единственная функция-мост: берёт блок по id из реестра и применяет свойства вида {@code facing=north,shape=left}.
	 * Если мода или свойства нет, возвращает {@code fallback}.
	 */
	public static BlockState get(String id, String props, BlockState fallback) {
		String key = props == null || props.isEmpty() ? id : id + "[" + props + "]";
		return CACHE.computeIfAbsent(key, k -> resolve(id, props)).orElse(fallback);
	}

	public static BlockState get(String id, BlockState fallback) {
		return get(id, "", fallback);
	}

	private static Optional<BlockState> resolve(String id, String props) {
		Block block = lookup.apply(id);
		if (block == null || block == Blocks.AIR) {
			return Optional.empty();
		}
		BlockState state = block.defaultBlockState();
		if (props != null && !props.isEmpty()) {
			for (String pair : props.split(",")) {
				int eq = pair.indexOf('=');
				if (eq <= 0) {
					return Optional.empty();
				}
				String name = pair.substring(0, eq).trim();
				String value = pair.substring(eq + 1).trim();
				Property<?> prop = block.getStateDefinition().getProperty(name);
				if (prop == null) {
					return Optional.empty();
				}
				BlockState next = apply(state, prop, value);
				if (next == null) {
					return Optional.empty();
				}
				state = next;
			}
		}
		return Optional.of(state);
	}

	private static <T extends Comparable<T>> BlockState apply(BlockState state, Property<T> prop, String value) {
		return prop.getValue(value).map(v -> state.setValue(prop, v)).orElse(null);
	}

	/**
	 * Часть ряда блоков Handcrafted (couch, dining_bench, bench, drawer, shelf) вдоль {@code facing.getClockWise()}.
	 * Проверено по моделям и getShape в handcrafted 4.0.3: начало ряда (i=0) имеет край с CCW и стыкуется к CW -> shape=right;
	 * конец ряда (i=len-1) стыкуется к CCW -> shape=left.
	 */
	public static String rowShape(int i, int len) {
		if (len <= 1) {
			return "single";
		}
		if (i == 0) {
			return "right";
		}
		if (i == len - 1) {
			return "left";
		}
		return "middle";
	}

	// ---------- мебель Handcrafted 4.0.3 с откатом на ванильную ----------

	public static BlockState chair(String wood, Direction out, String color, Block fallbackStairs) {
		return get("handcrafted:" + wood + "_chair",
				"facing=" + out.getName() + ",color=" + color + ",waterlogged=false",
				Parts.stair(fallbackStairs, out.getOpposite()));
	}

	/** Стол Handcrafted: TableBlock не переопределяет rotate(), поэтому shape=single корректен при любом повороте постройки */
	public static BlockState table(String wood, String color, Block fallbackSlab) {
		return get("handcrafted:" + wood + "_table",
				"color=" + color + ",shape=single,waterlogged=false",
				Parts.slab(fallbackSlab, true));
	}

	public static BlockState desk(String wood, Direction out, String color, BlockState fallback) {
		return get("handcrafted:" + wood + "_desk",
				"facing=" + out.getName() + ",color=" + color + ",waterlogged=false",
				fallback);
	}

	public static BlockState nightstand(String wood, Direction out, String color, BlockState fallback) {
		return get("handcrafted:" + wood + "_nightstand",
				"facing=" + out.getName() + ",color=" + color + ",waterlogged=false",
				fallback);
	}

	public static BlockState sideTable(String wood, Direction out, String color, Block fallbackSlab) {
		return get("handcrafted:" + wood + "_side_table",
				"facing=" + out.getName() + ",color=" + color + ",waterlogged=false",
				Parts.slab(fallbackSlab, true));
	}

	public static BlockState couch(String wood, Direction out, String color, int i, int len, Block fallbackStairs) {
		return get("handcrafted:" + wood + "_couch",
				"facing=" + out.getName() + ",color=" + color + ",shape=" + rowShape(i, len) + ",waterlogged=false",
				Parts.stair(fallbackStairs, out.getOpposite()));
	}

	public static BlockState diningBench(String wood, Direction out, int i, int len, Block fallbackStairs) {
		return get("handcrafted:" + wood + "_dining_bench",
				"facing=" + out.getName() + ",shape=" + rowShape(i, len) + ",waterlogged=false",
				Parts.stair(fallbackStairs, out.getOpposite()));
	}

	public static BlockState bench(Direction out, int i, int len, Block fallbackStairs) {
		return get("handcrafted:bench",
				"facing=" + out.getName() + ",shape=" + rowShape(i, len) + ",waterlogged=false",
				Parts.stair(fallbackStairs, out.getOpposite()));
	}

	public static BlockState drawer(String wood, Direction out, int i, int len, int type, BlockState fallback) {
		return get("handcrafted:" + wood + "_drawer",
				"facing=" + out.getName() + ",shape=" + rowShape(i, len) + ",type=" + type,
				fallback);
	}

	public static BlockState shelf(String wood, Direction out, int i, int len, int type, BlockState fallback) {
		return get("handcrafted:" + wood + "_shelf",
				"facing=" + out.getName() + ",shape=" + rowShape(i, len) + ",type=" + type,
				fallback);
	}

	public static BlockState counter(String wood, Direction out, String top, int type, BlockState fallback) {
		return get("handcrafted:" + wood + "_counter",
				"facing=" + out.getName() + ",counter=" + top + ",type=" + type,
				fallback);
	}

	public static BlockState cupboard(String wood, Direction out, int type, BlockState fallback) {
		return get("handcrafted:" + wood + "_cupboard",
				"facing=" + out.getName() + ",type=" + type,
				fallback);
	}

	/** Кровать Handcrafted: facing указывает от ног к изголовью (как у ванильной BedBlock) */
	public static BlockState fancyBed(String wood, Direction toHead, String color, boolean head, Block fallbackBed) {
		return get("handcrafted:" + wood + "_fancy_bed",
				"facing=" + toHead.getName() + ",color=" + color + ",part=" + (head ? "head" : "foot") + ",shape=single,occupied=false",
				fallbackBed.defaultBlockState().setValue(BedBlock.FACING, toHead).setValue(BedBlock.PART, head ? BedPart.HEAD : BedPart.FOOT));
	}

	/** Поставить кровать в чертёж с меткой "bed" и правильными частями head/foot */
	public static void placeBed(ru.slaviki.horror.story.build.Plan p, int x, int y, int z, Direction toHead, String wood, String color, Block fallbackBed) {
		p.set(x, y, z, fancyBed(wood, toHead, color, true, fallbackBed));
		p.set(x - toHead.getStepX(), y, z - toHead.getStepZ(), fancyBed(wood, toHead, color, false, fallbackBed));
		p.mark("bed", x, y, z);
	}

	/** Ряд скамей вдоль оси X (от minX до maxX), лицом в out (NORTH или SOUTH) */
	public static void placeBenchRowX(ru.slaviki.horror.story.build.Plan p, int minX, int maxX, int y, int z, Direction out, Block fallbackStairs) {
		int len = maxX - minX + 1;
		// при out=NORTH clockWise = EAST (+x), при out=SOUTH clockWise = WEST (-x)
		boolean reverse = out == Direction.SOUTH;
		for (int i = 0; i < len; i++) {
			int x = reverse ? maxX - i : minX + i;
			p.set(x, y, z, bench(out, i, len, fallbackStairs));
		}
	}

	public static BlockState crockery(String kind, Direction out, BlockState fallback) {
		return get("handcrafted:" + kind,
				"facing=" + out.getName() + ",waterlogged=false",
				fallback);
	}

	public static BlockState jamJar(Direction out, int jars, BlockState fallback) {
		return get("handcrafted:berry_jam_jar",
				"facing=" + out.getName() + ",jars=" + Math.clamp(jars, 1, 3),
				fallback);
	}

	public static BlockState books(Direction out, int count, int seed, BlockState fallback) {
		return get("handcrafted:stackable_book",
				"facing=" + out.getName() + ",books=" + Math.clamp(count, 1, 4) + ",seed=" + (1 + Math.floorMod(seed, 256)),
				fallback);
	}

	public static BlockState oven(Direction out, BlockState fallback) {
		return get("handcrafted:oven", "facing=" + out.getName() + ",lit=false", fallback);
	}

	public static BlockState hood(Direction out, BlockState fallback) {
		return get("handcrafted:kitchen_hood", "facing=" + out.getName(), fallback);
	}

	// ---------- укрытия slaviki_hide и шкафы slaviki_home по id ----------

	/** Железный шкафчик 1x1x2: низ upper=false, верх upper=true. null, если блока нет в реестре */
	public static BlockState locker(Direction out, boolean upper) {
		return get("slaviki_hide:locker", "facing=" + out.getName() + ",upper=" + upper, null);
	}

	/** Стол со скатертью 1x1x1. null, если блока нет в реестре */
	public static BlockState clothTable(Direction out) {
		return get("slaviki_hide:cloth_table", "facing=" + out.getName() + ",upper=false", null);
	}

	/** Большой ящик 1x1x1. null, если блока нет в реестре */
	public static BlockState crate(Direction out) {
		return get("slaviki_hide:crate", "facing=" + out.getName() + ",upper=false", null);
	}

	/** Шкаф 2x1x2 из slaviki_home (spruce_wardrobe / birch_wardrobe). x=0..1 вдоль facing.getClockWise(), y=0..1 вверх */
	public static BlockState wardrobe(String wood, Direction out, int x, int y) {
		return get("slaviki_home:" + wood + "_wardrobe",
				"facing=" + out.getName() + ",x=" + x + ",y=" + y + ",shut=true",
				null);
	}
}
