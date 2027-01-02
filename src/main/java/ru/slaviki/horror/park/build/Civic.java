package ru.slaviki.horror.park.build;

import java.util.Map;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.build.Parts;
import ru.slaviki.horror.story.build.Plan;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static ru.slaviki.horror.park.build.VillageParts.*;

final class Civic {
	static void add(Map<String, Kit.Draw> d) {
		d.put("ked_club",(p,g) -> club(p));
		d.put("ked_shop",(p,g) -> shop(p));
		d.put("ked_heat",(p,g) -> heat(p));
		d.put("ked_bath",(p,g) -> bath(p));
		d.put("ked_square",(p,g) -> square(p));
		d.put("ked_board",(p,g) -> board(p));
		d.put("ked_play",(p,g) -> play(p));
		d.put("fir_chapel",(p,g) -> chapel(p));
		d.put("fir_graves",(p,g) -> graves(p));
		d.put("fir_school",(p,g) -> school(p));
	}

	// Киномеханик не закрыл занавес. Оштукатуренный клуб с четырьмя колоннами и бордовым фронтоном.
	// В глубине сцена и рояль, два ряда кресел и одно кресло спиной к сцене.
	private static void club(Plan p) {
		hall(p,9,7,Plan.Mix.of(SMOOTH_SANDSTONE,7,CUT_SANDSTONE,2),RED_NETHER_BRICKS,RED_NETHER_BRICK_STAIRS,true);
		for (int x : new int[]{-8,-4,4,8}) {
			post(p,x,10,5,QUARTZ_PILLAR);
			p.set(x,0,10,CHISELED_QUARTZ_BLOCK);
			p.set(x,5,10,CHISELED_QUARTZ_BLOCK);
		}
		canopy(p,-9,8,9,11,6,SMOOTH_QUARTZ);
		for (int x = -8; x <= 8; x++) Parts.lights(p,x,6,12,SOUTH);
		p.fill(-8,1,-6,8,1,-3,DECK);
		p.fill(-1,1,-2,1,1,-2,Parts.stair(OAK_STAIRS,NORTH));
		for (int s : BOTH) {
			box(p,s*6,2,-6,s*8,5,-3,RED_WOOL);
			for (int z = 0; z <= 4; z+=2) for (int i = 2; i <= 6; i++)
				p.set(s*i,1,z,Parts.stair(CRIMSON_STAIRS,SOUTH));
		}
		box(p,-4,2,-6,-2,3,-6,BLACK_CONCRETE);
		box(p,-4,2,-5,-2,2,-5,QUARTZ_SLAB);
		p.set(-3,2,-4,SPRUCE_SLAB);
		p.set(0,2,-5,NOTE_BLOCK);
		p.set(5,1,6,Parts.stair(CRIMSON_STAIRS,NORTH));
		Parts.rug(p,-1,-1,1,6,1,RED_CARPET,ORANGE_CARPET);
		Parts.tree(p,7,1,4);
	}

	// Продавщица оставила последнюю буханку. Длинный кирпичный магазин с цветной стеклянной витриной.
	// Справа касса, слева весы и витрины-холодильники, за прилавком полки с крупами, консервами и хлебом.
	private static void shop(Plan p) {
		hall(p,14,5,BRICK,DEEPSLATE_TILES,DEEPSLATE_TILE_STAIRS,true);
		for (int s : BOTH) {
			box(p,3*s,2,5,10*s,4,5,LIGHT_BLUE_STAINED_GLASS_PANE);
			box(p,3*s,1,4,10*s,1,4,BIRCH_PLANKS);
			for (int i = 3; i <= 10; i++) {
				Block display = switch (i % 4) {
					case 0 -> Decor.BOTTLE_CRATE;
					case 1 -> Decor.MANDARINS;
					case 2 -> Decor.PRICE_TAG;
					default -> Decor.DISHES;
				};
				p.set(s*i,2,4,Parts.facing(display,SOUTH));
			}
		}
		for (int x = -12; x <= 10; x++) {
			if (x >= -11 && x <= -5 && x != -8) {
				p.set(x,1,0,Parts.facing(Decor.FRIDGE_CASE,SOUTH));
			} else {
				p.set(x,1,0,ModBlocks.counter("birch",SOUTH,"quartz_block",1 + Math.floorMod(x,3),SMOOTH_QUARTZ.defaultBlockState()));
			}
		}
		p.set(7,2,0,Parts.facing(StoryInit.DEAD_RADIO,SOUTH));
		p.set(4,2,0,Parts.facing(Decor.REGISTER,SOUTH));
		p.set(-8,2,0,Parts.facing(Decor.SCALES,SOUTH));
		p.set(-2,2,0,Parts.facing(Decor.PRICE_TAG,SOUTH));
		p.set(1,2,0,Parts.facing(Decor.PRICE_TAG,SOUTH));
		p.set(-10,2,0,Parts.facing(Decor.PRICE_TAG,SOUTH));
		Block[] goods = {Decor.SHELF_GROATS, Decor.SHELF_CANS, Decor.SHELF_BREAD, Decor.JARS};
		for (int x = -12; x <= 12; x++) {
			p.set(x,1,-4,ModBlocks.drawer("spruce",SOUTH,0,1,1 + Math.floorMod(x,4),SPRUCE_PLANKS.defaultBlockState()));
			p.set(x,2,-4,Parts.facing(goods[Math.floorMod(x,goods.length)],SOUTH));
			p.set(x,3,-4,Parts.facing(goods[Math.floorMod(x + 2,goods.length)],SOUTH));
		}
		p.set(-12,1,-2,Parts.facing(Decor.BOTTLE_CRATE,EAST));
		p.set(-11,1,-2,Parts.facing(Decor.MANDARINS,SOUTH));
		cache(p,12,1,-3,"village");
		// при facing=SOUTH clockWise идёт на запад (-x): x=7 начало ряда (i=0), x=6 конец (i=1)
		p.set(7,1,-2,ModBlocks.diningBench("spruce",SOUTH,0,2,SPRUCE_STAIRS));
		p.set(6,1,-2,ModBlocks.diningBench("spruce",SOUTH,1,2,SPRUCE_STAIRS));
		canopy(p,-15,6,15,6,6,RED_TERRACOTTA);
		Roadside.sign(p,"ПРОДУКТЫ",7,6,RED_TERRACOTTA);
	}

	// Кочегар ушёл на свисток и не вернулся. Кирпичный зал, ребристые пилоны, полосатая труба.
	// Слева бункер угля, справа топка, прямо коллектор с четырьмя кранами и манометром.
	private static void heat(Plan p) {
		hall(p,9,7,BRICK,STONE_BRICKS,STONE_BRICK_STAIRS,false);
		for (int s : BOTH) {
			for (int z : new int[]{-5,4}) post(p,10*s,z,5,POLISHED_ANDESITE);
			box(p,9*s,2,-2,9*s,4,2,IRON_BARS);
		}
		for (int y = 0; y <= 24; y++) {
			box(p,5,y,-6,7,y,-4,y >= 15 && y%5 < 2 ? WHITE_CONCRETE : BRICKS);
			if (y > 10) p.set(6,y,-5,AIR);
		}
		box(p,4,1,-3,8,4,-2,DEEPSLATE_BRICKS);
		p.set(6,2,-1,Parts.furnace(SOUTH));
		p.set(6,1,-1,IRON_BLOCK);
		p.mark("furnace",6,2,-1);
		box(p,-8,1,-6,-5,1,-2,COAL_BLOCK);
		box(p,-8,2,-6,-6,2,-4,COAL_BLOCK);
		p.mark("coal",-5,1,-2);
		box(p,-4,2,-5,4,2,-5,CUT_COPPER);
		box(p,4,2,-5,4,2,-3,CUT_COPPER);
		for (int i = 0; i < 4; i++) {
			int x = 2*i-3;
			box(p,x,1,-5,x,4,-5,EXPOSED_COPPER);
			p.set(x,2,-4,LEVER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
			p.mark("valve"+i,x,2,-4);
		}
		p.set(0,3,-5,IRON_BLOCK);
		p.set(0,3,-4,Parts.facing(StoryInit.CLOCK,SOUTH));
		p.mark("gauge",0,3,-4);
		p.set(4,3,-1,Parts.bell(BellAttachType.SINGLE_WALL,NORTH));
		p.mark("whistle",4,3,-1);
		tea(p,-6,1,4,false);
		cache(p,8,1,4,"fuel");
	}

	// Банщик уже вымыл полок. Низкий смоляной сруб с красной трубой.
	// В предбаннике два места и три кружки, за дверью каменка и кадки.
	private static void bath(Plan p) {
		hall(p,6,5,PINE,SPRUCE_PLANKS,SPRUCE_STAIRS,true);
		box(p,-5,1,0,5,5,0,STRIPPED_SPRUCE_WOOD);
		Parts.door(p,0,1,0,OAK_DOOR,SOUTH,false);
		stove(p,4,1,-4,10,true);
		box(p,-5,1,-4,-4,1,-1,OAK_PLANKS);
		box(p,-5,2,-4,-5,2,-1,OAK_SLAB);
		box(p,1,1,-4,2,1,-4,WATER_CAULDRON);
		p.set(3,1,-4,CAULDRON);
		box(p,-5,1,2,-3,1,2,BARREL);
		for (int x = -5; x <= -3; x++) p.set(x,2,2,FLOWER_POT);
		p.fill(-5,1,4,-4,1,4,Parts.stair(SPRUCE_STAIRS,SOUTH));
		p.set(4,1,3,StoryInit.BOOTS);
	}

	// Плотники поставили подставку и не дождались ёлки. Каменный круг с красными скамьями.
	// Центр свободен под ствол, по внешней дуге фонари.
	private static void square(Plan p) {
		site(p,8,8,SNOW_BLOCK);
		for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
			if (x*x+z*z <= 60) p.set(x,-1,z,MASONRY.pick(p.random));
		}
		box(p,-1,-1,-1,1,-1,1,SPRUCE_LOG);
		p.mark("tree",0,0,0);
		for (int s : BOTH) {
			p.fill(6*s,0,-2,6*s,0,2,Parts.stair(CRIMSON_STAIRS,s < 0 ? WEST : EAST));
			for (int z : new int[]{-5,5}) {
				post(p,6*s,z,2,SPRUCE_FENCE);
				p.set(6*s,3,z,LANTERN);
			}
		}
	}

	// Кто-то повесил две одинаковые карты. Щит на брёвнах с заснеженной бровкой.
	// Под козырьком карты и расписание, сбоку ящик.
	private static void board(Plan p) {
		site(p,4,3,SNOW_BLOCK);
		for (int s : BOTH) post(p,3*s,0,3,SPRUCE_LOG);
		box(p,-2,1,0,2,3,0,DARK_OAK_PLANKS);
		canopy(p,-4,-1,4,1,4,SPRUCE_PLANKS);
		for (int x : new int[]{-2,0,2}) p.set(x,2,1,Parts.facing(StoryInit.CHART,SOUTH));
		p.mark("board",0,2,1);
		p.set(3,0,1,BARREL);
	}

	// Дети ушли со двора без санок. Голубая горка с красными бортами, рядом качели.
	// Подъём с севера, выкат на юг, у запада два подвеса.
	private static void play(Plan p) {
		site(p,8,9,SNOW_BLOCK);
		box(p,2,0,-6,4,4,-4,PACKED_ICE);
		Parts.ladder(p,3,0,4,-7,NORTH);
		for (int i = 0; i < 10; i++) {
			int y = 4-i/2;
			box(p,2,0,i-3,4,y,i-3,BLUE_ICE);
			for (int s : BOTH) p.set(3+2*s,y,i-3,RED_CONCRETE);
		}
		box(p,2,-1,7,4,-1,9,PACKED_ICE);
		for (int x : new int[]{-7,-1}) post(p,x,0,5,SPRUCE_LOG);
		box(p,-7,5,0,-1,5,0,RED_CONCRETE);
		for (int x : new int[]{-6,-5,-3,-2}) {
			box(p,x,2,0,x,4,0,CHAIN);
			p.set(x,1,0,OAK_SLAB);
		}
	}

	// Звонарь снял крест. Над тёмным срубом узкая открытая звонница и шатёр.
	// Между скамьями проход к аналою, верёвка у боковой лестницы.
	private static void chapel(Plan p) {
		hall(p,6,7,OLD,DEEPSLATE_TILES,DEEPSLATE_TILE_STAIRS,false);
		for (int s : BOTH) {
			for (int z = -3; z <= 2; z+=2) p.fill(s*2,1,z,s*4,1,z,Parts.stair(DARK_OAK_STAIRS,SOUTH));
			for (int z : new int[]{1,5}) box(p,s*2,5,z,s*2,15,z,SPRUCE_LOG);
		}
		p.fill(-2,9,1,2,10,5,OLD);
		box(p,-2,15,1,2,15,5,DARK_OAK_LOG);
		p.set(0,14,3,SPRUCE_LOG);
		p.set(0,13,3,Parts.bell(BellAttachType.CEILING,NORTH));
		p.mark("bell",0,13,3);
		for (int i = 3; i >= 0; i--) {
			box(p,-i,21-i*2,3-i,i,22-i*2,3+i,DEEPSLATE_TILES);
		}
		p.set(0,23,3,SNOW);
		box(p,2,1,5,2,10,5,SPRUCE_LOG);
		p.air(1,6,5,1,10,5);
		Parts.ladder(p,1,1,11,5,WEST);
		p.set(0,1,-5,LECTERN);
		for (int x = -1; x <= 1; x++) candle(p,x,1,-6,3,false);
		p.set(0,1,4,Parts.stair(DARK_OAK_STAIRS,NORTH));
	}

	// На восьмерых в списке девять холмиков. Чугунная ограда и серые плиты под снегом.
	// Три ряда по три, пустое место для имени в дальнем углу.
	private static void graves(Plan p) {
		site(p,9,9,SNOW_BLOCK);
		for (int s : BOTH) {
			box(p,9*s,0,-9,9*s,1,9,IRON_BARS);
			box(p,-9,0,9*s,9,1,9*s,IRON_BARS);
			post(p,2*s,9,3,STONE_BRICKS);
			p.set(2*s,4,9,STONE_BRICK_SLAB);
		}
		p.air(-1,0,9,1,1,9);
		for (int i = 0; i < 9; i++) {
			int x = (i%3-1)*5, z = (i/3-1)*5-1;
			box(p,x,0,z,x,1,z,i == 8 ? SMOOTH_STONE : CHISELED_STONE_BRICKS);
			p.mark("grave"+i,x,1,z);
			p.set(x,2,z,SNOW);
			box(p,x,0,z+1,x,0,z+2,ANDESITE_SLAB);
			if (i != 8) p.set(x-1,0,z,POTTED_POPPY);
		}
	}

	// Учитель не отпустил последний ряд. Одноклассная школа с забитыми окнами и кустом труб.
	// Доска на севере, восемь парт с лавками и девятый стул у стены.
	private static void school(Plan p) {
		hall(p,8,7,OLD,DARK_OAK_PLANKS,DARK_OAK_STAIRS,false);
		for (int s : BOTH) {
			box(p,9*s,3,-2,9*s,3,2,SPRUCE_PLANKS);
			for (int z = -2; z <= 4; z+=2) {
				p.set(3*s,1,z,Parts.facing(Decor.SCHOOL_DESK,SOUTH));
				p.set(4*s,1,z,Parts.facing(Decor.SCHOOL_DESK,SOUTH));
			}
		}
		for (int x = -3; x <= 3; x++) {
			for (int y = 2; y <= 3; y++) {
				p.set(x,y,-6,Parts.facing(Decor.CHALKBOARD,SOUTH).setValue(Decor.Twin.PIECE,Math.floorMod(x + y,2)));
			}
		}
		p.set(-6,1,6,Parts.facing(Decor.COAT_RACK,NORTH));
		p.set(-5,1,6,Parts.facing(Decor.COAT_RACK,NORTH));
		p.set(0,1,-5,LECTERN);
		p.set(7,1,0,ModBlocks.chair("spruce",WEST,"none",SPRUCE_STAIRS));
		stove(p,-7,1,-6,10,false);
		box(p,6,1,-6,7,3,-6,BOOKSHELF);
	}
}
