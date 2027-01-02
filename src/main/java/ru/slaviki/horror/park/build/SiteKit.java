package ru.slaviki.horror.park.build;

import java.util.List;
import java.util.Map;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.build.Plan;

import static java.util.Map.entry;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.Rotation.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.RAIL_SHAPE;
import static ru.slaviki.horror.park.Place.*;
import static ru.slaviki.horror.story.build.Parts.*;

/** Промышленные площадки, горные базы и станция Седая. */
public final class SiteKit implements Kit {
	private static final Plan.Mix ROCK = Plan.Mix.of(STONE, 6, ANDESITE, 3, COBBLESTONE, 2);
	private static final Plan.Mix BRICK = Plan.Mix.of(BRICKS, 8, GRANITE, 2, POLISHED_GRANITE, 1);
	private static final Plan.Mix WOOD = Plan.Mix.of(SPRUCE_PLANKS, 7, STRIPPED_SPRUCE_WOOD, 2, DARK_OAK_PLANKS, 1);
	private static final Plan.Mix LIME = Plan.Mix.of(CALCITE, 5, DIORITE, 2, LIGHT_GRAY_CONCRETE, 1);
	private static final int[] SIDES = {-1, 1};

	private final Map<String, Draw> plans = Map.ofEntries(
			entry("site_shop", SiteKit::shop), entry("site_boxes", SiteKit::boxes),
			entry("site_fuel", SiteKit::fuel), entry("site_dispatch", SiteKit::dispatch),
			entry("site_smoke", SiteKit::smoke), entry("site_scrap", SiteKit::scrap),
			entry("site_yard", (p, g) -> fence(p, false)), entry("site_wire", (p, g) -> fence(p, true)),
			entry("site_chalet", SiteKit::chalet), entry("site_rental", SiteKit::rental),
			entry("site_guest", (p, g) -> trailer(p, g, 0)), entry("site_lift", SiteKit::lift),
			entry("site_peak", SiteKit::peak), entry("site_mill", SiteKit::mill),
			entry("site_logs", SiteKit::logs), entry("site_kiln", SiteKit::kiln),
			entry("site_clerk", SiteKit::clerk), entry("site_shift", (p, g) -> trailer(p, g, 1)),
			entry("site_west", (p, g) -> dish(p, 0)), entry("site_east", (p, g) -> dish(p, 1)),
			entry("site_radio", SiteKit::radio), entry("site_diesel", SiteKit::diesel),
			entry("site_guard", SiteKit::guard), entry("site_shelter", (p, g) -> bunker(p, g, false)),
			entry("site_hall", SiteKit::hall), entry("site_train", SiteKit::train),
			entry("site_portal", (p, g) -> tracks(p, true)), entry("site_points", (p, g) -> tracks(p, false)),
			entry("site_depot", SiteKit::depot), entry("site_water", SiteKit::water),
			entry("site_pit", SiteKit::pit), entry("site_crusher", SiteKit::crusher),
			entry("site_powder", (p, g) -> bunker(p, g, true)), entry("site_blast", (p, g) -> trailer(p, g, 2)));

	@Override
	public Map<String, Draw> draws() {
		return plans;
	}

	private static Lot corner(String name, int i) {
		return lot(name, i == 0 || i == 3 ? 24 : -24, i < 2 ? 24 : -24, Rotation.values()[i]);
	}

	private static Lot lot(String name, int x, int z, Rotation turn) {
		return new Lot("site_" + name, x, z, turn);
	}

	@Override
	public Map<Place, List<Lot>> lots() {
		return Map.of(
				AUTOBASE, List.of(lot("shop", -20, -17, NONE), lot("boxes", 19, -15, NONE),
						lot("fuel", -29, 18, CLOCKWISE_180), lot("dispatch", -10, 15, CLOCKWISE_180),
						lot("smoke", 10, 12, CLOCKWISE_180), lot("scrap", 29, 18, CLOCKWISE_180),
						corner("yard", 0), corner("yard", 1), corner("yard", 2), corner("yard", 3)),
				SNEZHINKA, List.of(lot("chalet", -12, -20, NONE), lot("rental", 12, -13, NONE),
						lot("guest", -24, 14, CLOCKWISE_180), lot("guest", -5, 18, CLOCKWISE_180),
						lot("guest", 13, 13, CLOCKWISE_180), lot("lift", 34, 0, NONE)),
				VERSHINA, List.of(lot("peak", 0, -3, NONE)),
				LESOPILKA, List.of(lot("mill", -9, -16, NONE), lot("kiln", 23, -14, NONE),
						lot("logs", -26, 16, CLOCKWISE_180), lot("clerk", 2, 14, CLOCKWISE_180),
						lot("shift", 22, 18, CLOCKWISE_180)),
				RADAR, List.of(lot("west", -21, -19, NONE), lot("east", 21, -19, NONE),
						lot("radio", -24, 16, CLOCKWISE_180), lot("shelter", 1, 18, CLOCKWISE_180),
						lot("diesel", 25, 15, CLOCKWISE_180), lot("guard", 16, 35, CLOCKWISE_180),
						corner("wire", 0), corner("wire", 1), corner("wire", 2), corner("wire", 3)),
				STANCIYA, List.of(lot("hall", 0, 23, NONE), lot("train", 0, -7, NONE),
						lot("portal", -45, -7, NONE), lot("points", 45, -7, NONE),
						lot("depot", -27, -41, NONE), lot("water", 12, -32, NONE)),
				KARIER, List.of(lot("pit", -10, -10, NONE), lot("crusher", 26, -11, NONE),
						lot("powder", -19, 31, CLOCKWISE_180), lot("blast", 12, 28, CLOCKWISE_180)));
	}

	private static Street road(int x, int z, int endX, int endZ, int width) {
		return new Street(x, z, endX, endZ, width, width >= 6);
	}

	@Override
	public Map<Place, List<Street>> streets() {
		return Map.of(
				AUTOBASE, List.of(road(-53, 0, 52, 0, 7), road(0, 0, 0, 51, 5)),
				SNEZHINKA, List.of(road(-44, 0, 23, 0, 5), road(23, 0, 23, 23, 3), road(23, 23, 34, 23, 3)),
				VERSHINA, List.of(road(-24, 16, 20, 16, 3), road(0, 16, 0, 30, 3)),
				LESOPILKA, List.of(road(-46, 0, 45, 0, 5), road(-9, 0, -9, 36, 3)),
				RADAR, List.of(road(-42, 0, 41, 0, 5), road(-12, 0, -12, 33, 3), road(-12, 33, 0, 33, 3), road(0, 33, 0, 55, 5)),
				STANCIYA, List.of(road(-62, 40, 63, 40, 7), road(0, 40, 0, 75, 7), road(29, 40, 29, 21, 5), road(29, 21, 58, 21, 5),
						road(-60, -22, 29, -22, 3), road(-60, -22, -60, -46, 3)),
				KARIER, List.of(road(-42, 17, 39, 17, 5), road(27, 17, 27, 3, 5), road(-2, 17, -2, 45, 3)));
	}

	private static void fill(Plan p, int x, int y, int z, int a, int b, int c, Block block) {
		p.fill(x, y, z, a, b, c, block.defaultBlockState());
	}

	private static void base(Plan p, int x, int z, int a, int c, Block floor) {
		p.glade(x, z, a, c, 32);
		p.cut(x, 0, z, a, 3, c);
		for (int i = x; i <= a; i++) {
			for (int j = z; j <= c; j++) p.drop(i, -1, j, floor.defaultBlockState());
		}
	}

	private static void lamp(Plan p, int n, int x, int y, int z) {
		p.set(x, y, z, REDSTONE_LAMP);
		p.mark("lamp"+n, x, y, z);
	}

	private static void lever(Plan p, String mark, int x, int y, int z) {
		p.set(x, y, z, LEVER.defaultBlockState().setValue(ATTACH_FACE, AttachFace.FLOOR));
		p.mark(mark, x, y, z);
	}

	// Стол на одного. Вторую чашку каждый раз ставили по другую сторону книги.
	private static void desk(Plan p, int x, int y, int z) {
		p.set(x, y, z, barrel(SOUTH));
		p.set(x + 1, y, z, facing(LECTERN, SOUTH));
		p.set(x + 2, y, z, CRAFTING_TABLE);
		for (int i : SIDES) p.set(x + 1 + i, y + 1, z, FLOWER_POT);
		p.set(x + 1, y, z + 2, stair(SPRUCE_STAIRS, SOUTH));
	}

	// Общий сруб или кирпичная секция. Скаты вдоль фасада, под коньком чердак.
	// План: дверь с юга, окна между стойками, справа печная труба, снаружи козырёк.
	private static void house(Plan p, Plan.Ground g, int w, int d, int h, Plan.Mix wall, boolean warm) {
		base(p, -w - 1, -d - 1, w + 1, d + 1, STONE_BRICKS);
		Block beam = wall == WOOD ? SPRUCE_LOG : POLISHED_ANDESITE;
		Block roof = warm ? DARK_OAK_PLANKS : DEEPSLATE_TILES;
		fill(p, -w, 0, -d, w, 0, d, wall == WOOD ? SPRUCE_PLANKS : STONE_BRICKS);
		for (int s : SIDES) {
			p.fill(-w, 1, s * d, w, h, s * d, wall);
			p.fill(s * w, 1, -d, s * w, h, d, wall);
			for (int x = -w; x <= w; x++) {
				if (Math.abs(x) == w || Math.abs(x) % 5 == 1) {
					fill(p, x, 1, s * d, x, h, s * d, beam);
				} else if (Math.abs(x) % 5 >= 2 && Math.abs(x) < w - 1) {
					fill(p, x, 2, s * d, x, 3, s * d, GLASS_PANE);
					p.set(x, 1, s * (d + 1), SPRUCE_PLANKS);
					p.set(x, 2, s * (d + 1), SNOW);
					p.set(x, 4, s * (d + 1), bracket(SPRUCE_STAIRS, s == 1 ? NORTH : SOUTH));
					if (!warm && x < 0) p.set(x, 2, s * (d + 1), SPRUCE_TRAPDOOR.defaultBlockState()
							.setValue(OPEN, true).setValue(HORIZONTAL_FACING, s == 1 ? SOUTH : NORTH));
				}
			}
			for (int z = -d + 2; z <= d - 2; z += 4) {
				fill(p, s * w, 2, z, s * w, 3, z + 1, GLASS_PANE);
				fill(p, s * w, 1, z - 1, s * w, h, z - 1, beam);
			}
		}
		for (int z = -d - 1; z <= d + 1; z++) {
			int top = h + 1 + (d + 1 - Math.abs(z)) / (wall == WOOD ? 1 : 2);
			fill(p, -w - 1, top, z, w + 1, top, z, roof);
			if (top > h + 1) fill(p, -w - 1, top - 1, z, w + 1, top - 1, z, roof);
			fill(p, -w - 1, top + 1, z, w + 1, top + 1, z, SNOW);
			if (top > h + 1) for (int s : SIDES) p.fill(s * w, h + 1, z, s * w, top - 1, z, wall);
		}
		int chimney = h + 3 + d / (wall == WOOD ? 1 : 2);
		fill(p, w - 2, h, -2, w - 2, chimney, -2, BRICKS);
		p.set(w - 2, chimney + 1, -2, BRICK_WALL);
		door(p, 0, 1, d, SPRUCE_DOOR, SOUTH, false);
		fill(p, -1, 4, d + 1, 1, 4, d + 2, roof);
		fill(p, -1, 5, h == 4 ? d + 2 : d + 1, 1, 5, d + 2, SNOW);
		for (int x = -w; x <= w; x++) {
			if (warm) lights(p, x, h, d + 1, SOUTH);
			else garland(p, x, h, d + 1, SOUTH);
		}
		for (int s : SIDES) {
			p.set(s * w, h, d + 1, PACKED_ICE);
			p.set(s * w, h - 1, d + 1, ICE);
		}
		lamp(p, 0, 0, 3, d);
		if (warm) {
			p.set(2, 1, d - 1, BOOKSHELF);
			p.set(2, 2, d - 1, CANDLE.defaultBlockState().setValue(LIT, true));
		}
		steps(p, (x, z) -> z == d + 1 ? 0 : g.at(x, z), 0, 1, d + 1, SOUTH, 1, SPRUCE_STAIRS, STONE_BRICKS);
	}

	// Бортко бросил ремонт на полпути. Красный цех с поднятыми секциями ворот.
	// План: слева Буран, посредине яма со скобами, справа плуг, запчасти по стенам.
	private static void shop(Plan p, Plan.Ground g) {
		house(p, g, 12, 8, 7, BRICK, false);
		for (int s : SIDES) {
			int x = 7 * s;
			p.air(x - 2, 1, 8, x + 2, 5, 9);
			fill(p, x - 2, 6, 8, x + 2, 6, 8, CYAN_TERRACOTTA);
			fill(p, x - 2, 6, 3, x + 2, 6, 7, IRON_TRAPDOOR);
			fill(p, x - 2, 0, 9, x + 2, 0, 9, STONE_BRICKS);
			p.fill(x - 2, 0, 10, x + 2, 0, 10, stair(STONE_BRICK_STAIRS, NORTH));
			p.mark(s < 0 ? "buran" : "plow", x, 1, 2);
			fill(p, x - 2, 1, -7, x + 2, 1, -7, SMOOTH_STONE);
			p.set(x, 2, -7, ANVIL);
			p.set(x - 2, 2, -7, FLOWER_POT);
			p.set(x + 2, 2, -7, FLOWER_POT);
		}
		p.cut(-2, -3, -5, 2, 0, 4);
		p.fill(-2, -3, -5, 2, 0, 4, ROCK);
		p.air(-1, -2, -4, 1, 0, 3);
		ladder(p, 0, -2, 0, 3, NORTH);
		p.set(-2, -1, 0, SEA_LANTERN);
		p.set(-10, 1, -5, barrel(SOUTH));
		p.set(-10, 2, -5, END_ROD);
		p.mark("plug", -10, 2, -5);
		p.set(11, 1, 1, CAULDRON);
		p.mark("hose", 11, 1, 1);
		p.set(3, 1, -7, BLACK_WOOL);
		p.mark("belt", 3, 1, -7);
		p.chest(-11, 1, 4, barrel(EAST), loot("fuel"));
	}

	// Три бокса двух шофёров. У крайнего выломана створка, крыша из тёмного шифера.
	// План: перегородки между машинами, в торцах верстаки и запасные колёса.
	private static void boxes(Plan p, Plan.Ground g) {
		house(p, g, 12, 6, 5, LIME, false);
		for (int s : SIDES) p.fill(s * 4, 1, -5, s * 4, 5, 5, BRICK);
		for (int x = -8; x <= 8; x += 8) {
			fill(p, x - 2, 1, 6, x + 2, 4, 6, x == 8 ? OXIDIZED_COPPER : CYAN_TERRACOTTA);
			p.air(x - 2, 1, 7, x + 2, 3, 7);
			if (x == 8) p.air(x, 1, 6, x + 2, 3, 6);
			else door(p, x, 1, 6, DARK_OAK_DOOR, SOUTH, false);
			p.set(x - 2, 1, -5, SMITHING_TABLE);
			for (int i : SIDES) p.set(x + i, 1, -5, BLACK_CONCRETE);
			p.set(x, 2, -5, IRON_TRAPDOOR);
			lamp(p, x / 8 + 1, x, 5, 6);
			if (x != 0) p.set(x, 0, 7, stair(STONE_BRICK_STAIRS, NORTH));
		}
	}

	// Кассирша закрыла окошко, пистолеты остались снаружи. Полосатый навес на двух ногах.
	// План: касса на севере, перед ней два островка, между ними проезд.
	private static void fuel(Plan p, Plan.Ground g) {
		base(p, -9, -9, 9, 9, SMOOTH_STONE);
		Plan kiosk = new Plan(p.random);
		house(kiosk, (x, z) -> 0, 5, 3, 4, LIME, true);
		desk(kiosk, -4, 1, -2);
		kiosk.chest(-4, 1, 2, barrel(EAST), loot("fuel"));
		p.merge(kiosk, 0, 0, -5);
		fill(p, -9, 6, 1, 9, 6, 9, WHITE_CONCRETE);
		fill(p, -9, 7, 1, 9, 7, 9, RED_TERRACOTTA);
		fill(p, -9, 8, 1, 9, 8, 9, SNOW);
		for (int s : SIDES) {
			int x = s * 5;
			fill(p, x - 1, 0, 3, x + 1, 0, 7, STONE_BRICKS);
			fill(p, x, 1, 4, x, 5, 4, IRON_BLOCK);
			p.set(x, 1, 6, RED_CONCRETE);
			p.set(x, 2, 6, OBSERVER.defaultBlockState().setValue(FACING, SOUTH));
			p.set(x, 3, 6, SMOOTH_STONE_SLAB);
			p.set(x + s, 1, 6, CHAIN);
			p.set(x + s, 2, 6, TRIPWIRE_HOOK.defaultBlockState().setValue(HORIZONTAL_FACING, s > 0 ? EAST : WEST));
			if (s > 0) {
				// правая колонка живая, в ней полный бак; левую чинят ночью
				p.set(x, 1, 6, ru.slaviki.horror.ride.Pumps.BLOCK);
				p.air(x, 2, 6, x, 3, 6);
			}
			p.mark(s < 0 ? "pump0" : "pump1", x, s < 0 ? 2 : 1, 6);
			fill(p, x, 6, 5, x, 6, 7, SEA_LANTERN);
		}
	}

	// Диспетчер запер журнал, ключи остались на виду. Белая будка с радиоантенной.
	// План: слева журнал, справа щит с двумя крючками, у двери мокрый коврик.
	private static void dispatch(Plan p, Plan.Ground g) {
		house(p, g, 5, 4, 4, LIME, true);
		desk(p, -4, 1, -3);
		fill(p, 2, 1, -3, 4, 3, -3, STRIPPED_OAK_WOOD);
		for (int x : new int[]{2, 4}) p.set(x, 2, -2, facing(TRIPWIRE_HOOK, SOUTH));
		p.mark("keys", 3, 2, -3);
		rug(p, -1, 2, 1, 3, 1, GRAY_CARPET, CYAN_CARPET);
		fill(p, -3, 7, 0, -3, 11, 0, IRON_BARS);
		p.set(-3, 12, 0, REDSTONE_TORCH);
	}

	// Водители ушли на смену. У навеса из досок две пепельницы и одна лавка.
	// План: глухой задник, скамья поперёк, открытый вход.
	private static void smoke(Plan p, Plan.Ground g) {
		base(p, -4, -3, 4, 3, ANDESITE);
		p.fill(-3, 0, -2, 3, 3, -2, WOOD);
		for (int s : SIDES) {
			fill(p, s * 3, 0, 2, s * 3, 3, 2, SPRUCE_FENCE);
			p.set(s * 3, 0, 0, CAULDRON);
		}
		p.fill(-2, 0, -1, 2, 0, -1, stair(SPRUCE_STAIRS, NORTH));
		fill(p, -4, 4, -3, 4, 4, 3, DARK_OAK_PLANKS);
		fill(p, -4, 5, -3, 4, 5, 3, SNOW);
		lamp(p, 0, 0, 3, -2);
		p.mark("start", 0, 0, 3);
	}

	// Слесарь снял моторы. Два ржавых остова под открытым небом, эстакада на бетонных быках.
	// План: кузова по краям, посередине две полосы с заездом с юга.
	private static void scrap(Plan p, Plan.Ground g) {
		base(p, -9, -7, 9, 8, ANDESITE);
		for (int s : SIDES) {
			int x = s * 7;
			for (int z : new int[]{-4, 1}) {
				for (int i : SIDES) p.set(x + i, 0, z, BLACK_CONCRETE);
				fill(p, s * 2, 0, z, s * 2, 2, z, STONE_BRICKS);
			}
			fill(p, x - 1, 1, -5, x + 1, 1, 2, s < 0 ? TERRACOTTA : WEATHERED_COPPER);
			for (int i : SIDES) fill(p, x + i, 2, -3, x + i, 2, 0, IRON_BARS);
			fill(p, x - 1, 3, -3, x + 1, 3, 0, OXIDIZED_CUT_COPPER_SLAB);
			p.set(x, 2, -2, SPRUCE_STAIRS);
			fill(p, s * 2, 2, -6, s * 2, 2, 3, SMOOTH_STONE);
			for (int j = 0; j < 3; j++) {
				fill(p, s * 2, -1, 6 - j, s * 2, j - 1, 6 - j, STONE);
				p.set(s * 2, j, 6 - j, stair(STONE_BRICK_STAIRS, NORTH));
			}
		}
		p.mark("start", 0, 0, 7);
		// Под навесом остались две канистры на одного механика.
		base(p, -5, -15, 4, -9, COARSE_DIRT);
		p.fill(-4, 0, -14, 3, 3, -14, WOOD);
		for (int x : new int[]{-4, 3}) {
			p.fill(x, 0, -14, x, 3, -12, WOOD);
			fill(p, x, 0, -10, x, 3, -10, SPRUCE_FENCE);
			p.set(x < 0 ? -3 : 2, 0, -13, BARREL);
		}
		fill(p, -5, 4, -15, 4, 4, -9, SPRUCE_PLANKS);
		fill(p, -5, 5, -15, 4, 5, -9, SNOW);
	}

	// Караул бросил обе проходные. В бетонных пролётах сетка, наверху рваная проволока.
	// План: створки отведены вдоль ограды, по краям короткие возвраты.
	private static void fence(Plan p, boolean wire) {
		p.glade(-19, -19, 20, 20, 24);
		for (int i = -19; i <= 20; i++) {
			for (int side : SIDES) {
				int x = side > 0 ? i : 20;
				int z = side > 0 ? 20 : i;
				boolean post = i % 5 == 0 || i == -19;
				p.drop(x, 0, z, STONE_BRICKS.defaultBlockState());
				fill(p, x, 1, z, x, post ? 3 : 2, z, post ? POLISHED_ANDESITE : wire ? IRON_BARS : SPRUCE_PLANKS);
				if (wire) p.set(x, 3, z, i % 6 == 0 ? COBWEB : IRON_BARS);
				if (post && i % 10 == 0) fill(p, x, 4, z, x, 6, z, SPRUCE_FENCE);
				if (i >= -10) p.set(x, 7, z, log(CHAIN, side > 0 ? Axis.X : Axis.Z));
			}
		}
		fill(p, -19, 1, 19, -16, 2, 19, IRON_BARS);
		fill(p, 19, 1, -19, 19, 2, -16, IRON_BARS);
		lamp(p, 0, -19, 4, 20);
		lamp(p, 1, 20, 4, -19);
		p.mark("start", -20, 0, 20);
	}

	// Инструктор оставил огонь и два бокала. Крутой еловый фронтон, камин из булыжника.
	// План: слева бар со стойкой, справа очаг и кресла, у окна ёлка.
	private static void chalet(Plan p, Plan.Ground g) {
		house(p, g, 9, 7, 5, WOOD, true);
		fill(p, -8, 1, -6, -3, 3, -6, BOOKSHELF);
		fill(p, -8, 1, -3, -3, 1, -3, DARK_OAK_PLANKS);
		for (int x : new int[]{-7, -4}) {
			p.set(x, 2, -3, FLOWER_POT);
			p.set(x, 1, -1, stair(SPRUCE_STAIRS, SOUTH));
		}
		p.chest(-8, 1, -5, barrel(SOUTH), loot("hut"));
		p.fill(6, 1, -3, 8, 5, -1, ROCK);
		p.air(6, 1, -2, 6, 2, -2);
		p.set(6, 1, -2, CAMPFIRE);
		p.set(5, 1, -2, IRON_BARS);
		for (int z : new int[]{-4, 0}) p.set(3, 1, z, stair(DARK_OAK_STAIRS, WEST));
		rug(p, -2, -3, 2, 3, 1, RED_CARPET, BROWN_CARPET, RED_CARPET);
		tree(p, -7, 1, 5);
		base(p, -9, 9, 9, 11, STONE_BRICKS);
		fill(p, -9, 0, 8, 9, 0, 11, SPRUCE_PLANKS);
		fill(p, -10, 5, 9, 10, 5, 12, DARK_OAK_PLANKS);
		fill(p, -10, 6, 9, 10, 6, 12, SNOW);
		for (int s : SIDES) {
			for (int x : new int[]{2, 9}) fill(p, s * x, 1, 11, s * x, 4, 11, SPRUCE_LOG);
			fill(p, s * 3, 1, 11, s * 8, 1, 11, SPRUCE_FENCE);
			p.fill(s * 4, 1, 9, s * 7, 1, 9, stair(SPRUCE_STAIRS, NORTH));
			fill(p, s * 9, 1, 8, s * 9, 1, 10, SPRUCE_FENCE);
		}
		for (int x = -9; x <= 9; x++) lights(p, x, 5, 13, SOUTH);
		steps(p, g, 0, 1, 12, SOUTH, 1, SPRUCE_STAIRS, STONE_BRICKS);
		well(p);
	}

	// У смотрителя замёрз ворот. Два ведра у каменного сруба под еловым навесом.
	// План: колодец в западном дворе шале, дрова под стеной, проход к веранде.
	private static void well(Plan p) {
		base(p, -20, -5, -11, 8, COARSE_DIRT);
		for (int s : SIDES) {
			fill(p, -16 + s, 0, 0, -16 + s, 0, 2, COBBLESTONE);
			fill(p, -17, 0, 1 + s, -15, 0, 1 + s, COBBLESTONE);
			fill(p, -16 + 2 * s, 0, 1, -16 + 2 * s, 4, 1, SPRUCE_LOG);
			p.set(-16 + s, 0, 3, CAULDRON);
		}
		p.set(-16, -1, 1, PACKED_ICE);
		p.fill(-17, 2, 1, -15, 2, 1, log(OAK_LOG, Axis.X));
		p.set(-16, 1, 1, CHAIN);
		for (int z = -1; z <= 3; z++) {
			int y = 6 - Math.abs(z - 1);
			fill(p, -19, y - 1, z, -13, y, z, SPRUCE_PLANKS);
			fill(p, -19, y + 1, z, -13, y + 1, z, SNOW);
		}
		p.fill(-11, 0, -4, -11, 1, 3, log(SPRUCE_LOG, Axis.Z));
		fill(p, -11, 2, -4, -11, 2, 3, SNOW);
		fill(p, -20, 0, -5, -20, 0, 6, SPRUCE_FENCE);
	}

	// Хозяин унёс ботинки. Синий щит проката под низкой деревянной крышей.
	// План: верстак слева, пять лыж на две пары справа, скамья у окна.
	private static void rental(Plan p, Plan.Ground g) {
		house(p, g, 6, 5, 4, WOOD, false);
		desk(p, -5, 1, -4);
		fill(p, -3, 4, 5, 3, 4, 5, BLUE_TERRACOTTA);
		for (int z = -4; z <= 0; z++) {
			fill(p, 5, 1, z, 5, 3, z, z % 2 == 0 ? RED_NETHER_BRICK_WALL : DIORITE_WALL);
			p.set(4, 1, z, SPRUCE_TRAPDOOR);
		}
		p.fill(-5, 1, 3, -2, 1, 3, stair(SPRUCE_STAIRS, SOUTH));
	}

	// В вагончиках ночевали лыжники, лесорубы и подрывник. Тонкая жесть, цветной пояс, печка.
	// План: две койки и три тумбы слева, справа рабочий угол со следом последней смены.
	private static void trailer(Plan p, Plan.Ground g, int use) {
		house(p, g, 6, 3, 4, LIME, use == 0);
		for (int s : SIDES) {
			fill(p, -6, 4, 3 * s, 6, 4, 3 * s, use == 0 ? CYAN_CONCRETE : use == 1 ? GREEN_TERRACOTTA : ORANGE_TERRACOTTA);
			bed(p, -5, 1, 2 * s, WEST, s > 0 ? RED_BED : GRAY_BED);
			p.set(-3, 1, s * 2, barrel(SOUTH));
			for (int x : new int[]{-4, 4}) p.set(x, 0, 4 * s, BLACK_CONCRETE);
		}
		p.set(-5, 1, 0, barrel(EAST));
		p.set(4, 1, -2, furnace(SOUTH));
		fill(p, 4, 2, -2, 4, 3, -2, COBBLESTONE_WALL);
		p.set(5, 1, 1, use == 0 ? JUKEBOX : use == 1 ? STONECUTTER : CARTOGRAPHY_TABLE);
		p.set(5, 2, 1, use == 0 ? FLOWER_POT : use == 1 ? POTTED_SPRUCE_SAPLING : REDSTONE_TORCH);
		rug(p, -2, 0, 1, 1, 1, BROWN_CARPET, GRAY_CARPET);
	}

	// У канатчика замёрз тормоз. Две нитки кресел над насыпью, красная будка у старта.
	// План: слева спуск на юг и финишная арка, справа подъёмник, лестница на тыльной стене.
	private static void lift(Plan p, Plan.Ground g) {
		base(p, -8, -22, 8, 21, STONE);
		for (int z = -21; z <= 20; z++) {
			int y = Math.min(12, (20 - z) / 3);
			p.fill(-8, -1, z, 0, y - 1, z, ROCK);
			fill(p, -8, y, z, 0, y, z, SNOW_BLOCK);
			if (z % 6 == 0) for (int x : new int[]{-8, 0}) {
				fill(p, x, y + 1, z, x, y + 2, z, SPRUCE_FENCE);
				p.set(x, y + 3, z, x < 0 ? BLUE_WOOL : RED_WOOL);
			}
			if (z < -19 || z > 19) continue;
			if (z == -19 || z == -7 || z == 5 || z == 19) {
				fill(p, 4, 0, z, 4, y + 5, z, STONE_BRICKS);
				fill(p, 1, y + 5, z, 7, y + 5, z, IRON_BLOCK);
				for (int x : new int[]{1, 7}) p.set(x, y + 4, z, BLACK_CONCRETE);
			}
			for (int x : new int[]{1, 7}) {
				if (p.empty(x, y + 4, z)) p.set(x, y + 4, z, log(CHAIN, Axis.Z));
				if ((20 - z) % 3 == 0 && z >= -16 && z < 19) p.set(x, y + 3, z, CHAIN);
				if ((z + x) % 10 == 0 && z != -7 && Math.abs(z) < 19) {
					fill(p, x, y + 2, z, x, y + 3, z, CHAIN);
					p.set(x, y + 1, z, stair(DARK_OAK_STAIRS, x == 1 ? SOUTH : NORTH));
					p.set(x + 1, y + 1, z, stair(DARK_OAK_STAIRS, x == 1 ? SOUTH : NORTH));
				}
			}
		}
		for (int z : new int[]{-19, 19}) {
			p.fill(1, z < 0 ? 16 : 4, z, 7, z < 0 ? 16 : 4, z, log(CHAIN, Axis.X));
		}
		fill(p, -7, 13, -21, -2, 16, -17, RED_TERRACOTTA);
		p.air(-6, 13, -20, -3, 15, -18);
		fill(p, -6, 14, -17, -3, 15, -17, GLASS);
		door(p, -4, 13, -17, SPRUCE_DOOR, SOUTH, false);
		fill(p, -8, 17, -22, -1, 17, -16, SPRUCE_PLANKS);
		fill(p, -8, 18, -22, -1, 18, -16, SNOW);
		ladder(p, -4, 0, 12, -22, NORTH);
		door(p, -4, 13, -21, SPRUCE_DOOR, NORTH, false);
		p.set(-6, 13, -19, barrel(EAST));
		p.set(-6, 14, -19, FLOWER_POT);
		p.set(-3, 13, -19, CAULDRON);
		lamp(p, 0, -4, 16, -17);
		for (int x : new int[]{-8, 0}) fill(p, x, 1, 19, x, 5, 19, SPRUCE_LOG);
		fill(p, -8, 5, 19, 0, 5, 19, RED_CONCRETE);
		for (int x = -7; x < 0; x++) lights(p, x, 5, 20, SOUTH);
		p.mark("start_line", -4, 13, -16);
		p.mark("finish_line", -4, 1, 19);
		p.mark("start", -4, 0, 21);
	}

	// Метеорологи протоптали ход под снегом. Белый купол и дом на растяжках над скальным цоколем.
	// План: обсерватория на западе, спальня на востоке, приборный двор перед переходом.
	private static void peak(Plan p, Plan.Ground g) {
		base(p, -20, -14, 20, 14, ANDESITE);
		for (int x = -20; x <= 20; x++) {
			for (int z = -14; z <= 12; z++) {
				int y = Math.min(3, Math.min(21 - Math.abs(x), 13 - z));
				p.fill(x, 0, z, x, y - 1, z, ROCK);
				p.set(x, y, z, SNOW);
			}
		}
		for (int s : SIDES) {
			Plan room = new Plan(p.random);
			house(room, (x, z) -> 0, 6, 5, 4, s < 0 ? LIME : WOOD, true);
			desk(room, -4, 1, -4);
			if (s > 0) {
				bed(room, 5, 1, 3, SOUTH, BLUE_BED);
				tree(room, -4, 1, 3);
			} else {
				room.air(-7, 5, -6, 7, 13, 6);
				fill(room, -6, 5, -5, 6, 5, 5, SMOOTH_STONE);
				for (int y = 0; y <= 6; y++) {
					for (int x = -6; x <= 6; x++) for (int z = -5; z <= 5; z++) {
						int r = x * x + y * y + z * z;
						if (r >= 23 && r <= 36) room.set(x, 6 + y, z, x == 0 && z <= 0 ? TINTED_GLASS : WHITE_CONCRETE);
					}
				}
				room.air(-1, 5, -1, 1, 5, 1);
				fill(room, 0, 1, 0, 0, 7, 0, IRON_BLOCK);
				strut(room, 0, 7, 0, 0, 9, -3, BLACK_CONCRETE.defaultBlockState());
			}
			room.air(-s * 6, 1, 0, -s * 6, 3, 0);
			room.air(-s * 7, 1, 0, -s * 7, 3, 0);
			lamp(room, s > 0 ? 1 : 0, 0, 3, 5);
			if (s > 0) room.marks.remove("lamp0");
			p.merge(room, 10 * s, 3, -5);
		}
		fill(p, -3, 3, -7, 3, 7, -3, SNOW_BLOCK);
		p.air(-3, 4, -6, 3, 6, -4);
		p.set(0, 7, -5, SEA_LANTERN);
		for (int s : SIDES) {
			strut(p, 19, 2, -5 + s * 8, 16, 8, -5 + s * 4, CHAIN.defaultBlockState());
			p.drop(19, 2, -5 + s * 8, STONE_BRICKS.defaultBlockState());
			fill(p, s * 10 - 1, 2, 10, s * 10 + 1, 2, 10, STONE);
		}
		fill(p, -6, 3, 4, 6, 3, 9, SPRUCE_PLANKS);
		fill(p, -5, 4, 5, -5, 7, 5, IRON_BARS);
		fill(p, -6, 8, 5, -4, 8, 5, RED_WOOL);
		p.mark("vane", -5, 8, 5);
		p.set(-3, 4, 5, JUKEBOX);
		p.mark("barograph", -3, 4, 5);
		p.set(4, 4, 5, LODESTONE);
		p.mark("balloon", 4, 5, 5);
		p.set(1, 4, 5, LECTERN);
		p.mark("panel", 1, 4, 5);
		fill(p, -17, 3, 6, -17, 22, 6, IRON_BARS);
		for (int y = 6; y <= 21; y += 5) fill(p, -18, y, 6, -16, y, 6, RED_CONCRETE);
		// Два повторителя замедляют обратную связь, чтобы факел не выгорал.
		fill(p, -19, 22, 4, -15, 22, 8, RED_TERRACOTTA);
		p.set(-17, 23, 5, IRON_BLOCK);
		p.set(-18, 23, 5, facing(REDSTONE_WALL_TORCH, WEST));
		var wire = REDSTONE_WIRE.defaultBlockState();
		p.set(-18, 23, 6, facing(REPEATER, NORTH).setValue(RepeaterBlock.DELAY, 4));
		p.set(-18, 23, 7, wire.setValue(RedStoneWireBlock.NORTH, RedstoneSide.SIDE).setValue(RedStoneWireBlock.EAST, RedstoneSide.SIDE));
		p.set(-17, 23, 7, facing(REPEATER, WEST).setValue(RepeaterBlock.DELAY, 4));
		p.set(-16, 23, 7, wire.setValue(RedStoneWireBlock.WEST, RedstoneSide.SIDE).setValue(RedStoneWireBlock.NORTH, RedstoneSide.SIDE));
		p.set(-16, 23, 6, wire.setValue(RedStoneWireBlock.NORTH, RedstoneSide.SIDE).setValue(RedStoneWireBlock.SOUTH, RedstoneSide.SIDE));
		p.set(-16, 23, 5, wire.setValue(RedStoneWireBlock.SOUTH, RedstoneSide.SIDE).setValue(RedStoneWireBlock.WEST, RedstoneSide.SIDE));
		p.set(-18, 24, 5, REDSTONE_LAMP);
		for (int side : SIDES) {
			fill(p, -19, 23, 6 + 2 * side, -15, 24, 6 + 2 * side, RED_STAINED_GLASS);
			fill(p, -17 + 2 * side, 23, 5, -17 + 2 * side, 24, 7, RED_STAINED_GLASS);
		}
		fill(p, -19, 25, 4, -15, 25, 8, SMOOTH_STONE);
		fill(p, -19, 26, 4, -15, 26, 8, SNOW);
		for (int i = 0; i < 4; i++) p.fill(-2, i, 13 - i, 2, i, 13 - i, stair(STONE_BRICK_STAIRS, NORTH));
		p.mark("start", 0, 0, 14);
	}

	// Рамщик выбежал из цеха, бревно так и зажато. Длинный дощатый ангар с верхним светом.
	// План: подача с запада, пильная рама в центре, готовая доска на востоке.
	private static void mill(Plan p, Plan.Ground g) {
		house(p, g, 17, 7, 6, WOOD, false);
		fill(p, -12, 14, 0, 12, 15, 0, GLASS);
		fill(p, -13, 16, -1, 13, 16, 1, DEEPSLATE_TILES);
		fill(p, -13, 17, -1, 13, 17, 1, SNOW);
		for (int x = -16; x <= 16; x++) {
			p.set(x, 1, -1, SMOOTH_STONE);
			p.set(x, 2, -1, x < 0 ? log(SPRUCE_LOG, Axis.X) : slab(SPRUCE_SLAB, false));
			if (x % 2 == 0) p.set(x, 1, 0, YELLOW_CARPET);
		}
		for (int z : new int[]{-3, 1}) fill(p, 0, 1, z, 0, 5, z, IRON_BLOCK);
		fill(p, 0, 5, -3, 0, 5, 1, OXIDIZED_COPPER);
		fill(p, 0, 3, -1, 0, 4, -1, IRON_BARS);
		p.set(0, 2, -1, STONECUTTER);
		p.mark("saw", 0, 2, -1);
		p.set(1, 1, 1, RED_TERRACOTTA);
		lever(p, "switch", 1, 2, 1);
		desk(p, -16, 1, -6);
		p.chest(15, 1, 5, barrel(NORTH), loot("camp"));
	}

	// Грузчики не вернулись за последней вагонеткой. Пирамида леса и наклонная эстакада.
	// План: три штабеля на севере, вдоль них двадцать шпал, у торца куча опилок.
	private static void logs(Plan p, Plan.Ground g) {
		base(p, -12, -7, 12, 7, COARSE_DIRT);
		for (int x : new int[]{-8, 0, 8}) {
			for (int y = 0; y < 4; y++) p.fill(x - 3, y, -7 + y, x + 3, y, -1 - y, log(SPRUCE_LOG, Axis.X));
			for (int s : SIDES) fill(p, x + 2 * s, 0, 0, x + 2 * s, 2, 0, SPRUCE_FENCE);
		}
		for (int x = -10; x < 10; x++) {
			p.fill(x, -1, 1, x, -1, 3, log(DARK_OAK_LOG, Axis.Z));
			p.set(x, 0, 2, RAIL.defaultBlockState().setValue(RAIL_SHAPE, RailShape.EAST_WEST));
		}
		for (int x = -9; x <= 2; x++) {
			int y = (x + 9) / 3;
			for (int z : new int[]{4, 6}) fill(p, x, 0, z, x, y, z, SPRUCE_PLANKS);
			p.fill(x, y + 1, 4, x, y + 1, 6, log(OAK_LOG, Axis.Z));
		}
		p.fill(6, 0, 4, 10, 0, 6, Plan.Mix.of(YELLOW_TERRACOTTA, 3, OAK_PLANKS, 1));
		fill(p, 7, 1, 5, 9, 1, 5, YELLOW_CARPET);
		p.mark("start", 4, 0, 7);
	}

	// Сушильщик перекрыл тягу. Кирпичная камера с парой вытяжек и щелями в ставнях.
	// План: проход между стеллажами, печь в глубине, два ведра у топки.
	private static void kiln(Plan p, Plan.Ground g) {
		house(p, g, 7, 6, 5, BRICK, false);
		for (int s : SIDES) {
			fill(p, s * 5, 1, -4, s * 5, 11, -2, BRICKS);
			p.set(s * 5, 12, -3, CAMPFIRE);
			p.set(s * 2, 1, -4, CAULDRON);
			for (int y = 1; y <= 4; y++) {
				fill(p, s * 4, y, 0, s * 6, y, 4, y % 2 == 0 ? OAK_SLAB : SPRUCE_SLAB);
				for (int z : new int[]{0, 4}) p.set(s * 4, y, z, SPRUCE_FENCE);
			}
		}
		p.set(0, 1, -5, furnace(SOUTH));
	}

	// Табельщик оставил раскрытую ведомость. Тёплый сруб, снаружи поленница.
	// План: стол слева, картотека справа, между ними ёлка.
	private static void clerk(Plan p, Plan.Ground g) {
		house(p, g, 6, 4, 4, WOOD, true);
		desk(p, -5, 1, -3);
		fill(p, 5, 1, -3, 5, 3, 1, BOOKSHELF);
		tree(p, 1, 1, -3);
		p.fill(-7, 0, -3, -7, 1, 2, log(SPRUCE_LOG, Axis.Z));
		fill(p, -7, 2, -3, -7, 2, 2, SNOW);
	}

	// У пологой фермы за один блок высоты бывает несколько блоков вылета.
	private static void brace(Plan p, int x, int y, int z, int a, int b, int c, Block block) {
		int length = Math.max(Math.abs(a - x), Math.abs(c - z));
		int prev = y;
		for (int i = 0; i <= length; i++) {
			int top = y + (b - y) * i / length;
			int u = x + (a - x) * i / length;
			int v = z + (c - z) * i / length;
			fill(p, u, prev, v, u, top, v, block);
			prev = top;
		}
	}

	// Две смены слушали один голос. Параболическая сетка на разнесённых фермах.
	// План: привод у южной ноги, ось над ним, четыре раскоса держат облучатель.
	private static void dish(Plan p, int n) {
		base(p, -12, -12, 12, 12, ANDESITE);
		p.fill(-6, 0, -6, 6, 1, 6, ROCK);
		for (int s : SIDES) {
			for (int t : SIDES) {
				strut(p, s * 5, 2, t * 5, s * 2, 10, t * 2, IRON_BLOCK.defaultBlockState());
				strut(p, s * 5, 2, t * 5, -s * 2, 10, t * 2, IRON_BARS.defaultBlockState());
			}
		}
		fill(p, -3, 9, -3, 3, 11, 3, CYAN_TERRACOTTA);
		for (int x = -11; x <= 11; x++) {
			for (int z = -11; z <= 11; z++) {
				int r = x * x + z * z;
				if (r > 126) continue;
				int y = 12 + r / 20;
				boolean rib = x == 0 || z == 0 || Math.abs(x) == Math.abs(z) || r >= 102;
				if (rib || x % 3 == 0 || z % 3 == 0 || r / 9 % 3 == 0) {
					fill(p, x, y - 1, z, x, y, z, rib ? LIGHT_GRAY_CONCRETE : IRON_BARS);
				}
			}
		}
		for (int s : SIDES) {
			brace(p, 10 * s, 17, 0, 0, 23, 0, IRON_BARS);
			brace(p, 0, 17, 10 * s, 0, 23, 0, IRON_BARS);
		}
		fill(p, -1, 22, -1, 1, 23, 1, IRON_BLOCK);
		p.set(0, 24, 0, REDSTONE_TORCH);
		p.mark("dish"+n, 0, 12, 0);
		p.set(0, 2, 5, OXIDIZED_COPPER);
		lever(p, "crank"+n, 0, 3, 5);
		for (int i = 0; i < 2; i++) p.fill(-1, i, 8 - i, 1, i, 8 - i, stair(STONE_BRICK_STAIRS, NORTH));
		lamp(p, 0, 0, 2, 0);
		p.set(0, 1, 0, IRON_BLOCK);
		p.mark("start", 0, 0, 9);
	}

	// Радист не успел перемотать ленту. Белый аппаратный корпус с кабельными вводами.
	// План: слева стол, вдоль задника стойки, справа от пульта магнитофон.
	private static void radio(Plan p, Plan.Ground g) {
		house(p, g, 8, 5, 4, LIME, true);
		desk(p, -7, 1, -4);
		fill(p, -3, 1, -4, 6, 3, -4, GRAY_CONCRETE);
		for (int x = -3; x <= 6; x += 2) p.set(x, 2, -4, facing(FURNACE, SOUTH));
		fill(p, -2, 1, -2, 3, 1, -2, SMOOTH_STONE);
		lever(p, "console", 0, 2, -2);
		p.set(3, 2, -2, JUKEBOX);
		p.mark("tape", 3, 2, -2);
		for (int x : new int[]{-5, -3, 0, 2}) fill(p, x, 0, -6, x, 4, -6, CHAIN);
		p.chest(7, 1, 2, barrel(WEST), loot("relay"));
	}

	// Моторист слил топливо. Красная дизельная с выхлопом за коньком.
	// План: двигатель слева, справа два бака и один поддон.
	private static void diesel(Plan p, Plan.Ground g) {
		house(p, g, 6, 5, 5, BRICK, false);
		fill(p, -5, 1, -3, -2, 2, 2, OXIDIZED_COPPER);
		for (int z = -3; z <= 2; z++) p.set(-2, 2, z, facing(BLAST_FURNACE, EAST));
		fill(p, -4, 3, -2, -4, 12, -2, COBBLESTONE_WALL);
		for (int x : new int[]{2, 4}) fill(p, x, 1, -3, x, 3, -3, BARREL);
		p.set(3, 1, -2, CAULDRON);
	}

	// Дежурный вышел к воротам. Стеклянная будка с красной полосой.
	// План: журнал у окна, снаружи поднятый шлагбаум.
	private static void guard(Plan p, Plan.Ground g) {
		house(p, g, 4, 3, 4, LIME, true);
		desk(p, -3, 1, -2);
		fill(p, -4, 4, 3, 4, 4, 3, RED_TERRACOTTA);
		p.glade(11, -4, 13, -2, 24);
		p.drop(12, 0, -3, STONE_BRICKS.defaultBlockState());
		for (int y = 1; y <= 7; y++) p.set(12, y, -3, y % 2 == 0 ? WHITE_CONCRETE : RED_CONCRETE);
	}

	// Связисты и взрывники укрывались в обвалованных бетонных капонирах. Дверь забыли запереть.
	// План: тамбур под выступом, в глубине рабочий стол и стеллажи, вытяжка над ними.
	private static void bunker(Plan p, Plan.Ground g, boolean powder) {
		base(p, -9, -8, 9, 7, STONE);
		for (int i = 0; i <= 5; i++) p.fill(-9 + i / 2, i, -8 + i / 2, 9 - i / 2, i, 6 - i / 2, ROCK);
		fill(p, -7, 6, -6, 7, 6, 4, SNOW);
		p.air(-5, 0, -4, 5, 3, 3);
		p.air(-1, 0, 4, 1, 2, 6);
		fill(p, -1, 0, 4, 1, 2, 4, POLISHED_ANDESITE);
		door(p, 0, 0, 4, DARK_OAK_DOOR, SOUTH, false);
		steps(p, (x, z) -> z == 7 ? 0 : g.at(x, z), 0, 0, 7, SOUTH, 1, STONE_BRICK_STAIRS, STONE);
		lamp(p, 0, 0, 2, 4);
		desk(p, -4, 0, -4);
		for (int x = 1; x <= 5; x += 2) {
			fill(p, x, 0, -4, x, 1, -2, powder ? BARREL : BOOKSHELF);
			p.set(x, 2, -3, powder ? RED_CONCRETE : JUKEBOX);
		}
		fill(p, 4, 4, 1, 4, 8, 1, STONE_BRICKS);
		p.set(4, 9, 1, IRON_TRAPDOOR);
		p.chest(-5, 0, 2, barrel(EAST), loot(powder ? "camp" : "relay"));
	}

	// Тихон Ильич так и не объявил посадку. Кирпичный вокзал с белой часовой башней.
	// План: касса на западе, телефон на востоке, сквозной зал с двумя рядами лавок.
	private static void hall(Plan p, Plan.Ground g) {
		house(p, g, 15, 7, 7, BRICK, true);
		door(p, 0, 1, -7, SPRUCE_DOOR, NORTH, false);
		steps(p, (x, z) -> z == -8 ? 0 : g.at(x, z), 0, 1, -8, NORTH, 1, STONE_BRICK_STAIRS, STONE_BRICKS);
		steps(p, (x, z) -> z == 8 ? 0 : g.at(x, z), 0, 1, 8, SOUTH, 1, STONE_BRICK_STAIRS, STONE_BRICKS);
		for (int s : SIDES) {
			for (int z : new int[]{-3, 2}) p.fill(s * 3, 1, z, s * 8, 1, z, stair(SPRUCE_STAIRS, z < 0 ? NORTH : SOUTH));
			fill(p, s * 3, 1, 7, s * 3, 8, 7, CALCITE);
			tree(p, s * 9, 1, 5);
		}
		rug(p, -1, -6, 1, 6, 1, RED_CARPET, BROWN_CARPET);
		fill(p, -11, 1, -6, -11, 4, 3, DARK_OAK_PLANKS);
		fill(p, -11, 2, -4, -11, 3, 1, GLASS_PANE);
		p.air(-11, 2, -1, -11, 2, -1);
		p.mark("ticket", -11, 1, -1);
		desk(p, -14, 1, -5);
		p.set(14, 1, 0, RED_TERRACOTTA);
		p.set(14, 2, 0, NOTE_BLOCK);
		p.set(13, 2, 0, facing(TRIPWIRE_HOOK, WEST));
		p.mark("phone", 14, 2, 0);
		fill(p, -3, 8, 2, 3, 15, 7, BRICKS);
		fill(p, -2, 10, 7, 2, 14, 7, WHITE_CONCRETE);
		fill(p, 0, 12, 7, 0, 14, 7, BLACK_CONCRETE);
		fill(p, 0, 12, 7, 1, 12, 7, BLACK_CONCRETE);
		p.mark("clock", 0, 12, 7);
		for (int i = 0; i <= 3; i++) {
			fill(p, -4 + i, 16 + i, 1 + i, 4 - i, 16 + i, 8 - i, DARK_PRISMARINE);
			fill(p, -4 + i, 17 + i, 1 + i, 4 - i, 17 + i, 8 - i, SNOW);
		}
		fill(p, 0, 20, 4, 0, 22, 4, IRON_BARS);
		p.set(0, 23, 4, REDSTONE_TORCH);
	}

	// Три секции стыкуются торцами без разрыва шпал.
	private static void rails(Plan p) {
		base(p, -22, -9, 22, 9, ANDESITE);
		for (int z = -7; z <= 7; z += 7) {
			for (int x = -22; x <= 22; x++) {
				if (x % 2 == 0) p.fill(x, -1, z - 1, x, -1, z + 1, log(DARK_OAK_LOG, Axis.Z));
				p.set(x, 0, z, RAIL.defaultBlockState().setValue(RAIL_SHAPE, RailShape.EAST_WEST));
			}
		}
	}

	// Проводница пересчитала пассажиров и сошла. Зелёные вагоны под серыми сводами.
	// План: тамбур справа, проход со стороны перрона, полки в первых двух вагонах.
	private static void coach(Plan p, int x, int n) {
		fill(p, x, 1, 5, x + 7, 1, 9, DARK_PRISMARINE);
		for (int z : new int[]{5, 9}) {
			fill(p, x, 2, z, x + 7, 4, z, GREEN_TERRACOTTA);
			fill(p, x + 1, 3, z, x + 6, 3, z, LIGHT_BLUE_STAINED_GLASS);
			fill(p, x, 5, z, x + 7, 5, z, SMOOTH_STONE_SLAB);
			for (int i : new int[]{1, 6}) p.set(x + i, 0, z, BLACK_CONCRETE);
		}
		fill(p, x, 2, 6, x, 4, 8, GREEN_TERRACOTTA);
		fill(p, x + 7, 2, 6, x + 7, 4, 8, GREEN_TERRACOTTA);
		fill(p, x, 5, 6, x + 7, 5, 8, SMOOTH_STONE);
		fill(p, x, 6, 6, x + 7, 6, 8, SNOW);
		door(p, x + 6, 2, 9, DARK_OAK_DOOR, SOUTH, true);
		p.set(x + 6, 4, 9, SHROOMLIGHT);
		if (n < 2) {
			for (int i = 0; i < 3; i++) {
				int a = x + 1 + 2 * i;
				fill(p, a, 2, 6, a, 2, 7, RED_NETHER_BRICK_SLAB);
				fill(p, a, 4, 6, a, 4, 7, SPRUCE_SLAB);
				p.set(a + 1, 2, 6, barrel(SOUTH));
				p.set(a + 1, 3, 6, i == 2 ? CANDLE : FLOWER_POT);
				p.mark("coupe"+(n * 3 + i), a, 2, 7);
			}
		} else {
			desk(p, x + 1, 2, 6);
			p.set(x + 5, 2, 6, n == 2 ? SMOKER : JUKEBOX);
			p.set(x + 5, 3, 6, LANTERN);
		}
		p.set(x - 1, 1, 7, log(CHAIN, Axis.X));
	}

	// Машинист ушёл искать стрелочника. Нос тепловоза полосатый, над мотором спаренный выхлоп.
	// План: локомотив на западе, четыре вагона на южном пути, вдоль дверей крытая платформа.
	private static void train(Plan p, Plan.Ground g) {
		rails(p);
		base(p, -22, 10, 22, 16, STONE_BRICKS);
		fill(p, -22, 0, 10, 22, 1, 15, STONE_BRICKS);
		fill(p, -22, 1, 10, 22, 1, 10, YELLOW_TERRACOTTA);
		p.fill(-22, 0, 16, 22, 0, 16, stair(STONE_BRICK_STAIRS, NORTH));
		for (int x = -20; x <= 20; x += 8) {
			fill(p, x, 2, 14, x, 6, 14, IRON_BARS);
			fill(p, x, 6, 11, x, 6, 15, POLISHED_ANDESITE);
			p.set(x, 5, 12, SEA_LANTERN);
		}
		fill(p, -22, 7, 11, 22, 7, 16, DARK_PRISMARINE);
		fill(p, -22, 8, 11, 22, 8, 16, SNOW);
		for (int i = 0; i < 4; i++) coach(p, -13 + i * 9, i);
		p.mark("wagon", -7, 2, 10);
		fill(p, -22, 1, 5, -15, 3, 9, CYAN_TERRACOTTA);
		fill(p, -22, 2, 5, -15, 2, 9, RED_CONCRETE);
		fill(p, -22, 3, 5, -20, 4, 9, LIGHT_BLUE_STAINED_GLASS);
		fill(p, -22, 5, 5, -20, 5, 9, DEEPSLATE_TILES);
		fill(p, -22, 6, 5, -20, 6, 9, SNOW);
		for (int z : new int[]{5, 9}) {
			for (int x : new int[]{-21, -20, -17, -16}) p.set(x, 0, z, BLACK_CONCRETE);
			fill(p, -19, 3, z, -16, 3, z, IRON_TRAPDOOR);
		}
		for (int x : new int[]{-18, -16}) fill(p, x, 4, 7, x, 5, 7, COBBLESTONE_WALL);
		lamp(p, 0, -22, 2, 7);
		p.mark("start", 0, 0, 17);
	}

	// Стрелочник ушёл в тоннель, заслонка упала. Скальная арка на западе, будка на востоке.
	// План: по два семафора с каждой стороны, четыре рычага под окнами поста.
	private static void tracks(Plan p, boolean portal) {
		rails(p);
		for (int i = 0; i < 2; i++) {
			int x = portal ? 14 : -14;
			int z = i == 0 ? -4 : 4;
			fill(p, x, 0, z, x, 6, z, IRON_BARS);
			fill(p, x, 4, z, x, 6, z, BLACK_CONCRETE);
			p.set(x, 5, z, REDSTONE_LAMP);
			p.mark("signal"+(portal ? i : i + 2), x, 5, z);
			p.set(x, 6, z, RED_CONCRETE);
		}
		if (portal) {
			p.glade(-22, -11, -9, 11, 30);
			for (int i = 0; i < 12; i++) p.fill(-22, i, -11 + i / 3, -9 - i / 2, i, 11 - i / 3, ROCK);
			for (int z = -7; z <= 7; z += 7) {
				p.air(-21, 0, z - 2, -9, 5, z + 2);
				fill(p, -21, -1, z, -9, -1, z, STONE_BRICKS);
				p.fill(-21, 0, z, -9, 0, z, RAIL.defaultBlockState().setValue(RAIL_SHAPE, RailShape.EAST_WEST));
				fill(p, -12, 1, z - 2, -12, 5, z + 2, z == 7 ? IRON_BLOCK : IRON_BARS);
				fill(p, -12, 6, z - 2, -12, 6, z + 2, STONE_BRICKS);
			}
			p.mark("gate", -12, 2, 7);
			p.mark("start", -8, 0, 8);
		} else {
			Plan post = new Plan(p.random);
			house(post, (x, z) -> 0, 6, 4, 4, WOOD, true);
			desk(post, -5, 1, -3);
			for (int i = 0; i < 4; i++) {
				post.set(i + 1, 1, -2, STONE_BRICKS);
				lever(post, "switch"+i, i + 1, 2, -2);
			}
			p.merge(post, 0, 0, 17);
		}
	}

	// Ремонтники выкатили дрезину. Депо из старого кирпича с двумя высокими воротами.
	// План: два коротких ремонтных пути, у задней стены инструментальная.
	private static void depot(Plan p, Plan.Ground g) {
		house(p, g, 13, 10, 8, BRICK, false);
		for (int x : new int[]{-7, 7}) {
			p.air(x - 2, 1, 10, x + 2, 6, 11);
			fill(p, x - 2, 7, 10, x + 2, 7, 10, OXIDIZED_COPPER);
			fill(p, x, 0, 11, x, 0, 12, STONE_BRICKS);
			fill(p, x, 1, -7, x, 1, 12, RAIL);
			fill(p, x - 3, 1, -8, x - 3, 2, 3, IRON_BARS);
			p.set(x + 4, 1, 0, ANVIL);
		}
		desk(p, -1, 1, -9);
		p.chest(12, 1, -8, barrel(WEST), loot("halt"));
	}

	// Смотритель не спустился. Восьмигранный бак с медным поясом на кирпичной башне.
	// План: внизу вентиль, скобы на северной стене, наверху пустой резервуар.
	private static void water(Plan p, Plan.Ground g) {
		base(p, -6, -6, 6, 6, STONE_BRICKS);
		for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
			int r = x * x + z * z;
			if (r <= 16) p.fill(x, 0, z, x, 10, z, BRICK);
			if (r <= 30) {
				fill(p, x, 11, z, x, 16, z, OXIDIZED_COPPER);
				p.set(x, 14, z, IRON_BLOCK);
			}
			if (r <= 37) {
				int y = 17 + (6 - (int)Math.sqrt(r)) / 2;
				fill(p, x, 17, z, x, y, z, DEEPSLATE_TILES);
				p.set(x, y + 1, z, SNOW);
			}
		}
		p.air(-2, 0, -2, 2, 15, 2);
		p.air(0, 0, 3, 0, 2, 4);
		door(p, 0, 0, 4, SPRUCE_DOOR, SOUTH, false);
		steps(p, (x, z) -> 0, 0, 0, 5, SOUTH, 0, STONE_BRICK_STAIRS, STONE);
		ladder(p, 0, 0, 14, -2, SOUTH);
		p.set(-2, 0, 0, CAULDRON);
		p.set(-2, 0, 1, CAULDRON);
		p.set(2, 0, 0, OXIDIZED_COPPER);
		lever(p, "valve", 2, 1, 0);
		lamp(p, 0, 0, 3, 4);
	}

	// Бригада ушла после третьего взрыва. Три каменные ступени и жёлтая стрела над забоем.
	// План: южный серпантин меняет сторону на каждом уступе, внизу площадка драглайна.
	private static void pit(Plan p, Plan.Ground g) {
		p.glade(-22, -22, 22, 22, 32);
		p.cut(-22, -12, -22, 22, 3, 22);
		for (int x = -22; x <= 22; x++) for (int z = -22; z <= 22; z++) {
			int rim = Math.min(22 - Math.abs(x), Math.min(22 + z, (22 - z) * 4 / 5));
			int level = Math.min(3, 1 + rim / 4);
			int floor = -4 * level;
			if (z >= 8) {
				int lane = (22 - z) / 5;
				int along = lane == 1 ? 14 - x : x + 14;
				floor = -4 * lane - Math.clamp(Math.floorDiv(along + 4, 8), 0, 4);
			}
			p.fill(x, -13, z, x, floor - 1, z, ROCK);
			if (z >= 8) p.set(x, floor - 1, z, COARSE_DIRT);
			else if (p.random.nextInt(11) == 0) p.set(x, floor - 1, z, TUFF);
		}
		for (int i = 0; i < 3; i++) {
			int x = i == 1 ? -18 : 18;
			fill(p, x, -4 * i - 4, 20 - 5 * i, x, -4 * i - 2, 20 - 5 * i, SPRUCE_FENCE);
			p.set(x, -4 * i - 1, 20 - 5 * i, LANTERN);
		}
		excavator(p);
		p.mark("start", -17, 0, 22);
	}

	// Машинист оставил ковш у породы. Широкие башмаки, поворотный круг, ферма с противовесом.
	// План: кабина в западной половине дна, ковш на востоке, вход с юга.
	private static void excavator(Plan p) {
		for (int z : new int[]{-8, 0}) {
			fill(p, -12, -12, z, -3, -12, z, POLISHED_DEEPSLATE);
			for (int x : new int[]{-10, -5}) fill(p, x, -11, z, x, -10, z, IRON_BLOCK);
		}
		fill(p, -11, -12, -7, -4, -11, -1, GRAY_CONCRETE);
		fill(p, -12, -10, -8, -2, -9, 0, YELLOW_TERRACOTTA);
		fill(p, -12, -8, -7, -8, -5, -1, ORANGE_TERRACOTTA);
		fill(p, -7, -8, -6, -3, -5, -1, YELLOW_CONCRETE);
		fill(p, -7, -7, -6, -3, -6, -1, LIGHT_BLUE_STAINED_GLASS);
		p.air(-6, -8, -5, -4, -6, -2);
		door(p, -5, -8, -1, ACACIA_DOOR, SOUTH, false);
		ladder(p, -5, -12, -9, 1, SOUTH);
		fill(p, -5, -12, 0, -5, -9, 0, IRON_BLOCK);
		p.set(-6, -8, -4, stair(DARK_OAK_STAIRS, WEST));
		for (int z : new int[]{-5, -3}) {
			p.set(-4, -8, z, LEVER.defaultBlockState().setValue(ATTACH_FACE, AttachFace.FLOOR));
			brace(p, -2, -8, z, 13, 6, z, YELLOW_CONCRETE);
			brace(p, -11, -4, z, 13, 6, z, CHAIN);
			fill(p, 13, -8, z, 13, 6, z, CHAIN);
		}
		fill(p, 11, -12, -6, 13, -11, -2, DEEPSLATE_BRICKS);
		fill(p, 13, -10, -6, 13, -8, -2, IRON_BLOCK);
		fill(p, 13, 6, -5, 13, 6, -3, BLACK_CONCRETE);
		lamp(p, 0, -3, -5, -1);
	}

	// Дробильщик остановил ленту под нагрузкой. Воронка на клёпаных ногах, наклонный конвейер.
	// План: слева приёмник, справа выпуск и щебень, на юге два пульта на одного рабочего.
	private static void crusher(Plan p, Plan.Ground g) {
		base(p, -10, -7, 10, 7, STONE);
		for (int x : new int[]{-8, -2}) for (int z : new int[]{-4, 2}) {
			fill(p, x, 0, z, x, 9, z, POLISHED_ANDESITE);
		}
		for (int i = 0; i <= 4; i++) {
			int r = 1 + i / 2;
			fill(p, -5 - r, 5 + i, -1 - r, -5 + r, 5 + i, -1 + r, OXIDIZED_COPPER);
			p.air(-4 - r, 5 + i, -r, -6 + r, 5 + i, r - 2);
			if (i % 2 == 0 && i > 0) fill(p, -5 - r, 4 + i, -1 - r, -5 + r, 4 + i, -1 - r, OXIDIZED_COPPER);
		}
		for (int x = -6; x <= 9; x++) {
			int y = (10 - x) / 4;
			fill(p, x, y, -2, x, y, 0, BLACK_CONCRETE);
			if (x % 4 == 0) fill(p, x, 0, -1, x, y, -1, IRON_BLOCK);
			if (x % 3 == 0) p.set(x, y + 1, -1, COBBLESTONE_SLAB);
		}
		p.fill(7, 0, 1, 10, 1, 4, ROCK);
		for (int x : new int[]{-4, -2}) {
			p.set(x, 0, 4, GRAY_CONCRETE);
			p.set(x, 1, 4, LEVER.defaultBlockState().setValue(ATTACH_FACE, AttachFace.FLOOR));
		}
		lamp(p, 0, -8, 9, 2);
		p.mark("start", 0, 0, 6);
	}
}
