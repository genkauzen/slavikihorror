package ru.slaviki.horror.story.build;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import ru.slaviki.horror.gear.HeaterBlock;
import ru.slaviki.horror.gear.SearchlightBlock;
import ru.slaviki.horror.gear.SensorBlock;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.WeatherStationBlock;
import ru.slaviki.horror.home.AwningBlock;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.story.CabinetBlock;
import ru.slaviki.horror.story.CableBlock;
import ru.slaviki.horror.story.DeskLampBlock;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.PanelBlock;
import ru.slaviki.horror.story.PropBlock;
import ru.slaviki.horror.story.StoryInit;

import static net.minecraft.core.Direction.DOWN;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.UP;
import static net.minecraft.core.Direction.WEST;

/**
 * Пожарная вышка. deck - высота настила, 22..27. Комната 7x7 со стеклом от угла до угла, вокруг мостик в два блока,
 * за его краем люки-перила. Лестница один раз обвивает опоры и выходит через люк в полу мостика с запада.
 * Лицом на запад дверь, генератор на севере.
 */
final class Lookouts {
	/** Расстояния от середины: стена комнаты, опоры, край настила и он же ряд лестницы, перила и внешние опоры, свес */
	static final int WALL = 4;
	static final int LEG = 5;
	static final int EDGE = 6;
	static final int RAIL = 7;
	static final int EAVES = 8;
	/** По этой колонке идёт провод: вдоль северо-западной опоры */
	static final int WIRE = -WALL;
	/** Один марш: от угла до угла */
	private static final int FLIGHT = 7;
	static final int LOW = 22;
	static final int HIGH = FLIGHT * 4 - 1;

	static final BlockState LOG = Blocks.SPRUCE_LOG.defaultBlockState();
	static final BlockState POLE = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
	static final BlockState BEAM_X = Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X);
	static final BlockState BEAM_Z = Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Z);
	static final BlockState PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();
	static final Block STEP = Blocks.SPRUCE_STAIRS;

	private Lookouts() {
	}

	static void build(Plan p, int deck, int wave, Plan.Ground ground) {
		p.mark("deck", 0, deck + 1, 0);
		// чаща вплотную: расчищаются только сама вышка, подход к генератору на севере и к лестнице на западе
		p.glade(-9, -9, 9, 9, deck + 24);
		p.glade(-5, -14, -3, -10, deck + 24);
		p.glade(-13, 5, -10, 7, deck + 24);
		Parts.generator(p, ground, WIRE, -10, NORTH, Blocks.SPRUCE_FENCE, Blocks.DARK_OAK_SLAB, Blocks.COBBLESTONE);
		// на склоне навес стоит на тумбе: к нему ведут ступени. Начало пути потом переставит лестница самой вышки
		Parts.steps(p, ground, WIRE, ground.at(WIRE, -10), -12, NORTH, 0, Blocks.COBBLESTONE_STAIRS, Blocks.COBBLESTONE);
		// настоящая земля бывает на пару блоков ниже расчётной (ручьи, осыпи): пологий спуск достаёт и до неё
		for (int i = 0; i < 3 && ground.at(WIRE, -12 - i) <= ground.at(WIRE, -10); i++) {
			p.drop(WIRE, ground.at(WIRE, -10) - 1 - i, -12 - i, Blocks.COBBLESTONE.defaultBlockState());
		}
		frame(p, deck);
		platform(p, deck);
		stairs(p, deck, ground);
		room(p, deck);
		roof(p, deck);
		furnish(p, deck, wave);
		rails(p, deck);
		p.set(WIRE - 1, ground.at(WIRE, -10) + 1, -10, lamp());
		cable(p, deck, ground);
		hoist(p, deck);
		yard(p, ground);
		feast(p, deck, ground);
	}

	/** Декабрь: нитка огней под свесом с трёх сторон, над дверью и ёлка внизу. С севера темно: оттуда и приходят. */
	private static void feast(Plan p, int deck, Plan.Ground ground) {
		for (Direction side : new Direction[]{WEST, SOUTH, EAST}) {
			Direction along = side.getClockWise();
			for (int i = -RAIL; i <= RAIL; i++) {
				Parts.garland(p, side.getStepX() * EAVES + along.getStepX() * i, deck + 3, side.getStepZ() * EAVES + along.getStepZ() * i, side);
			}
		}
		// в комнате нитка под потолком над кроватью и дальше над южным окном. Выключатель её не гасит: без верхней лампы остаётся тёплый край
		for (int i = -IN + 1; i < IN; i++) {
			Parts.garland(p, IN, deck + 3, i, WEST);
			Parts.garland(p, i, deck + 3, IN, NORTH);
		}
		int y = ground.at(9, 5);
		p.drop(9, y - 1, 5, Blocks.COARSE_DIRT.defaultBlockState());
		Parts.tree(p, 9, y, 5);
	}

	/** На какой высоте лежит угловая площадка: 1 - под последним маршем, 3 - над первым */
	private static int landing(int deck, int n) {
		return deck - FLIGHT * n;
	}

	// ---------- опоры ----------

	/** Четыре опоры с обвязками на каждой площадке, раскосы и короткие внешние опоры, от которых вышка книзу шире */
	static void frame(Plan p, int deck) {
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				for (int y = 0; y < deck; y++) {
					p.set(sx * LEG, y, sz * LEG, y % FLIGHT == 3 || y % FLIGHT == 4 ? POLE : LOG);
				}
				footing(p, sx * LEG, sz * LEG);
				// внешняя опора стоит за углом лестницы; северо-западную доводит до верхней площадки тонкий столб
				int top = landing(deck, 2);
				for (int y = 0; y <= top; y++) {
					p.set(sx * RAIL, y, sz * RAIL, y % FLIGHT == 5 ? POLE : LOG);
				}
				footing(p, sx * RAIL, sz * RAIL);
				p.set(sx * RAIL, top + 1, sz * RAIL, Blocks.SPRUCE_FENCE);
				if (sx < 0 && sz < 0) {
					p.fill(sx * RAIL, top + 1, sz * RAIL, sx * RAIL, landing(deck, 1) + 2, sz * RAIL, Blocks.SPRUCE_FENCE.defaultBlockState());
				}
			}
		}
		for (int n = 1; n <= 3; n++) {
			int y = landing(deck, n);
			if (y < 2) {
				continue;
			}
			ring(p, LEG, y);
			if (n == 2) {
				ring(p, RAIL, y);
				// торцы балок торчат за опоры
				for (int side = -RAIL; side <= RAIL; side += 2 * RAIL) {
					for (int end = -EAVES; end <= EAVES; end += 2 * EAVES) {
						p.set(end, y, side, BEAM_X);
					}
				}
			}
		}
		int[] ends = {-1, landing(deck, 3), landing(deck, 2), landing(deck, 1), deck - 1};
		for (int bay = 0; bay < 4; bay++) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				brace(p, side, Math.max(0, ends[bay] + 1), ends[bay + 1] - 1);
			}
		}
	}

	private static void footing(Plan p, int x, int z) {
		p.drop(x, -1, z, Blocks.COBBLESTONE.defaultBlockState());
		p.set(x, 0, z, Blocks.STONE_BRICKS);
		p.set(x, 1, z, Blocks.STONE_BRICKS);
	}

	private static void ring(Plan p, int r, int y) {
		for (int i = -r + 1; i < r; i++) {
			p.set(i, y, -r, BEAM_X);
			p.set(i, y, r, BEAM_X);
			p.set(-r, y, i, BEAM_Z);
			p.set(r, y, i, BEAM_Z);
		}
	}

	/** Раскос между опорами навстречу маршу: вместе они складываются в крест. У одной опоры клетка свободна, там провод. */
	private static void brace(Plan p, Direction side, int from, int to) {
		if (to - from < 2) {
			return;     // под нижней площадкой места для раскоса нет
		}
		Direction up = climbs(side).getOpposite();
		for (int i = 0; i <= to - from && i < 7; i++) {
			int along = -3 + i;
			int x = side.getStepX() * LEG + up.getStepX() * along;
			int z = side.getStepZ() * LEG + up.getStepZ() * along;
			p.add(x, from + i, z, Parts.stair(Blocks.DARK_OAK_STAIRS, up));
			if (i > 0) {
				p.add(x, from + i - 1, z, Parts.bracket(Blocks.DARK_OAK_STAIRS, up.getOpposite()));
			}
		}
	}

	// ---------- лестница ----------

	/** Куда поднимается марш на этой стороне: снизу юг, восток, север, запад */
	private static Direction climbs(Direction side) {
		return side.getCounterClockWise();
	}

	static void stairs(Plan p, int deck, Plan.Ground ground) {
		int firstX = 0;
		for (int y = deck; y >= 0; y--) {
			int k = deck - y;
			Direction side = new Direction[]{WEST, NORTH, EAST, SOUTH}[k / FLIGHT];
			Direction up = climbs(side);
			int along = 3 - k % FLIGHT;
			int x = side.getStepX() * EDGE + up.getStepX() * along;
			int z = side.getStepZ() * EDGE + up.getStepZ() * along;
			p.air(x, y + 1, z, x, y + 3, z);
			p.set(x, y, z, Parts.stair(STEP, up));
			if (y > 0) {
				p.set(x, y - 1, z, Parts.bracket(STEP, up.getOpposite()));
			}
			// перила в два люка: нижний закрывает торец ступени
			for (int up2 = 0; up2 < 2 && y + up2 < deck; up2++) {
				p.add(x + side.getStepX(), y + up2, z + side.getStepZ(), rail(side));
				p.add(x - side.getStepX(), y + up2, z - side.getStepZ(), rail(side.getOpposite()));
			}
			firstX = x;
		}
		landing(p, landing(deck, 1), -1, -1);
		landing(p, landing(deck, 2), 1, -1);
		landing(p, landing(deck, 3), 1, 1);
		Parts.steps(p, ground, firstX - 1, 0, EDGE, WEST, 0, Blocks.COBBLESTONE_STAIRS, Blocks.COBBLESTONE);

		// в полу мостика над верхними ступенями три крышки, открываются разом
		for (int z = 0; z <= 2; z++) {
			p.set(-EDGE, deck, z, HomeInit.HATCHES.get(Wood.SPRUCE).defaultBlockState().setValue(TrapDoorBlock.FACING, WEST)
					.setValue(HatchBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP).setValue(TrapDoorBlock.OPEN, true));
		}
		p.mark("hatch", -EDGE, deck, 1);
	}

	/** Поворот лестницы на углу */
	private static void landing(Plan p, int y, int sx, int sz) {
		if (y < 0) {
			return;
		}
		int[][] cells = {{EDGE, EDGE}, {LEG, EDGE}, {EDGE, LEG}, {WALL, EDGE}, {EDGE, WALL}};
		for (int[] c : cells) {
			p.air(sx * c[0], y + 1, sz * c[1], sx * c[0], y + 3, sz * c[1]);
			p.set(sx * c[0], y, sz * c[1], PLANKS);
		}
		if (y > 0) {
			p.add(sx * EDGE, y - 1, sz * EDGE, POLE);
		}
		Direction dx = sx > 0 ? EAST : WEST;
		Direction dz = sz > 0 ? SOUTH : NORTH;
		for (int c = WALL; c <= EDGE; c++) {
			for (int up = 0; up < 2; up++) {
				p.add(sx * RAIL, y + up, sz * c, rail(dx));
				p.add(sx * c, y + up, sz * RAIL, rail(dz));
			}
		}
		if (y > 6) {
			// фонарь на повороте, как у настоящих вышек
			p.set(sx * RAIL, y + 3, sz * RAIL, PLANKS);
			p.fill(sx * RAIL, y + 1, sz * RAIL, sx * RAIL, y + 2, sz * RAIL, Blocks.SPRUCE_FENCE.defaultBlockState());
			p.set(sx * RAIL, y + 3, sz * EDGE, Parts.slab(Blocks.SPRUCE_SLAB, true));
			p.set(sx * RAIL, y + 2, sz * EDGE, lamp());
		}
	}

	/** Открытый люк, прижатый к той грани клетки, что смотрит на проход */
	static BlockState rail(Direction side) {
		return Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, side).setValue(TrapDoorBlock.OPEN, true);
	}

	// ---------- мостик ----------

	static void platform(Plan p, int deck) {
		for (int i = -EDGE; i <= EDGE; i++) {
			for (int line : new int[]{-LEG, 0, LEG}) {
				p.set(i, deck - 1, line, BEAM_X);
				p.add(line, deck - 1, i, BEAM_Z);
			}
		}
		ring(p, EDGE, deck - 1);
		Plan.Mix floor = Plan.Mix.of(Blocks.SPRUCE_PLANKS, 9, Blocks.DARK_OAK_PLANKS, 1);
		p.fill(-EDGE, deck, -EDGE, EDGE, deck, EDGE, floor);
		p.air(-RAIL, deck + 1, -RAIL, RAIL, deck + 3, RAIL);
		// просвет для головы над последним маршем
		p.air(-EDGE, deck - 1, -1, -EDGE, deck - 1, 3);

		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				p.set(sx * RAIL, deck - 1, sz * EDGE, BEAM_X);
				p.set(sx * EDGE, deck - 1, sz * EDGE, BEAM_X);
				p.fill(sx * RAIL, deck - 1, sz * RAIL, sx * RAIL, deck, sz * RAIL, POLE);
				p.fill(sx * RAIL, deck + 1, sz * RAIL, sx * RAIL, deck + 3, sz * RAIL, Blocks.SPRUCE_FENCE.defaultBlockState());
				// «воротник»: косынки от опоры к углу настила
				p.add(sx * EDGE, deck - 2, sz * LEG, Parts.bracket(STEP, sx > 0 ? WEST : EAST));
				p.add(sx * LEG, deck - 2, sz * EDGE, Parts.bracket(STEP, sz > 0 ? NORTH : SOUTH));
				p.add(sx * LEG, deck - 3, sz * EDGE, Parts.bracket(Blocks.SPRUCE_STAIRS, sz > 0 ? NORTH : SOUTH));
			}
		}
		for (Direction side : new Direction[]{NORTH, EAST, SOUTH}) {
			for (int i = -3; i <= 3; i += 3) {
				Direction along = side.getClockWise();
				int x = along.getStepX() * i;
				int z = along.getStepZ() * i;
				p.add(side.getStepX() * EDGE + x, deck - 2, side.getStepZ() * EDGE + z, Parts.bracket(STEP, side.getOpposite()));
				// торцы лаг наружу
				p.add(side.getStepX() * RAIL + x, deck - 1, side.getStepZ() * RAIL + z, side.getAxis() == Direction.Axis.X ? BEAM_X : BEAM_Z);
			}
		}
	}

	static void rails(Plan p, int deck) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			Direction along = side.getClockWise();
			for (int i = -EDGE; i <= EDGE; i++) {
				p.set(side.getStepX() * RAIL + along.getStepX() * i, deck + 1, side.getStepZ() * RAIL + along.getStepZ() * i, rail(side));
			}
		}
	}

	// ---------- комната ----------

	/** Подоконная стенка, выше стекло от угла до угла. На западе дверь, по бокам от неё простенки, на одном выключатель. */
	static void room(Plan p, int deck) {
		for (int x = -WALL; x <= WALL; x += 2 * WALL) {
			for (int z = -WALL; z <= WALL; z += 2 * WALL) {
				p.fill(x, deck + 1, z, x, deck + 3, z, LOG);
			}
		}
		p.air(-IN, deck + 1, -IN, IN, deck + 3, IN);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			// снаружи доски, изнутри старая зелёная краска
			BlockState wall = StoryInit.PANELLING.defaultBlockState().setValue(PanelBlock.FACING, side.getOpposite());
			boolean open = p.random.nextInt(4) > 0;
			for (int i = -IN; i <= IN; i++) {
				int x = side.getAxis() == Direction.Axis.X ? side.getStepX() * WALL : i;
				int z = side.getAxis() == Direction.Axis.Z ? side.getStepZ() * WALL : i;
				p.set(x, deck + 1, z, wall);
				// у двери глухо с обеих сторон: сквозь стекло был бы виден её торец
				if (side == WEST && i >= 0) {
					p.fill(x, deck + 1, z, x, deck + 3, z, wall);
					continue;
				}
				for (int up = 2; up <= 3; up++) {
					p.set(x, deck + up, z, Blocks.GLASS_PANE);
					p.set(x + side.getStepX(), deck + up, z + side.getStepZ(), HomeInit.AWNINGS.get(Wood.SPRUCE).defaultBlockState()
							.setValue(AwningBlock.FACING, side).setValue(AwningBlock.OPEN, open).setValue(AwningBlock.TOP, up == 3));
				}
			}
		}
		Parts.door(p, -WALL, deck + 1, 1, Blocks.SPRUCE_DOOR, EAST, false);
	}

	/** Последняя клетка комнаты у стены */
	static final int IN = WALL - 1;

	/**
	 * Посередине простой стол под лампой, вокруг него ходят. Северо-восточный угол - пост: экран, рация, лампа, папки.
	 * Северо-западный - шкаф. Кровать под восточным окном, в ногах печка и кухня, дальше вдоль южного окна дрова и угол с книгами.
	 * Вещи стоят только у стен: середина свободна и для людей, и для него. Приборы всегда на одних местах: их находят в темноте.
	 * Свечей нет нарочно: свеча здесь появляется сама и только одна (Omens).
	 */
	private static void furnish(Plan p, int deck, int wave) {
		int y = deck + 1;
		Block[][] own = {{Blocks.RED_CARPET, Blocks.GREEN_BED}, {Blocks.BROWN_CARPET, Blocks.BROWN_BED}, {Blocks.RED_CARPET, Blocks.GRAY_BED}};
		Block[] taste = own[p.random.nextInt(own.length)];
		p.set(0, y, 0, StoryInit.TABLE);
		p.set(0, y + 1, 0, ru.slaviki.horror.home.MugsBlock.of(4, 0));     // прежняя смена, четверо
		p.set(0, y, 1, Parts.stair(STEP, SOUTH));     // стул спинкой к кухне
		p.set(0, deck + 3, 0, lamp());
		Parts.wardrobe(p, -IN, y, -IN, EAST, Wood.SPRUCE);

		p.chest(0, y, -IN, StoryInit.CABINET.defaultBlockState().setValue(CabinetBlock.FACING, SOUTH), Parts.loot("tower"));
		p.set(1, y, -IN, Parts.device(StoryInit.TERMINAL, SOUTH));
		p.mark("terminal", 1, y, -IN);
		BlockState desk = StoryInit.DESK.defaultBlockState();
		p.set(2, y, -IN, desk.setValue(PropBlock.FACING, SOUTH));
		// рация уже настроена: как только дадут ток, посты группы слышат друг друга
		p.set(2, y + 1, -IN, Parts.device(StoryInit.RADIO, SOUTH).setValue(RadioBlock.ON, true).setValue(RadioBlock.CHANNEL, wave));
		p.mark("radio", 2, y + 1, -IN);
		p.set(IN, y, -IN, desk.setValue(PropBlock.FACING, SOUTH));
		p.set(IN, y + 1, -IN, StoryInit.DESK_LAMP.defaultBlockState().setValue(DeskLampBlock.FACING, SOUTH));
		p.set(IN, y, -IN + 1, desk.setValue(PropBlock.FACING, WEST));
		p.set(IN, y + 1, -IN + 1, StoryInit.FILES.defaultBlockState().setValue(PropBlock.FACING, WEST));
		p.set(IN, deck + 3, -IN, Things.SENSOR_BLOCK.defaultBlockState().setValue(SensorBlock.FACING, SOUTH));

		Parts.bed(p, IN, y, 0, NORTH, taste[1]);
		p.set(IN, y, -1, Things.HEATER.defaultBlockState().setValue(HeaterBlock.FACING, WEST));     // у изголовья
		for (int x = 1; x <= 2; x++) {
			for (int z = 1; z <= 2; z++) {
				p.set(x, y, z, taste[0]);
			}
		}
		p.set(IN, y, IN - 1, Blocks.CRAFTING_TABLE);
		// между печью и обогревателем: разносит их тепло до западного окна
		p.set(IN, y + 1, IN - 1, Things.FAN.defaultBlockState().setValue(ru.slaviki.horror.gear.FanBlock.FACING, WEST));
		p.set(IN, y, IN, Parts.furnace(NORTH));
		p.fill(IN, y + 1, IN, IN, deck + 8, IN, Blocks.COBBLESTONE_WALL.defaultBlockState());
		p.set(IN, deck + 9, IN, Blocks.IRON_TRAPDOOR);
		// коптильня готовит вдвое быстрее, в котле вода
		p.set(IN - 1, y, IN, Blocks.SMOKER.defaultBlockState().setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.FACING, NORTH));
		p.set(IN - 2, y, IN, Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3));

		// дрова и угол с книгами под южным окном: лампа низко, стул придвинут к самому стеклу, лицом наружу. На столе кружек по числу смены, эта лишняя
		p.set(0, y, IN, Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.Z));
		p.set(0, y + 1, IN, ru.slaviki.horror.home.MugsBlock.of(1, 0));
		p.set(-1, y, IN, Parts.stair(STEP, NORTH));
		p.set(-2, y, IN, Blocks.BOOKSHELF);
		p.set(-2, y + 1, IN, StoryInit.DESK_LAMP.defaultBlockState().setValue(DeskLampBlock.FACING, NORTH));
		p.set(-IN, y, IN, Blocks.BOOKSHELF);
		p.set(-IN, deck + 3, -IN, Blocks.POTTED_SPRUCE_SAPLING);     // на шкафу
		// половик от кровати до книг
		Parts.rug(p, -2, 2, 2, 2, y, taste[0]);
		p.add(2, y, 0, taste[0].defaultBlockState());

		p.set(-IN, y + 1, 0, StoryInit.CHART.defaultBlockState().setValue(PropBlock.FACING, EAST));
		p.set(-IN, y + 1, IN, StoryInit.CLOCK.defaultBlockState().setValue(PropBlock.FACING, EAST));
		p.set(-IN, deck + 3, IN, Things.WEATHER_STATION.defaultBlockState().setValue(WeatherStationBlock.FACING, EAST));     // над часами
		// прожектор на юго-западном столбе за перилами: мостик свободен, столб спилен под крышу. Смотрит от вышки и вниз
		p.air(-RAIL, deck + 3, RAIL, -RAIL, deck + 3, RAIL);
		p.set(-RAIL, deck + 2, RAIL, Things.SEARCHLIGHT.defaultBlockState().setValue(SearchlightBlock.FACING, 1).setValue(SearchlightBlock.PITCH, 3));
		p.set(-WALL - 1, deck + 3, 2, Parts.bell(BellAttachType.SINGLE_WALL, EAST));
		// мостик освещён только с востока: за дверью темно, и кто там стоит, видно лишь в луче
		p.set(EDGE, deck + 3, -EDGE, lamp());
		p.set(EDGE, deck + 3, EDGE, lamp());
	}

	static BlockState lamp() {
		return StoryInit.CAGE_LAMP.defaultBlockState();
	}

	// ---------- крыша ----------

	/** Пологая, по полблока на шаг, чёрная черепица, под ней концы стропил */
	static void roof(Plan p, int deck) {
		int base = deck + 4;
		p.fill(-EDGE, base, -EDGE, EDGE, base, EDGE, PLANKS);
		BlockState low = Parts.slab(Blocks.DEEPSLATE_TILE_SLAB, false);
		BlockState high = Parts.slab(Blocks.DEEPSLATE_TILE_SLAB, true);
		BlockState tile = Blocks.DEEPSLATE_TILES.defaultBlockState();
		for (int r = EAVES; r >= 1; r--) {
			int half = EAVES - r;
			BlockState cover = r == EAVES ? low : r == RAIL ? high : half % 2 == 0 ? low : tile;
			Parts.ring(p, r, base + half / 2, cover, cover);
			if (half % 2 == 0 && r < EDGE) {
				Parts.ring(p, r, base + half / 2 - 1, tile, tile);
			}
		}
		p.set(0, base + 3, 0, tile);
		p.set(0, base + 4, 0, Blocks.WAXED_COPPER_BULB);
		p.set(0, base + 5, 0, Blocks.LIGHTNING_ROD);
		// антенны
		p.fill(-LEG, base + 2, -LEG, -LEG, base + 4, -LEG, Blocks.IRON_BARS.defaultBlockState());
		p.set(-LEG, base + 5, -LEG, Blocks.LIGHTNING_ROD);
		p.set(LEG, base + 2, -LEG, Blocks.LIGHTNING_ROD);
		p.set(LEG, base + 3, -LEG, Blocks.LIGHTNING_ROD);
	}

	// ---------- проводка ----------

	private static void wire(Plan p, int x, int y, int z, Direction wall) {
		p.set(x, y, z, StoryInit.CABLE.defaultBlockState().setValue(CableBlock.WALL, wall));
	}

	/** Генератор - земля - северо-западная опора - щиток на углу комнаты - лампы. В комнате от выключателя к лампе. */
	private static void cable(Plan p, int deck, Plan.Ground ground) {
		int x = WIRE;
		int before = ground.at(x, -10);
		wire(p, x, before, -9, DOWN);
		for (int z = -8; z <= -LEG; z++) {
			int y = ground.at(x, z);
			// уступ выше одного блока: по его стенке
			for (int up = before + 1; up < y; up++) {
				wire(p, x, up, z - 1, SOUTH);
			}
			for (int down = y + 1; down < before; down++) {
				wire(p, x, down, z, NORTH);
			}
			wire(p, x, y, z, DOWN);
			before = y;
		}
		for (int y = before + 1; y < deck - 1; y++) {
			if (p.empty(x, y, -LEG)) {
				wire(p, x, y, -LEG, WEST);
			}
		}
		wire(p, x, deck + 1, -LEG, SOUTH);
		p.set(x, deck + 2, -LEG, Parts.device(StoryInit.FUSE_BOX, NORTH));
		p.mark("fuse", x, deck + 2, -LEG);
		wire(p, x, deck + 3, -LEG, UP);
		wire(p, x - 1, deck + 3, -LEG, UP);
		wire(p, x - 2, deck + 3, -LEG, UP);

		p.set(-IN, deck + 2, 2, Parts.device(StoryInit.LIGHT_SWITCH, EAST));
		p.mark("switch", -IN, deck + 2, 2);
		wire(p, -IN, deck + 3, 2, WEST);
		wire(p, -2, deck + 3, 2, UP);
		wire(p, -1, deck + 3, 2, UP);
		wire(p, 0, deck + 3, 2, UP);
		wire(p, 0, deck + 3, 1, UP);
	}

	// ---------- мелочи вокруг ----------

	/** Подъёмник для ящиков: балка с цепью за перилами */
	private static void hoist(Plan p, int deck) {
		p.set(RAIL, deck - 1, 0, BEAM_X);
		p.set(EAVES, deck - 1, 0, BEAM_X);
		p.fill(EAVES, deck - 8, 0, EAVES, deck - 2, 0, Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y));
		p.set(EAVES, deck - 9, 0, Parts.barrel(UP));
	}

	/** Поленница и старое кострище под вышкой */
	private static void yard(Plan p, Plan.Ground ground) {
		for (int z = -1; z <= 1; z++) {
			int y = ground.at(2, z);
			p.set(2, y, z, Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.X));
			if (z != 1) {
				p.set(2, y + 1, z, Parts.log(z == 0 ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.SPRUCE_LOG, Direction.Axis.X));
			}
		}
		p.set(0, ground.at(0, 1), 1, Blocks.CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false));
	}
}
