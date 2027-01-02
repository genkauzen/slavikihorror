package ru.slaviki.horror.park.build;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.build.Parts;
import ru.slaviki.horror.story.build.Plan;

import static java.util.Map.entry;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.Rotation.*;

/** Зарянск-6. Номера квартир идут от подъезда, слева направо, снизу вверх. */
public final class CityKit implements Kit {
	private static final Map<String, Draw> PLANS = Map.ofEntries(
			entry("city_wall", CityKit::wall), entry("city_short", CityKit::shortWall),
			entry("city_breach", CityKit::breach), entry("city_watch", CityKit::watch),
			entry("city_gate", CityKit::gate), entry("city_square", CityKit::square),
			entry("city_zarya", CityKit::cinema), entry("city_council", CityKit::council),
			entry("city_post", CityKit::post), entry("city_store", CityKit::store),
			entry("city_canteen", CityKit::canteen), entry("city_radio", CityKit::radio),
			entry("city_panel", CityKit::panel), entry("city_loggia", CityKit::loggia),
			entry("city_house", CityKit::house), entry("city_school", CityKit::school),
			entry("city_nursery", CityKit::nursery), entry("city_hospital", CityKit::hospital),
			entry("city_boiler", CityKit::boiler), entry("city_power", CityKit::power),
			entry("city_garages", CityKit::garages), entry("city_water", CityKit::water),
			entry("city_bunker", CityKit::bunker), entry("city_rink", CityKit::rink),
			entry("city_swings", CityKit::swings), entry("city_kiosk", CityKit::kiosk),
			entry("city_convoy", CityKit::convoy), entry("city_bridge", CityKit::bridge));

	@Override
	public Map<String, Draw> draws() {
		return PLANS;
	}

	@Override
	public Map<Place, List<Lot>> lots() {
		List<Lot> city = new ArrayList<>();
		for (int i : new int[]{-3, -1, 1, 3}) {
			city.add(new Lot(i == -1 ? "city_breach" : "city_wall", i * 24, -108, NONE));
			city.add(new Lot("city_wall", i * 24, 108, CLOCKWISE_180));
			city.add(new Lot(i == 3 ? "city_breach" : "city_wall", 108, i * 24, CLOCKWISE_90));
			city.add(new Lot("city_short", -108, i * 22 + Integer.signum(i) * 12, COUNTERCLOCKWISE_90));
		}
		for (int x : new int[]{-104, 104}) {
			city.add(new Lot("city_watch", x, -106, NONE));
			city.add(new Lot("city_watch", x, 106, CLOCKWISE_180));
		}
		city.addAll(List.of(
				new Lot("city_gate", -109, 0, NONE),
				new Lot("city_square", 0, 0, NONE),
				new Lot("city_zarya", 0, -38, NONE),
				new Lot("city_council", 0, 36, CLOCKWISE_180),
				new Lot("city_post", -36, -26, COUNTERCLOCKWISE_90),
				new Lot("city_store", 36, -29, CLOCKWISE_90),
				new Lot("city_canteen", -36, 30, COUNTERCLOCKWISE_90),
				new Lot("city_radio", 36, 25, CLOCKWISE_90),
				new Lot("city_panel", -78, -76, NONE),
				new Lot("city_loggia", -34, -81, NONE),
				new Lot("city_house", 7, -75, NONE),
				new Lot("city_school", 47, -79, NONE),
				new Lot("city_nursery", 86, -76, NONE),
				new Lot("city_loggia", -78, 81, CLOCKWISE_180),
				new Lot("city_panel", -33, 75, CLOCKWISE_180),
				new Lot("city_house", 9, 79, CLOCKWISE_180),
				new Lot("city_boiler", 47, 77, CLOCKWISE_180),
				new Lot("city_bunker", 86, 80, CLOCKWISE_180),
				new Lot("city_hospital", -76, -34, CLOCKWISE_180),
				new Lot("city_kiosk", -75, -11, NONE),
				new Lot("city_rink", -76, 34, CLOCKWISE_180),
				new Lot("city_swings", -77, 12, CLOCKWISE_180),
				new Lot("city_power", 77, -35, CLOCKWISE_180),
				new Lot("city_water", 86, -12, NONE),
				new Lot("city_garages", 77, 30, CLOCKWISE_180)));
		return Map.of(Place.ZARYANSK, List.copyOf(city),
				Place.KONVOY, List.of(new Lot("city_convoy", 0, -2, NONE)),
				Place.MOST, List.of(new Lot("city_bridge", 0, 0, NONE)));
	}

	@Override
	public Map<Place, List<Street>> streets() {
		List<Street> roads = new ArrayList<>();
		roads.add(new Street(-109, 0, -20, 0, 9, true));
		roads.add(new Street(20, 0, 97, 0, 7, true));
		for (int i : new int[]{-1, 1}) {
			roads.add(new Street(-95, i * 53, 96, i * 53, 7, true));
			roads.add(new Street(i * 53, -53, i * 53, 53, 5, true));
			roads.add(new Street(i * 20, -53, i * 20, 53, 5, true));
			roads.add(new Street(-20, i * 18, 20, i * 18, 5, true));
		}
		return Map.of(Place.ZARYANSK, List.copyOf(roads));
	}

	private static final Plan.Mix CONCRETE = Plan.Mix.of(LIGHT_GRAY_CONCRETE, 8, ANDESITE, 2, STONE, 1);
	private static final Plan.Mix PLASTER = Plan.Mix.of(WHITE_TERRACOTTA, 9, SMOOTH_SANDSTONE, 2, CALCITE, 1);
	private static final Plan.Mix BRICK = Plan.Mix.of(BRICKS, 8, GRANITE, 2, POLISHED_GRANITE, 1);
	private static final Plan.Mix PAVING = Plan.Mix.of(STONE_BRICKS, 8, CRACKED_STONE_BRICKS, 1, STONE, 2);

	private static void box(Plan p, int x, int y, int z, int u, int v, int w, Block b) {
		p.fill(x, y, z, u, v, w, b.defaultBlockState());
	}

	private static void pad(Plan p, int x1, int z1, int x2, int z2, Block b) {
		p.glade(x1, z1, x2, z2, 32);
		p.cut(x1, 0, z1, x2, 3, z2);
		for (int x = x1; x <= x2; x++) {
			for (int z = z1; z <= z2; z++) {
				p.drop(x, -1, z, b.defaultBlockState());
			}
		}
	}

	private static void point(Plan p, String key, int x, int y, int z, Block b) {
		p.set(x, y, z, b);
		p.mark(key, x, y, z);
	}

	private static void switchAt(Plan p, String key, int x, int y, int z) {
		p.set(x, y, z, Parts.facing(LEVER, SOUTH));
		p.mark(key, x, y, z);
	}

	private static void district(Plan p, int x, int z) {
		pad(p, x, z, x, z + 2, STONE);
		box(p, x, 0, z, x, 5, z, STRIPPED_SPRUCE_LOG);
		box(p, x, 1, z + 1, x, 2, z + 1, IRON_BLOCK);
		switchAt(p, "breaker", x, 2, z + 2);
		point(p, "lamp" + (p.marks.containsKey("lamp4") ? 5 : p.marks.containsKey("lamp0") ? 1 : 0), x, 4, z + 1, REDSTONE_LAMP);
		p.set(x, 5, z + 1, SNOW_BLOCK);
		p.set(x, 3, z + 1, CUT_COPPER_SLAB);
	}

	private static void tea(Plan p, int x, int y, int z) {
		p.set(x, y, z, Parts.bracket(SPRUCE_STAIRS, NORTH));
		p.set(x, y + 1, z, MugsBlock.of(2, 1));
		p.set(x, y, z + 1, Parts.stair(OAK_STAIRS, SOUTH));
	}

	private static void bench(Plan p, int x, int z) {
		p.fill(x - 1, 0, z, x + 1, 0, z, Parts.stair(SPRUCE_STAIRS, NORTH));
		for (int s : new int[]{-2, 2}) p.set(x + s, 0, z, STONE_BRICK_WALL);
	}

	// Корпус с цоколем и карнизами. Число h задаёт отметку кровли, пол первого этажа на нуле.
	private static void shell(Plan p, Plan.Ground g, int a, int b, int h, Plan.Mix mix, Block band) {
		pad(p, -a - 1, -b - 1, a + 1, b + 1, STONE_BRICKS);
		box(p, -a, 0, -b, a, 0, b, POLISHED_ANDESITE);
		box(p, 1 - a, 0, 1 - b, a - 1, 0, b - 1, OAK_PLANKS);
		for (int s : new int[]{-1, 1}) {
			p.fill(-a, 1, s * b, a, h - 1, s * b, mix);
			p.fill(s * a, 1, -b, s * a, h - 1, b, mix);
			for (int x = 3; x <= a - 2; x += 5) {
				for (int side : new int[]{-1, 1}) {
					int left = side * x;
					for (int y = 2; y + 1 < h; y += 4) {
						box(p, left - 1, y, s * b, left + 1, y + 1, s * b, LIGHT_BLUE_STAINED_GLASS_PANE);
						p.fill(left - 1, y - 1, s * (b + 1), left + 1, y - 1, s * (b + 1), Parts.slab(STONE_BRICK_SLAB, true));
						p.set(left + side, y, s * (b + 1), SNOW);
					}
				}
			}
			for (int z : new int[]{-b, 0, b}) box(p, s * (a + 1), 0, z, s * (a + 1), h - 1, z, band);
		}
		box(p, -a - 1, h, -b - 1, a + 1, h, b + 1, band);
		Parts.eave(p, 0, 0, a + 1, b + 1, h + 1, STONE_BRICK_STAIRS);
		box(p, -a, h + 1, -b, a, h + 1, b, SNOW);
		box(p, -a + 2, h + 1, -b + 2, -a + 3, h + 2, -b + 3, BRICKS);
		p.set(-a + 2, h + 3, -b + 2, SNOW);
		p.set(a - 1, h - 1, b + 1, PACKED_ICE);
		Parts.door(p, 0, 1, b, DARK_OAK_DOOR, SOUTH, false);
		// Площадка остаётся на нуле даже над ямой. Перепад принимает дальняя ступень.
		pad(p, -1, b + 2, 1, b + 3, STONE_BRICKS);
		Parts.steps(p, (x, z) -> 0, 0, 1, b + 1, SOUTH, 1, STONE_BRICK_STAIRS, STONE_BRICKS);
		int rise = g.at(0, b + 4);
		if (Math.abs(rise) >= 2) {
			int y = rise > 0 ? 0 : -1;
			p.fill(-1, y, b + 3, 1, y, b + 3, Parts.stair(STONE_BRICK_STAIRS, rise > 0 ? SOUTH : NORTH));
		}
		box(p, -1, 4, b + 1, 1, 4, b + 2, band);
		for (int x = -1; x <= 1; x++) Parts.lights(p, x, 4, b + 3, SOUTH);
		point(p, "lamp0", 0, 3, b, REDSTONE_LAMP);
		Parts.rug(p, -1, b - 2, 1, b - 1, 1, BROWN_CARPET, RED_CARPET);
	}

	// Караул ушёл за колонной. Сборные бетонные плиты с рёбрами, над ними проволока.
	// Вдоль оси X идёт один ряд плит, через шесть метров контрфорсы.
	private static void wall(Plan p, Plan.Ground g) {
		fence(p, 22, false);
	}

	// Короткое западное звено караульные нарастили у КПП. Тот же профиль, по 20 м от центра.
	private static void shortWall(Plan p, Plan.Ground g) {
		fence(p, 20, false);
	}

	// В двух местах плиты выбили изнутри. В центре проход, снаружи веер бетонной крошки.
	private static void breach(Plan p, Plan.Ground g) {
		fence(p, 22, true);
	}

	private static void fence(Plan p, int r, boolean broken) {
		pad(p, -r, -1, r, 1, ANDESITE);
		for (int x = -r; x <= r; x++) {
			int d = Math.abs(x);
			if (broken && d < 7) {
				if (d >= 3) {
					p.fill(x, 0, 0, x, d - 3, 0, CONCRETE);
					p.drop(x, 0, -1 - d % 3, COBBLESTONE.defaultBlockState());
					p.set(x, d - 2, 0, d == 6 ? IRON_BARS : SNOW);
				}
				continue;
			}
			p.fill(x, 0, 0, x, 5, 0, CONCRETE);
			if (d % 6 == 0 || d == r) {
				box(p, x, 0, -1, x, 5, 1, POLISHED_ANDESITE);
				p.set(x, 6, 1, SNOW);
				p.set(x, 6, -1, IRON_BARS);
			}
			p.set(x, 6, 0, IRON_BARS);
			if (d % 5 == 2) p.set(x, 7, 0, COBWEB);
		}
		p.mark("start", 1, 0, 1);
	}

	// Часовой оставил горячую кружку в застеклённой кабине на четырёх стальных ногах.
	// Скобы с юга, на отметке 9 обходная галерея и пост.
	private static void watch(Plan p, Plan.Ground g) {
		pad(p, -4, -4, 4, 4, STONE);
		for (int x : new int[]{-3, 3}) {
			int edge = x < 0 ? -4 : 4;
			for (int z : new int[]{-3, 3}) box(p, x, 0, z, x, 8, z, POLISHED_ANDESITE);
			box(p, x, 4, -3, x, 4, 3, IRON_BARS);
			box(p, -3, 4, x, 3, 4, x, IRON_BARS);
			box(p, -4, 10, edge, 4, 10, edge, IRON_BARS);
			box(p, edge, 10, -4, edge, 10, 4, IRON_BARS);
		}
		box(p, -4, 9, -4, 4, 9, 4, STONE_BRICKS);
		box(p, -2, 10, -2, 2, 10, 2, DARK_OAK_PLANKS);
		box(p, -2, 11, -2, 2, 12, 2, GLASS_PANE);
		p.air(-1, 10, -1, 1, 12, 1);
		Parts.door(p, 0, 10, 2, SPRUCE_DOOR, SOUTH, true);
		box(p, -3, 13, -3, 3, 13, 3, DEEPSLATE_TILES);
		box(p, -3, 14, -3, 3, 14, 3, SNOW);
		tea(p, -1, 10, -1);
		point(p, "lamp0", 0, 12, 2, REDSTONE_LAMP);
		box(p, 0, 0, 3, 0, 8, 3, STONE_BRICKS);
		Parts.ladder(p, 0, 0, 9, 4, SOUTH);
		p.set(0, 10, 4, AIR);
		p.mark("start", 0, 0, 4);
	}

	// Трафарет 3 на 5. Каждый ряд хранится тремя битами, верхний первым.
	private static void letters(Plan p, int y, int z, String line) {
		int start = -2 * line.length();
		box(p, start, y - 1, z, -start, y + 5, z, RED_TERRACOTTA);
		for (int i = 0; i < line.length(); i++) {
			String rows = switch (line.charAt(i)) {
				case 'Б' -> "74757";
				case 'О' -> "75557";
				case 'Л' -> "35555";
				case 'Т' -> "72222";
				case 'У' -> "55717";
				case 'Н' -> "55755";
				case 'А' -> "25755";
				case 'Х' -> "55255";
				case 'Д' -> "35575";
				case 'К' -> "55655";
				case 'З' -> "71317";
				case 'Р' -> "75744";
				case 'Я' -> "75735";
				case '-' -> "00700";
				default -> throw new IllegalArgumentException(line);
			};
			for (int j = 0; j < 5; j++) {
				for (int k = 0; k < 3; k++) {
					if ((rows.charAt(j) & (4 >> k)) != 0) p.set(start + 4 * i + k + 1, y + 4 - j, z, WHITE_CONCRETE);
				}
			}
		}
	}

	private static void arm(Plan p, int x, int r) {
		box(p, x, 0, -r, x, 2, -r, GRAY_CONCRETE);
		for (int z = 1 - r; z <= r; z++) p.set(x, 1, z, z % 2 == 0 ? RED_CONCRETE : WHITE_CONCRETE);
		p.mark("barrier", x, 1, 0);
		point(p, "lamp0", x, 3, -r, REDSTONE_LAMP);
	}

	private static void booth(Plan p, int x, int z) {
		box(p, x - 2, 0, z - 2, x + 2, 0, z + 2, CYAN_TERRACOTTA);
		box(p, x - 2, 1, z - 2, x + 2, 2, z + 2, GLASS_PANE);
		p.air(x - 1, 0, z - 1, x + 1, 2, z + 1);
		Parts.door(p, x, 0, z + 2, SPRUCE_DOOR, SOUTH, false);
		box(p, x - 3, 3, z - 3, x + 3, 3, z + 3, SMOOTH_STONE);
		box(p, x - 3, 4, z - 3, x + 3, 4, z + 3, SNOW);
		tea(p, x - 1, 0, z - 1);
		p.chest(x + 1, 0, z - 1, Parts.barrel(SOUTH), Parts.loot("gate"));
	}

	// Дежурный пропустил сорок второго. Высокий красный стенд над бетонным въездом с запада.
	// Севернее шлагбаума стенд, южнее турникет и стеклянная будка.
	private static void gate(Plan p, Plan.Ground g) {
		pad(p, -14, -10, 14, 10, STONE);
		box(p, -14, -1, -4, 14, -1, 4, GRAY_CONCRETE);
		for (int x : new int[]{-12, -4, 4, 12}) box(p, x, 0, -7, x, 2, -7, ANDESITE);
		letters(p, 4, -7, "НАХОДКА");
		letters(p, 11, -7, "БОЛТУН-");
		box(p, -14, 17, -7, 14, 17, -7, SNOW);
		arm(p, -3, 5);
		booth(p, 4, 7);
		box(p, -3, 0, 7, -3, 1, 7, IRON_BARS);
		box(p, -4, 1, 7, -2, 1, 7, IRON_BARS);
		p.set(-3, 1, 7, IRON_BLOCK);
		p.set(-3, 0, 6, Parts.facing(OAK_FENCE_GATE, EAST));
		p.mark("pass", -3, 0, 6);
		p.mark("start", -6, 0, 0);
	}

	// Монтажники украсили ель до эвакуации. Семь снежных юбок, наверху рубиновая звезда.
	// Кольцо мощения, под ветвями восемь вводов гирлянд, по углам лавки.
	private static void square(Plan p, Plan.Ground g) {
		pad(p, -15, -15, 15, 15, STONE);
		p.fill(-15, -1, -15, 15, -1, 15, PAVING);
		box(p, -1, 0, -1, 1, 15, 1, SPRUCE_LOG);
		box(p, 0, 16, 0, 0, 24, 0, SPRUCE_LOG);
		BlockState needles = SPRUCE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
		Block[] balls = {RED_CONCRETE, GOLD_BLOCK, BLUE_CONCRETE, SEA_LANTERN};
		for (int tier = 0; tier < 7; tier++) {
			int r = 9 - tier, y = 4 + 3 * tier;
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					double d = Math.hypot(x, z);
					if (d > r + 0.3 * Math.cos(10 * Math.atan2(z, x))) continue;
					int top = y + Math.min(2, (int) (r + 0.4 - d));
					for (int h = y; h <= top; h++) p.add(x, h, z, needles);
					if (d >= r - 0.7) {
						int color = Math.floorMod(x + z * 3 + tier, 7);
						if (color < 4) p.set(x, y - 1, z, balls[color]);
						p.set(x, top + 1, z, SNOW);
					}
				}
			}
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				for (int i = -1; i <= 1; i++) {
					int x = dir.getStepX(), z = dir.getStepZ();
					p.set(r * x + i * z, y, r * z + i * x, GREEN_WOOL);
					Parts.lights(p, (r + 1) * x + i * z, y, (r + 1) * z + i * x, dir);
				}
			}
		}
		for (int i = 0; i < 8; i++) {
			Direction dir = Direction.from2DDataValue(i / 2);
			int x = dir.getStepX(), z = dir.getStepZ(), side = i % 2 * 2 - 1;
			int u = x * 7 + side * z, v = z * 7 + side * x;
			box(p, u, 0, v, u, 3, v, DARK_OAK_FENCE);
			p.set(u, 1, v, GREEN_WOOL);
			Parts.garland(p, u + x, 1, v + z, dir);
			p.mark("garland" + i, u + x, 1, v + z);
		}
		box(p, 0, 24, 0, 0, 28, 0, RED_STAINED_GLASS);
		box(p, -2, 26, 0, 2, 26, 0, RED_STAINED_GLASS);
		box(p, 0, 26, -2, 0, 26, 2, RED_STAINED_GLASS);
		for (int s : new int[]{-1, 1}) {
			p.set(s, 25, 0, RED_CONCRETE);
			p.set(0, 25, s, RED_CONCRETE);
			bench(p, s * 11, -12);
			bench(p, s * 11, 12);
		}
		// Скобы монтажников скрыты хвоей. С верхней скобы достаётся звезда.
		Parts.ladder(p, 0, 0, 23, 1, SOUTH);
		p.air(0, 24, 1, 0, 25, 1);
		point(p, "star", 0, 26, 1, REDSTONE_LAMP);
		district(p, -14, 5);
		p.mark("start", 0, 0, 14);
	}

	// Семьи связистов ушли в кино. У серой пятиэтажки выступают синие балконы.
	// Сквозной лестничный холл, по бокам квартиры с кухней и спальней во двор.
	private static void panel(Plan p, Plan.Ground g) {
		flats(p, g, 16, 5, false);
	}

	// Дом офицеров расселили первым. Кирпичные торцы, спаренные глубокие лоджии.
	// Входы со стороны площадки у заднего окна, в квартирах отдельные передние.
	private static void loggia(Plan p, Plan.Ground g) {
		flats(p, g, 18, 5, true);
	}

	// Рабочие жили над общей сушилкой. Низкий кирпичный дом с двускатной зелёной крышей.
	// Два этажа по две квартиры, с торца дровник.
	private static void house(Plan p, Plan.Ground g) {
		flats(p, g, 12, 2, false);
		for (int i = 0; i <= 7; i++) {
			box(p, -12, 9 + i, i - 7, 12, 9 + i, 7 - i, WEATHERED_CUT_COPPER);
			for (int s : new int[]{-1, 1}) {
				p.fill(-13, 9 + i, s * (8 - i), 13, 9 + i, s * (8 - i),
						Parts.stair(WEATHERED_CUT_COPPER_STAIRS, s > 0 ? NORTH : SOUTH));
			}
		}
		box(p, -12, 17, 0, 12, 17, 0, SNOW);
		box(p, -10, 12, -4, -10, 16, -4, BRICKS);
		pad(p, 14, -5, 16, 3, DIRT);
		p.fill(14, 0, -4, 15, 1, 2, Parts.log(SPRUCE_LOG, Direction.Axis.X));
		box(p, 14, 2, -5, 16, 2, 3, SPRUCE_SLAB);
	}

	// Один марш между этажами. Обратный проход справа от пролёта.
	private static void flight(Plan p, int y) {
		p.air(-2, y + 4, -2, -1, y + 4, 1);
		for (int i = 0; i < 4; i++) {
			p.fill(-2, y + 1 + i, 1 - i, -1, y + 1 + i, 1 - i, Parts.stair(STONE_BRICK_STAIRS, NORTH));
		}
		box(p, 0, y + 1, -2, 0, y + 3, 1, IRON_BARS);
	}

	private static void flats(Plan p, Plan.Ground g, int a, int floors, boolean deep) {
		boolean low = floors == 2;
		Block trim = deep ? RED_TERRACOTTA : CYAN_TERRACOTTA;
		shell(p, g, a, 8, floors * 4, low ? BRICK : deep ? PLASTER : CONCRETE, trim);
		for (int f = 0; f < floors; f++) {
			int y = f * 4;
			if (f > 0) {
				box(p, 1 - a, y, -7, a - 1, y, 7, BIRCH_PLANKS);
				flight(p, y - 4);
			}
			box(p, -1, y + 1, -8, 1, y + 3, -8, GLASS);
			point(p, "lamp" + f, 0, y + 3, 8, REDSTONE_LAMP);
			if (f > 0) box(p, -1, y + 1, 8, 1, y + 2, 8, CYAN_STAINED_GLASS);
			for (int s : new int[]{-1, 1}) {
				int id = 2 * f + (s + 1) / 2;
				int door = deep ? -5 : 4;
				boolean shut = (id + (deep ? 1 : 0)) % 4 == 2;
				box(p, s * 3, y + 1, -7, s * 3, y + 3, 7, SMOOTH_SANDSTONE);
				Parts.door(p, s * 3, y + 1, door, SPRUCE_DOOR, s > 0 ? WEST : EAST, !shut);
				p.mark("flat" + id, s * 3, y + 1, door);
				if (shut) {
					box(p, s * 4, y + 1, door, s * 4, y + 2, door, DARK_OAK_PLANKS);
					box(p, s * 7, y + 2, 9, s * 9, y + 2, 9, SPRUCE_PLANKS);
				}
				box(p, s * 4, y + 1, 0, s * (a - 1), y + 3, 0, WHITE_TERRACOTTA);
				Parts.door(p, s * 6, y + 1, 0, BIRCH_DOOR, SOUTH, false);
				if (deep) {
					box(p, s * 8, y + 1, -7, s * 8, y + 3, -1, BIRCH_PLANKS);
					p.air(s * 8, y + 1, -3, s * 8, y + 2, -3);
					p.set(s * 5, y + 1, -7, Parts.facing(Decor.SINK, SOUTH));
					p.set(s * 6, y + 1, -7, WATER_CAULDRON);
				}
				int variant = (id + (deep ? 2 : 0)) % 3;
				String bedColor = variant == 0 ? "red" : variant == 1 ? "blue" : "white";
				Block bedFallback = variant == 0 ? RED_BED : variant == 1 ? BLUE_BED : WHITE_BED;
				ModBlocks.placeBed(p, s * (a - 2), y + 1, -6, NORTH, "birch", bedColor, bedFallback);
				tea(p, s * (a - 4), y + 1, -6);
				Direction toRoom = s > 0 ? WEST : EAST;
				if (variant == 2) {
					box(p, s * (a - 1), y + 1, -3, s * (a - 1), y + 2, -2, BOOKSHELF);
				} else {
					for (int z = -3; z <= -2; z++) {
						p.set(s * (a - 1), y + 1, z, Parts.facing(Decor.SIDEBOARD, toRoom).setValue(Decor.Twin.PIECE, 0));
						p.set(s * (a - 1), y + 2, z, Parts.facing(Decor.SIDEBOARD, toRoom).setValue(Decor.Twin.PIECE, 1));
					}
				}
				if (variant == 1) p.set(s * 10, y + 1, -2, ModBlocks.chair("birch", NORTH, "white", OAK_STAIRS));
				Parts.rug(p, s > 0 ? 5 : -9, 2, s > 0 ? 9 : -5, 5, y + 1,
						variant == 1 ? GREEN_CARPET : RED_CARPET, BROWN_CARPET, ORANGE_CARPET);
				p.set(s * (a - 1), y + 1, 1, Parts.facing(Decor.GAS_STOVE, SOUTH));
				p.set(s * (a - 2), y + 1, 1, Parts.facing(Decor.SINK, SOUTH));
				tea(p, s * (a - 2), y + 1, 4);
				p.set(s * 5, y + 1, 7, variant == 0 ? JUKEBOX.defaultBlockState() : Parts.facing(Decor.SIDEBOARD, NORTH).setValue(Decor.Twin.PIECE, 0));
				if (variant != 0) p.set(s * 5, y + 2, 7, Parts.facing(Decor.SIDEBOARD, NORTH).setValue(Decor.Twin.PIECE, 1));
				if (variant == 0) Parts.tree(p, s * 4, y + 1, 7);
				if (!shut) {
					p.set(s * 7, y + 1, 7, OAK_PLANKS);
					p.set(s * 7, y + 2, 7, CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
				}
				if (!low && f > 0) {
					int end = deep ? 15 : 10, front = deep ? 12 : 11;
					box(p, s * 6, y, 9, s * end, y, front, trim);
					box(p, s * 6, y + 1, front, s * end, y + 1, front, IRON_BARS);
					for (int x : new int[]{6, end}) box(p, s * x, y + 1, 9, s * x, y + (deep ? 3 : 1), front, deep ? BRICKS : IRON_BARS);
					if (!shut) {
						p.air(s * 9, y + 1, 9, s * 9, y + 2, 9);
						Parts.door(p, s * 9, y + 1, 8, BIRCH_DOOR, SOUTH, false);
					}
					if (deep && f == 4) box(p, s * 6, 20, 9, s * end, 20, front, SNOW_BLOCK);
				}
			}
		}
		p.chest(2, 1, 6, Parts.barrel(WEST), Parts.loot("village"));
		if (!low) {
			box(p, -2, 21, -4, 2, 23, 2, STONE_BRICKS);
			box(p, -3, 24, -5, 3, 24, 3, SNOW_BLOCK);
			box(p, 1, 25, 0, 1, 28, 0, IRON_BARS);
			box(p, -1, 27, 0, 3, 27, 0, IRON_BARS);
			if (!deep) district(p, -13, 9);
		}
	}

	// Киномеханик оставил ленту на последнем кадре. За белой колоннадой красный аттик «Заря».
	// За кассами кинобудка с окном в зал, проходы по центру и вдоль стен, экран на севере.
	private static void cinema(Plan p, Plan.Ground g) {
		shell(p, g, 14, 10, 10, PLASTER, SMOOTH_QUARTZ);
		for (int x : new int[]{-12, -8, -4, 4, 8, 12}) {
			p.drop(x, 0, 14, POLISHED_ANDESITE.defaultBlockState());
			box(p, x, 1, 14, x, 8, 14, QUARTZ_PILLAR);
			box(p, x - 1, 9, 13, x + 1, 9, 15, SMOOTH_QUARTZ);
		}
		box(p, -14, 10, 11, 14, 10, 15, QUARTZ_BLOCK);
		box(p, -14, 11, 11, 14, 11, 15, SNOW);
		letters(p, 12, 15, "ЗАРЯ");
		for (int x = -13; x <= 13; x++) Parts.lights(p, x, 10, 16, SOUTH);
		box(p, -9, 1, -9, 9, 8, -9, BLACK_CONCRETE);
		box(p, -8, 2, -9, 8, 7, -9, WHITE_CONCRETE);
		p.mark("screen", 0, 4, -9);
		box(p, -10, 1, -8, 10, 1, -7, DARK_OAK_PLANKS);
		for (int z = -4; z <= 4; z += 2) {
			for (int x = -10; x <= 10; x++) {
				if (Math.abs(x) < 2 || Math.abs(x) == 6) continue;
				p.set(x, 1, z, Parts.stair(CRIMSON_STAIRS, x == 9 && z == 4 ? NORTH : SOUTH));
			}
		}
		Parts.rug(p, -1, -6, 1, 9, 1, RED_CARPET, BROWN_CARPET);
		box(p, -8, 1, 6, 8, 5, 6, DARK_OAK_PLANKS);
		box(p, -2, 3, 6, 2, 4, 6, GLASS);
		for (int x : new int[]{-4, 4}) box(p, x, 1, 7, x, 5, 8, DARK_OAK_PLANKS);
		box(p, -3, 1, 8, 3, 4, 8, DARK_OAK_PLANKS);
		box(p, -4, 5, 7, 4, 5, 9, DARK_OAK_PLANKS);
		// Оставляем фойе у входа, в будку заходят сбоку.
		Parts.door(p, -2, 1, 8, SPRUCE_DOOR, SOUTH, false);
		p.set(0, 1, 7, IRON_BLOCK);
		p.set(0, 2, 7, Parts.facing(OBSERVER, NORTH));
		p.mark("projector", 0, 2, 7);
		p.set(2, 1, 7, OAK_PLANKS);
		p.set(2, 2, 7, MugsBlock.of(2, 1));
		for (int x : new int[]{-8, 8}) {
			p.set(x, 1, 8, BARREL);
			p.set(x, 2, 8, FLOWER_POT);
			box(p, x, 2, -8, x, 7, -8, RED_WOOL);
		}
		p.chest(3, 1, 7, Parts.barrel(SOUTH), Parts.loot("post"));
	}

	// Ланская не закрыла книгу. Горисполком из светлого камня со ступенчатой башенкой и флагом.
	// Зал переписи посередине, за низкими стойками три ряда картотеки.
	private static void council(Plan p, Plan.Ground g) {
		shell(p, g, 13, 10, 8, PLASTER, POLISHED_GRANITE);
		box(p, -3, 9, 4, 3, 12, 10, SMOOTH_SANDSTONE);
		box(p, -4, 13, 3, 4, 13, 11, SNOW_BLOCK);
		box(p, 0, 14, 7, 0, 19, 7, IRON_BARS);
		box(p, 1, 17, 7, 5, 19, 7, RED_WOOL);
		box(p, -1, 10, 11, 1, 10, 11, GOLD_BLOCK);
		box(p, 0, 9, 11, 0, 11, 11, GOLD_BLOCK);
		for (int i = 0; i < 3; i++) {
			int x = i * 8 - 8;
			box(p, x - 2, 1, -8, x + 2, 3, -8, CHISELED_BOOKSHELF);
			box(p, x - 2, 1, -5, x + 2, 1, -5, DARK_OAK_PLANKS);
			point(p, "ledger" + i, x, 2, -5, LECTERN);
			tea(p, x + 1, 1, -2);
		}
		for (int x : new int[]{-11, 11}) {
			for (int z = -4; z <= 6; z += 2) {
				p.fill(x, 1, z, x, 3, z, Parts.barrel(x < 0 ? EAST : WEST));
			}
		}
		Parts.rug(p, -2, 0, 2, 7, 1, RED_CARPET, BROWN_CARPET);
		point(p, "book", 0, 1, 2, LECTERN);
		Parts.tree(p, -6, 1, 5);
		p.chest(7, 1, 6, Parts.barrel(NORTH), Parts.loot("post"));
	}

	// Почтальон разложил три посылки на два адреса. Синяя полоса и ряды окошек.
	// Вдоль задней стены ячейки, перед ними прилавок с калиткой, у окна стол.
	private static void post(Plan p, Plan.Ground g) {
		shell(p, g, 10, 7, 5, PLASTER, BLUE_TERRACOTTA);
		p.fill(-8, 1, -6, 8, 3, -6, Parts.barrel(SOUTH));
		box(p, -9, 1, -1, 9, 1, -1, DARK_OAK_PLANKS);
		p.set(-7, 1, -1, Parts.facing(SPRUCE_FENCE_GATE, SOUTH));
		for (int x : new int[]{-4, 4}) {
			box(p, x, 2, -1, x, 4, -1, IRON_BARS);
			p.set(x, 1, 1, Parts.stair(SPRUCE_STAIRS, SOUTH));
		}
		for (int x = -1; x <= 1; x++) p.set(x, 2, -1, BROWN_SHULKER_BOX);
		tea(p, -7, 1, 4);
		p.chest(7, 1, -4, Parts.barrel(WEST), Parts.loot("post"));
	}

	// Продавцы оставили гореть витрины. Бирюзовый универмаг с полосатой маркизой.
	// Витрины-холодильники на двух островках, вдоль стен полки с крупами, консервами и хлебом, касса у выхода.
	private static void store(Plan p, Plan.Ground g) {
		shell(p, g, 12, 8, 6, PLASTER, WARPED_PLANKS);
		Block[] shelves = {Decor.SHELF_GROATS, Decor.SHELF_CANS, Decor.SHELF_BREAD, Decor.JARS};
		for (int s : new int[]{-1, 1}) {
			box(p, s * 3, 1, 8, s * 10, 4, 8, GLASS);
			for (int x = 3; x <= 10; x++) {
				box(p, s * x, 5, 9, s * x, 5, 10, x % 2 == 0 ? WHITE_WOOL : RED_WOOL);
				Parts.lights(p, s * x, 5, 11, SOUTH);
			}
			Parts.tree(p, s * 7, 1, 6);
			Direction inward = s < 0 ? EAST : WEST;
			for (int z = -4; z <= 0; z++) {
				if (z == -4 || z == 0) {
					p.set(s * 5, 1, z, ModBlocks.counter("birch", inward, "quartz_block", 1, BIRCH_PLANKS.defaultBlockState()));
					p.set(s * 5, 2, z, Parts.facing(z == -4 ? Decor.SCALES : Decor.PRICE_TAG, inward));
				} else {
					p.set(s * 5, 1, z, Parts.facing(Decor.FRIDGE_CASE, inward));
					if (z == -2) p.set(s * 5, 2, z, Parts.facing(Decor.PRICE_TAG, inward));
				}
			}
			for (int z = -6; z <= 2; z++) {
				p.set(s * 11, 1, z, Parts.facing(shelves[Math.floorMod(z, shelves.length)], inward));
				p.set(s * 11, 2, z, Parts.facing(shelves[Math.floorMod(z + 2, shelves.length)], inward));
			}
			p.set(s * 9, 1, -6, Parts.facing(Decor.BOTTLE_CRATE, SOUTH));
		}
		p.set(3, 1, 4, ModBlocks.counter("birch", NORTH, "quartz_block", 1, SMOOTH_QUARTZ.defaultBlockState()));
		p.set(3, 2, 4, Parts.facing(Decor.SCALES, NORTH));
		p.set(4, 1, 4, ModBlocks.counter("birch", NORTH, "quartz_block", 2, SMOOTH_QUARTZ.defaultBlockState()));
		p.set(4, 2, 4, Parts.facing(Decor.REGISTER, NORTH));
	}

	// Повара накрыли на лишнего и ушли. Охристый зал с парой вытяжек.
	// За раздачей кухня, у южных окон два ряда столов.
	private static void canteen(Plan p, Plan.Ground g) {
		shell(p, g, 11, 8, 5, BRICK, YELLOW_TERRACOTTA);
		for (int x = -8; x <= 8; x += 4) {
			p.set(x, 1, -7, Parts.furnace(SOUTH));
			p.set(x + 1, 1, -7, CAULDRON);
			if (Math.abs(x) == 4) box(p, x, 2, -7, x, 8, -7, POLISHED_ANDESITE);
			if (x != 0) for (int z : new int[]{0, 4}) tea(p, x, 1, z);
		}
		box(p, -8, 1, -3, 8, 1, -3, SMOOTH_STONE);
		p.set(0, 2, -3, CAKE);
		p.chest(-9, 1, -6, Parts.barrel(EAST), Parts.loot("hut"));
	}

	private static void desk(Plan p, int x, int y, int z) {
		box(p, x - 2, y, z, x + 2, y, z, DARK_OAK_PLANKS);
		p.set(x, y + 1, z, Parts.facing(OBSERVER, NORTH));
		p.set(x - 2, y + 1, z, JUKEBOX);
		p.set(x + 2, y + 1, z, END_ROD);
		p.set(x, y, z + 2, Parts.stair(SPRUCE_STAIRS, SOUTH));
		p.set(x + 1, y + 1, z, MugsBlock.of(2, 1));
	}

	// Женя записывал голоса до полуночи. Красно-белая решётчатая мачта над кирпичной студией.
	// За стеклом аппаратная, по сторонам шкафы усилителей, в центре пульт.
	private static void radio(Plan p, Plan.Ground g) {
		shell(p, g, 10, 7, 5, BRICK, GRAY_CONCRETE);
		box(p, -9, 1, 1, 9, 4, 1, LIGHT_GRAY_STAINED_GLASS);
		Parts.door(p, -4, 1, 1, DARK_OAK_DOOR, SOUTH, false);
		for (int x : new int[]{-8, 8}) {
			box(p, x, 1, -6, x, 3, -2, NOTE_BLOCK);
			box(p, x, 2, -6, x, 2, -2, OBSERVER);
		}
		desk(p, 0, 1, -4);
		p.mark("mic", 2, 2, -4);
		p.mark("tape", -2, 2, -4);
		p.mark("console", 0, 2, -4);
		tea(p, 6, 1, 3);
		p.chest(-7, 1, 5, Parts.barrel(EAST), Parts.loot("relay"));
		for (int y = 6; y <= 24; y++) {
			for (int s : new int[]{-1, 1}) {
				box(p, s, y, -1, s, y, 1, IRON_BARS);
				box(p, -1, y, s, 1, y, s, IRON_BARS);
			}
			if (y % 4 == 0) box(p, -1, y, -1, 1, y, 1, y % 8 == 0 ? RED_CONCRETE : WHITE_CONCRETE);
		}
		box(p, 0, 25, 0, 0, 27, 0, IRON_BARS);
		p.set(0, 28, 0, REDSTONE_TORCH);
	}

	// На линейке ответили из пустого класса. Длинная краснокирпичная школа с высокими окнами зала.
	// Слева два класса, справа двухсветный спортзал. Над вестибюлем радиорубка.
	private static void school(Plan p, Plan.Ground g) {
		shell(p, g, 16, 10, 8, BRICK, SMOOTH_SANDSTONE);
		box(p, -15, 4, -9, 3, 4, 9, OAK_PLANKS);
		flight(p, 0);
		for (int y : new int[]{1, 5}) {
			box(p, -4, y, -9, -4, y + 2, 9, BIRCH_PLANKS);
			Parts.door(p, -4, y, 6, OAK_DOOR, EAST, false);
			box(p, -13, y + 1, -9, -7, y + 2, -9, GREEN_CONCRETE);
			for (int x = -13; x <= -9; x++) {
				p.set(x, y + 1, -8, Parts.facing(Decor.CHALKBOARD, SOUTH).setValue(Decor.Twin.PIECE, Math.floorMod(x, 2)));
				p.set(x, y + 2, -8, Parts.facing(Decor.CHALKBOARD, SOUTH).setValue(Decor.Twin.PIECE, Math.floorMod(x + 1, 2)));
			}
			for (int z = -4; z <= 5; z += 3) {
				for (int x : new int[]{-13, -10, -7}) {
					p.set(x, y, z, Parts.facing(Decor.SCHOOL_DESK, z == 5 && x == -10 ? NORTH : SOUTH));
				}
			}
			tea(p, -7, y, -8);
			p.set(-5, y, 4, Parts.facing(Decor.COAT_RACK, WEST));
			p.set(-5, y, 2, Parts.facing(Decor.COAT_RACK, WEST));
			box(p, -14, y, 9, -8, y + 1, 9, BOOKSHELF);
		}
		box(p, 4, 1, -9, 4, 7, 9, WHITE_TERRACOTTA);
		Parts.door(p, 4, 1, 5, OAK_DOOR, WEST, false);
		box(p, 4, 5, -3, 4, 6, 3, GLASS);
		desk(p, 0, 5, -8);
		Parts.tree(p, 2, 1, 7);
		for (int z : new int[]{-9, 9}) {
			box(p, 9, 4, z, 11, 5, z, WHITE_CONCRETE);
			p.set(10, 4, z > 0 ? 8 : -8, RED_STAINED_GLASS_PANE);
		}
		for (int z : new int[]{-6, -2, 2, 6}) {
			box(p, 16, 2, z - 1, 16, 6, z + 1, GLASS_PANE);
			Parts.ladder(p, 5, 1, 6, z, EAST);
		}
		box(p, 6, 0, 0, 15, 0, 0, WHITE_CONCRETE);
		box(p, 7, 1, 3, 9, 1, 5, BLUE_CARPET);
		p.set(12, 1, -5, SLIME_BLOCK);
		p.set(13, 1, 6, SLIME_BLOCK);
		district(p, 14, 11);
	}

	// Няни увели четверых. Под двумя цветными верандами стоят пять горшков.
	// С запада тихий час, с востока игровая, веранды по обе стороны входа.
	private static void nursery(Plan p, Plan.Ground g) {
		shell(p, g, 12, 7, 5, PLASTER, ORANGE_TERRACOTTA);
		for (int s : new int[]{-1, 1}) {
			pad(p, s * 7 - 4, 9, s * 7 + 4, 12, SPRUCE_PLANKS);
			for (int x : new int[]{3, 11}) {
				box(p, x * s, 0, 12, x * s, 3, 12, SPRUCE_FENCE);
			}
			box(p, 3 * s, 4, 8, 11 * s, 4, 12, s < 0 ? CYAN_WOOL : YELLOW_WOOL);
			box(p, 3 * s, 5, 8, 11 * s, 5, 12, SNOW);
			bench(p, s * 7, 10);
		}
		for (int i = 0; i < 5; i++) p.set(i < 3 ? -9 + i * 2 : i * 2, 0, 11, FLOWER_POT);
		box(p, -2, 1, -6, -2, 4, 6, BIRCH_PLANKS);
		Parts.door(p, -2, 1, 4, BIRCH_DOOR, EAST, false);
		for (int z = -5; z <= 4; z += 3) Parts.bed(p, -10, 1, z, WEST, YELLOW_BED);
		tea(p, -5, 1, -5);
		Parts.rug(p, 2, -4, 8, 3, 1, BLUE_CARPET, YELLOW_CARPET, RED_CARPET);
		Parts.tree(p, 5, 1, -2);
		for (int i = 0; i < 5; i++) p.set(i + 3, 1, 1, StoryInit.GIFT);
		box(p, 10, 1, -4, 10, 2, 4, BOOKSHELF);
	}

	// Санитарка не успела снять бельё. Два белых этажа, над входом красный крест.
	// Внизу приёмная и перевязочная, наверху палаты по три койки и четыре тумбочки.
	private static void hospital(Plan p, Plan.Ground g) {
		shell(p, g, 13, 8, 8, PLASTER, LIGHT_GRAY_CONCRETE);
		box(p, -12, 4, -7, 12, 4, 7, WHITE_CONCRETE);
		flight(p, 0);
		box(p, -2, 5, 9, 2, 9, 9, WHITE_CONCRETE);
		box(p, 0, 5, 10, 0, 9, 10, RED_CONCRETE);
		box(p, -2, 7, 10, 2, 7, 10, RED_CONCRETE);
		for (int s : new int[]{-1, 1}) {
			for (int y : new int[]{1, 5}) {
				box(p, 4 * s, y, -7, 4 * s, y + 2, 7, WHITE_CONCRETE);
				Parts.door(p, 4 * s, y, 4, BIRCH_DOOR, s < 0 ? EAST : WEST, false);
				tea(p, s * 6, y, -6);
			}
			for (int z = -6; z <= 6; z += 4) {
				p.set(12 * s, 5, z, BARREL);
				if (z < 6) Parts.bed(p, 12 * s, 5, z + 2, s < 0 ? WEST : EAST, WHITE_BED);
			}
			box(p, 12 * s, 1, -5, 12 * s, 2, 5, s < 0 ? BOOKSHELF : IRON_BLOCK);
		}
		p.fill(-8, 1, -2, -8, 1, 4, Parts.stair(SPRUCE_STAIRS, WEST));
		Parts.bed(p, 9, 1, -1, NORTH, WHITE_BED);
		p.set(10, 1, -1, CAULDRON);
		p.set(8, 1, -1, WATER_CAULDRON);
	}

	// Кочегар бросил смену. Полосатая труба высотой 28 над кирпичным машинным залом.
	// Четыре топки вдоль северной стены, общий коллектор, манометр посередине.
	private static void boiler(Plan p, Plan.Ground g) {
		shell(p, g, 14, 9, 9, BRICK, DEEPSLATE_BRICKS);
		for (int i = 0; i < 4; i++) {
			int x = i * 6 - 9;
			box(p, x - 2, 1, -7, x + 2, 5, -4, DEEPSLATE_BRICKS);
			p.set(x, 1, -4, Parts.furnace(SOUTH));
			box(p, x, 3, -3, x, 7, -3, EXPOSED_COPPER);
			switchAt(p, "valve" + i, x, 3, -2);
		}
		box(p, -10, 7, -3, 10, 7, -3, EXPOSED_COPPER);
		box(p, 0, 1, -3, 0, 6, -3, IRON_BLOCK);
		point(p, "gauge", 0, 3, -2, TARGET);
		for (int y = 0; y < 28; y++) {
			int r = y < 12 ? 2 : 1;
			box(p, 10 - r, y, 4 - r, 10 + r, y, 4 + r, y >= 16 && y / 3 % 2 == 0 ? WHITE_CONCRETE : BRICKS);
			if (y >= 10) p.set(10, y, 4, AIR);
		}
		p.set(10, 28, 5, REDSTONE_TORCH);
		tea(p, -7, 1, 4);
		p.chest(-12, 1, 6, Parts.barrel(EAST), Parts.loot("fuel"));
		district(p, -12, 10);
	}

	// Электрики сняли нагрузку со всех районов. Два трансформатора с медными шинами за сеткой.
	// Спереди разомкнутые ворота, в глубине под навесом пять рубильников.
	private static void power(Plan p, Plan.Ground g) {
		pad(p, -13, -9, 13, 9, ANDESITE);
		for (int s : new int[]{-1, 1}) {
			box(p, s * 13, 0, -9, s * 13, 2, 9, IRON_BARS);
			box(p, s * 13, 0, 9, s * 2, 2, 9, IRON_BARS);
			box(p, s * 9, 0, -1, s * 5, 3, 4, CYAN_TERRACOTTA);
			for (int x = 5; x <= 9; x += 2) {
				box(p, x * s, 0, 5, x * s, 3, 5, IRON_BARS);
				p.set(x * s, 4, 1, LIGHTNING_ROD);
			}
			box(p, s * 10, 0, 1, s * 10, 7, 1, POLISHED_ANDESITE);
		}
		box(p, -10, 7, 1, 10, 7, 1, CUT_COPPER);
		box(p, -13, 0, -9, 13, 2, -9, IRON_BARS);
		p.fill(-8, 0, -7, 8, 4, -7, CONCRETE);
		box(p, -9, 5, -8, 9, 5, -4, SNOW_BLOCK);
		for (int i = 0; i < 5; i++) {
			int x = i * 3 - 6;
			box(p, x, 0, -6, x, 3, -6, IRON_BLOCK);
			point(p, "lamp" + i, x, 3, -6, REDSTONE_LAMP);
			switchAt(p, "breaker" + i, x, 1, -5);
		}
		tea(p, -11, 0, -6);
		p.mark("start", 0, 0, 9);
	}

	// Водокачку прихватило морозом. На кирпичном стволе восьмигранный клёпаный бак.
	// Люк для обходчика снизу, скобы по внутренней стене, наверху обходное кольцо.
	private static void water(Plan p, Plan.Ground g) {
		pad(p, -6, -6, 6, 6, STONE);
		p.fill(-2, 0, -2, 2, 14, 2, BRICK);
		p.air(-1, 0, -1, 1, 14, 1);
		Parts.door(p, 0, 0, 2, SPRUCE_DOOR, SOUTH, false);
		tea(p, 1, 0, -1);
		for (int x = -6; x <= 6; x++) {
			for (int z = -6; z <= 6; z++) {
				double r = Math.hypot(x, z);
				if (r <= 6.3) p.set(x, 15, z, STONE_BRICKS);
				if (r > 5.3 && r <= 6.3) p.set(x, 16, z, IRON_BARS);
				if (r > 4.5) continue;
				box(p, x, 16, z, x, 22, z, WEATHERED_COPPER);
				p.set(x, 17, z, EXPOSED_COPPER);
				int top = 25 - (int) (r * 0.6);
				box(p, x, 23, z, x, top, z, DEEPSLATE_TILES);
				p.set(x, top + 1, z, SNOW);
			}
		}
		p.air(0, 16, -1, 0, 18, 4);
		Parts.ladder(p, 0, 0, 15, -1, SOUTH);
		p.mark("start", 0, 0, 3);
	}

	// Архивисты ушли через запасной ход. Низкий бетонный оголовок с деревянным люком.
	// Восемь ступеней вниз, двадцать метров коридора на север, за ним машинный зал.
	private static void bunker(Plan p, Plan.Ground g) {
		pad(p, -6, 4, 6, 17, STONE);
		p.fill(-5, 0, 5, 5, 4, 16, CONCRETE);
		p.air(-4, 0, 6, 4, 3, 15);
		box(p, -6, 5, 4, 6, 5, 17, SNOW_BLOCK);
		Parts.door(p, 0, 0, 16, SPRUCE_DOOR, SOUTH, false);
		p.mark("door", 0, 0, 16);
		p.mark("start", 0, 0, 17);
		tea(p, 3, 0, 12);
		p.air(-3, -3, 12, -3, -1, 13);
		box(p, -4, -4, 12, -4, -1, 13, STONE_BRICKS);
		Parts.ladder(p, -3, -3, -1, 13, EAST);
		p.chest(-3, -3, 12, Parts.barrel(SOUTH), Parts.loot("relay"));
		p.set(-3, 0, 13, SPRUCE_TRAPDOOR);
		p.mark("hatch", -3, 0, 13);
		p.fill(-2, -9, -14, 2, -1, 14, PAVING);
		p.air(-1, -8, -14, 1, -5, 5);
		for (int i = 0; i < 8; i++) {
			p.air(-1, -1 - i, 13 - i, 1, 3 - i, 13 - i);
			p.fill(-1, -1 - i, 13 - i, 1, -1 - i, 13 - i, Parts.stair(STONE_BRICK_STAIRS, SOUTH));
		}
		for (int z = -13; z <= 5; z += 6) {
			p.set(0, -4, z, SHROOMLIGHT);
			box(p, -1, -5, z, -1, -5, z + 2, CUT_COPPER);
		}
		p.fill(-6, -9, -21, 6, -4, -14, CONCRETE);
		p.air(-5, -8, -20, 5, -5, -15);
		p.air(-1, -8, -14, 1, -5, -14);
		for (int x : new int[]{-4, 4}) {
			box(p, x, -8, -20, x, -6, -16, OBSERVER);
			box(p, x, -7, -20, x, -7, -16, NOTE_BLOCK);
		}
		desk(p, 0, -8, -19);
		p.mark("server", 0, -7, -19);
	}

	// Механики успели вывести только две машины. Четыре бокса из разноцветного железа.
	// Пары ворот по центру каждого пролёта, у задней стенки верстаки, снаружи брошенный седан.
	private static void garages(Plan p, Plan.Ground g) {
		pad(p, -17, -7, 17, 12, STONE);
		Block[] colors = {CYAN_TERRACOTTA, RED_TERRACOTTA, LIGHT_GRAY_CONCRETE, GREEN_TERRACOTTA};
		for (int i = 0; i < 4; i++) {
			int x = i * 8 - 12;
			p.fill(x - 4, 0, -6, x + 4, 4, 4, BRICK);
			p.air(x - 3, 0, -5, x + 3, 3, 3);
			box(p, x - 2, 0, 4, x + 2, 3, 4, colors[i]);
			if (i == 1) p.air(x - 2, 0, 4, x + 2, 3, 4);
			else Parts.door(p, x, 0, 4, SPRUCE_DOOR, SOUTH, false);
			box(p, x - 4, 5, -7, x + 4, 5, 5, SNOW_BLOCK);
			point(p, "lamp" + i, x, 4, 4, REDSTONE_LAMP);
			tea(p, x - 2, 0, -4);
			p.set(x + 2, 0, -4, i % 2 == 0 ? SMITHING_TABLE : CRAFTING_TABLE);
			p.set(x + 2, 1, -4, FLOWER_POT);
		}
		vehicle(p, 5, 9, 6, RED_TERRACOTTA, false, false);
		p.chest(-10, 0, -2, Parts.barrel(WEST), Parts.loot("fuel"));
		p.mark("start", -4, 0, 6);
	}

	// У дворовой команды пропал вратарь. Деревянная коробка, красные ворота на синем льду.
	// Калитка с юга, скамейки запасных за дальним бортом.
	private static void rink(Plan p, Plan.Ground g) {
		pad(p, -16, -9, 16, 9, SNOW_BLOCK);
		box(p, -14, -1, -6, 14, -1, 6, PACKED_ICE);
		box(p, 0, -1, -6, 0, -1, 6, RED_CONCRETE);
		for (int s : new int[]{-1, 1}) {
			box(p, -15, 0, 7 * s, 15, 0, 7 * s, BIRCH_PLANKS);
			box(p, s * 15, 0, -7, s * 15, 0, 7, BIRCH_PLANKS);
			box(p, s * 15, 1, -7, s * 15, 3, 7, IRON_BARS);
			box(p, s * 13, 0, -2, s * 13, 1, 2, COBWEB);
			box(p, s * 12, 0, -2, s * 12, 2, -2, CRIMSON_FENCE);
			box(p, s * 12, 0, 2, s * 12, 2, 2, CRIMSON_FENCE);
			box(p, s * 12, 2, -2, s * 12, 2, 2, CRIMSON_FENCE);
			bench(p, s * 6, -8);
			p.set(s * 2, 0, -8, StoryInit.SNOWMAN);
		}
		p.set(13, 0, 0, StoryInit.SNOWMAN);
		p.air(-1, 0, 7, 1, 0, 7);
		p.set(-3, 0, 1, BLACK_CARPET);
		p.mark("start", 0, 0, 8);
	}

	// Двое детей убежали с качелей. На третьей паре цепей осталась красная доска.
	// Качели и лавка слева, справа у ограды машина.
	private static void swings(Plan p, Plan.Ground g) {
		pad(p, -14, -4, 14, 4, SNOW_BLOCK);
		for (int x : new int[]{-12, 0}) box(p, x, 0, -1, x, 4, -1, DARK_OAK_FENCE);
		p.fill(-12, 5, -1, 0, 5, -1, Parts.log(SPRUCE_LOG, Direction.Axis.X));
		for (int x = -10; x <= -2; x += 4) {
			for (int s : new int[]{-1, 1}) box(p, x + s, 2, -1, x + s, 4, -1, CHAIN);
			box(p, x - 1, 1, -1, x + 1, 1, -1, x == -2 ? CRIMSON_SLAB : SPRUCE_SLAB);
		}
		bench(p, -7, 3);
		box(p, 3, 0, -4, 14, 0, -4, SPRUCE_FENCE);
		vehicle(p, 6, 0, 5, LIGHT_BLUE_TERRACOTTA, false, false);
		p.mark("start", 0, 0, 4);
	}

	// Газетчица закрылась до боя курантов. Жёлтый киоск под снежной шапкой.
	// Окно выдачи к проспекту, боковая дверь и две кружки на одного.
	private static void kiosk(Plan p, Plan.Ground g) {
		pad(p, -7, -4, 7, 3, SNOW_BLOCK);
		booth(p, -1, -1);
		box(p, -3, 0, 1, 1, 0, 1, YELLOW_TERRACOTTA);
		Parts.door(p, -1, 0, 1, BIRCH_DOOR, SOUTH, false);
		p.set(-3, 1, 2, Parts.slab(SPRUCE_SLAB, true));
		for (int x = -4; x <= 2; x++) Parts.lights(p, x, 3, 3, SOUTH);
		bench(p, 5, 0);
		p.mark("start", -1, 0, 3);
	}

	// Колонна ушла на запад. Кабина слева, сзади брезент или пассажирский салон.
	private static void vehicle(Plan p, int x, int z, int length, Block paint, boolean truck, boolean bus) {
		int end = x + length - 1;
		box(p, x, 0, z, end, 0, z, BLACK_CONCRETE);
		box(p, x, 1, z - 1, end, 1, z + 1, paint);
		for (int s : new int[]{-1, 1}) {
			p.set(x + 1, 0, z + s, BLACK_CONCRETE);
			p.set(end - 1, 0, z + s, BLACK_CONCRETE);
			p.set(x, 1, z + s, bus ? SEA_LANTERN : SMOOTH_SANDSTONE);
			p.set(end, 1, z + s, RED_STAINED_GLASS);
		}
		if (!bus) box(p, x, 2, z - 1, x, 2, z + 1, SNOW);
		int front = bus ? x : x + 1;
		int back = truck ? x + 2 : end;
		box(p, front, 2, z - 1, back, 2, z + 1, LIGHT_BLUE_STAINED_GLASS);
		int roof = bus ? 4 : 3;
		if (bus) {
			box(p, front, 3, z - 1, back, 3, z + 1, LIGHT_BLUE_STAINED_GLASS);
			p.air(front + 1, 2, z, back - 1, 3, z);
			Parts.door(p, front + 1, 2, z - 1, IRON_DOOR, NORTH, false);
		}
		box(p, front, roof, z - 1, back, roof, z + 1, paint);
		box(p, front, roof + 1, z - 1, back, roof + 1, z + 1, SNOW);
		for (int i = front + 1; i < back; i++) {
			p.set(i, 2, z, Parts.stair(DARK_OAK_STAIRS, EAST));
			if ((i - front) % 3 == 0) {
				for (int s : new int[]{-1, 1}) box(p, i, 2, z + s, i, roof - 1, z + s, paint);
			}
		}
		if (truck) {
			box(p, x + 3, 2, z - 1, end, 3, z + 1, GREEN_TERRACOTTA);
			box(p, x + 3, 4, z - 1, end, 4, z + 1, GREEN_WOOL);
			box(p, x + 3, 5, z, end, 5, z, SNOW);
			p.air(x + 3, 2, z, end, 3, z);
			p.set(x + 3, 2, z, BARREL);
		}
	}

	// Семён велел держаться правее. Между тентами зажат автобус, у замыкающего фургона заперта дверь.
	// Справа по ходу на запад северная полоса. На южной только сугробы.
	private static void convoy(Plan p, Plan.Ground g) {
		pad(p, -22, -1, 22, 1, GRAY_CONCRETE);
		int[] lengths = {5, 6, 8, 5, 4, 5, 6};
		Block[] paints = {GREEN_TERRACOTTA, CYAN_TERRACOTTA, YELLOW_TERRACOTTA, BROWN_TERRACOTTA,
				GRAY_TERRACOTTA, GREEN_TERRACOTTA, WHITE_TERRACOTTA};
		int x = -22;
		for (int i = 0; i < lengths.length; i++) {
			int z = i == 1 || i == 4 || i == 6 ? -1 : 0;
			if (z < 0) pad(p, x, -2, x + lengths[i] - 1, -2, SNOW_BLOCK);
			vehicle(p, x, z, lengths[i], paints[i], i == 1 || i == 3 || i == 5, i == 2);
			p.mark("truck" + i, x, 1, z);
			x += lengths[i] + 1;
		}
		box(p, 19, 2, -2, 22, 4, 0, WHITE_TERRACOTTA);
		box(p, 19, 5, -2, 22, 5, 0, SNOW);
		p.air(19, 2, -1, 21, 3, -1);
		Parts.door(p, 22, 2, -1, IRON_DOOR, EAST, false);
		p.mark("knock", 22, 2, -1);
		p.mark("start", 23, 0, 0);
		for (int i = -22; i <= 22; i++) {
			for (int z = 3; z <= 5; z++) {
				p.set(i, 0, z, SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, 2 + Math.floorMod(i / 3 + z, 6)));
			}
		}
	}

	// Пост у реки остался без сменщика. Бетонные пролёты на парных быках, будка на консоли.
	// Сорок метров на восток, семь блоков проезда между перилами, шлагбаум у западного берега.
	private static void bridge(Plan p, Plan.Ground g) {
		p.glade(-20, -10, 19, 4, 32);
		p.cut(-20, 1, -4, 19, 6, 4);
		p.fill(-20, -1, -4, 19, 0, 4, CONCRETE);
		box(p, -20, 0, -3, 19, 0, 3, GRAY_CONCRETE);
		for (int x = -20; x <= 19; x++) {
			if (Math.floorMod(x, 5) < 2) p.set(x, 0, 0, WHITE_CONCRETE);
			for (int s : new int[]{-1, 1}) {
				p.set(x, 1, 4 * s, IRON_BARS);
				if (x % 5 == 0) p.set(x, 1, 4 * s, STONE_BRICK_WALL);
			}
		}
		for (int x : new int[]{-19, -7, 6, 18}) {
			p.fill(x - 1, -2, -4, x + 1, -2, 4, CONCRETE);
			for (int s : new int[]{-1, 1}) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int z = 1; z <= 2; z++) p.drop(x + dx, -3, z * s, STONE_BRICKS.defaultBlockState());
				}
				box(p, x, 1, 4 * s, x, 5, 4 * s, ANDESITE_WALL);
				box(p, x, 6, 2 * s, x, 6, 4 * s, POLISHED_ANDESITE);
				p.set(x, 5, 2 * s, SEA_LANTERN);
			}
		}
		p.cut(-18, 1, -10, -12, 6, -5);
		box(p, -18, -1, -10, -12, 0, -4, STONE_BRICKS);
		for (int x : new int[]{-17, -13}) p.drop(x, -2, -9, STONE_BRICKS.defaultBlockState());
		p.air(-16, 1, -4, -14, 1, -4);
		Plan hut = new Plan(p.random);
		booth(hut, 0, -7);
		arm(hut, 5, 3);
		p.merge(hut, -15, 1, 0);
		p.mark("start", -18, 1, 0);
	}
}
