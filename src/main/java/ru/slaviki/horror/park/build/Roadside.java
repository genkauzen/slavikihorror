package ru.slaviki.horror.park.build;

import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.build.Parts;
import ru.slaviki.horror.story.build.Plan;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static ru.slaviki.horror.park.build.VillageParts.*;

final class Roadside {
	static void add(Map<String, Kit.Draw> d) {
		d.put("road_bus",(p,g) -> bus(p));
		d.put("road_truck",(p,g) -> truck(p));
		d.put("road_trailer",(p,g) -> trailer(p));
		d.put("road_police",(p,g) -> police(p));
		d.put("road_troika",(p,g) -> troika(p));
		d.put("road_survey",(p,g) -> survey(p));
		d.put("road_hay",(p,g) -> hay(p));
		d.put("road_spring",(p,g) -> spring(p));
		d.put("road_cross",(p,g) -> cross(p));
		d.put("road_hunter",(p,g) -> hunter(p));
		d.put("road_press",(p,g) -> press(p));
		d.put("road_view",(p,g) -> view(p));
		d.put("road_ranger",(p,g) -> ranger(p));
		d.put("road_power",(p,g) -> power(p));
		d.put("road_stele",(p,g) -> stele(p));
	}

	// На каждом ряду три бита. Вывеска целиком из блоков переживает поворот и выгрузку чанка.
	static void sign(Plan p, String text, int y, int z, Block background) {
		int x = 1-2*text.length();
		int end = -x;
		for (char c : text.toCharArray()) {
			String rows = switch (c) {
				case 'П' -> "75555";
				case 'Р' -> "65744";
				case 'О' -> "75557";
				case 'Д' -> "25575";
				case 'У' -> "55716";
				case 'К' -> "55655";
				case 'Т' -> "72222";
				case 'Ы' -> "55775";
				case 'И' -> "55755";
				case 'А' -> "25755";
				case 'С' -> "74447";
				case 'Е' -> "74647";
				case 'Й' -> "55755";
				case 'Л' -> "35555";
				case 'Г' -> "74444";
				default -> throw new IllegalArgumentException(text);
			};
			for (int i = 0; i < 3; i++) for (int j = 0; j < 5; j++) {
				p.set(x+i,y+4-j,z,((rows.charAt(j)-'0') & (4>>i)) == 0 ? background : WHITE_CONCRETE);
			}
			if (x+3 <= end) box(p,x+3,y,z,x+3,y+4,z,background);
			if (c == 'Й') p.set(x+1,y+5,z,WHITE_CONCRETE);
			x+=4;
		}
	}

	// Последний автобус прошёл мимо. Бирюзовая остановка с бетонным козырьком и выбитой боковиной.
	// Длинная лавка, у правого края расписание и забытая сумка.
	private static void bus(Plan p) {
		site(p,7,4,SNOW_BLOCK);
		p.fill(-6,-1,-2,6,-1,2,MASONRY);
		box(p,-5,0,-2,5,3,-2,CYAN_TERRACOTTA);
		for (int s : BOTH) {
			box(p,5*s,0,-1,5*s,3,1,WHITE_CONCRETE);
			box(p,5*s,1,-1,5*s,2,0,GLASS_PANE);
		}
		p.air(-5,1,0,-5,2,0);
		canopy(p,-6,-3,6,2,4,SMOOTH_STONE);
		p.fill(-4,0,-1,2,0,-1,Parts.stair(SPRUCE_STAIRS,NORTH));
		cache(p,4,0,-1,"bus");
		p.set(4,2,-1,Parts.facing(StoryInit.CHART,SOUTH));
		box(p,-1,0,0,0,0,0,StoryInit.BOOTS);
		post(p,6,2,4,IRON_BARS);
		p.set(6,4,2,BLUE_CONCRETE);
	}

	// Водитель ушёл пешком. Оливковая кабина, длинный капот, обледеневший тент.
	// Слева мотор, справа открытый кузов с ящиками, две пары сапог под дверью.
	private static void truck(Plan p) {
		site(p,10,6,SNOW_BLOCK);
		box(p,-8,1,-1,8,1,1,BLACKSTONE);
		for (int s : BOTH) {
			for (int x : new int[]{-6,3,6}) {
				box(p,x-1,0,s*2,x+1,1,s*2,BLACK_CONCRETE);
				p.set(x,1,s*2,POLISHED_ANDESITE);
			}
			p.set(-8,2,s,SHROOMLIGHT);
			box(p,-4,2,2*s,-1,3,2*s,GREEN_TERRACOTTA);
			box(p,-4,4,2*s,-1,4,2*s,GRAY_STAINED_GLASS_PANE);
			box(p,0,2,s*2,8,3,s*2,SPRUCE_PLANKS);
			box(p,0,4,s*2,7,5,s*2,LIGHT_GRAY_WOOL);
		}
		box(p,-7,2,-1,-5,3,1,GREEN_TERRACOTTA);
		box(p,-4,2,-1,-1,2,1,GREEN_TERRACOTTA);
		box(p,-4,3,-1,-4,4,1,GLASS);
		box(p,-1,3,-1,-1,5,1,GREEN_TERRACOTTA);
		p.fill(-2,3,-1,-2,3,1,Parts.stair(BLACKSTONE_STAIRS,EAST));
		canopy(p,-4,-2,-1,2,5,GREEN_TERRACOTTA);
		canopy(p,0,-2,8,2,6,LIGHT_GRAY_WOOL);
		box(p,0,2,-1,8,2,1,OAK_PLANKS);
		cache(p,1,3,0,"fuel");
		box(p,1,3,-1,3,3,-1,BARREL);
		box(p,-3,0,3,-2,0,3,StoryInit.BOOTS);
		p.set(-8,2,0,IRON_BARS);
		p.air(-3,3,2,-3,4,2);
		p.set(8,0,1,BLACKSTONE);
		Parts.ladder(p,8,0,2,2,SOUTH);
	}

	// Участок сдали без прораба. Полосатая бытовка на колёсах с жестяной печкой.
	// В торце койка, напротив стола инструменты.
	private static void trailer(Plan p) {
		site(p,9,8,SNOW_BLOCK);
		for (int s : BOTH) box(p,s*5,0,-2,s*5,0,2,BLACK_CONCRETE);
		walls(p,-7,-3,7,3,1,4,Plan.Mix.of(YELLOW_TERRACOTTA,6,ORANGE_TERRACOTTA,1),ACACIA_LOG);
		box(p,-6,2,3,6,2,3,WHITE_CONCRETE);
		canopy(p,-8,-4,8,4,6,SMOOTH_STONE);
		canopy(p,-7,-2,7,2,7,IRON_BLOCK);
		porch(p,0,3,1,1,false);
		for (int s : BOTH) window(p,s*4,3,3,false);
		Parts.bed(p,-6,2,-2,NORTH,GRAY_BED);
		tea(p,-3,2,-1,false);
		stove(p,6,2,-2,10,false);
		cache(p,5,2,2,"hut");
		p.set(4,2,-2,STONECUTTER);
	}

	// Инспектор не поднял шлагбаум. Бело-синяя будка со стеклянным углом.
	// Слева дежурный стол, справа проезд под полосатой стрелой.
	private static void police(Plan p) {
		site(p,12,7,GRAVEL);
		walls(p,-10,-4,-2,3,0,4,MASONRY,QUARTZ_PILLAR);
		box(p,-9,2,3,-3,3,3,GLASS_PANE);
		box(p,-2,2,-3,-2,3,2,GLASS_PANE);
		canopy(p,-11,-5,-1,4,5,BLUE_CONCRETE);
		porch(p,-6,3,1,0,false);
		Plan badge = new Plan(p.random);
		sign(badge,"ГАИ",6,0,BLUE_CONCRETE);
		p.merge(badge,-6,0,0);
		tea(p,-7,1,-2,false);
		p.set(-3,1,-2,StoryInit.DESK);
		p.set(-3,2,-2,StoryInit.DEAD_RADIO);
		post(p,0,2,2,RED_CONCRETE);
		post(p,10,2,1,WHITE_CONCRETE);
		for (int i = 1; i <= 10; i++) p.set(i,2,2,i%2 == 0 ? RED_CONCRETE : WHITE_CONCRETE);
		p.set(0,3,2,REDSTONE_LAMP);
	}

	// Ночная смена ждёт дальнобойщиков. Придорожное кафе с красной вывеской и печной трубой.
	// В центре проход, по бокам столики, за стойкой хлебная печь.
	private static void troika(Plan p) {
		hall(p,10,5,BRICK,RED_NETHER_BRICKS,RED_NETHER_BRICK_STAIRS,true);
		sign(p,"ТРОЙКА",7,6,RED_TERRACOTTA);
		box(p,-11,6,6,11,6,6,RED_TERRACOTTA);
		for (int s : BOTH) {
			tea(p,5*s,1,1,true);
			tea(p,8*s,1,2,true);
		}
		box(p,-7,1,-2,6,1,-2,SPRUCE_PLANKS);
		p.set(3,2,-2,CAKE);
		stove(p,-8,1,-4,12,true);
		cache(p,8,1,-4,"village");
		Parts.tree(p,-2,1,-4);
	}

	// Геодезист оставил прибор наверху. Три сужающихся венца с диагональными раскосами.
	// Скобы вдоль центральной мачты ведут через люк к штативу.
	private static void survey(Plan p) {
		site(p,6,6,SNOW_BLOCK);
		post(p,0,0,18,SPRUCE_LOG);
		for (int i = 0; i < 3; i++) {
			int r = 4-i, y = 6*i;
			for (int s : BOTH) for (int t : BOTH) {
				box(p,r*s,y,r*t,r*s,y+6,r*t,SPRUCE_LOG);
				Parts.strut(p,r*s,y,r*t,-r*s,y+6,r*t,SPRUCE_WOOD.defaultBlockState());
			}
			p.fill(-r,y+6,-r,r,y+6,r,DECK);
			p.air(0,y+6,1,0,y+6,1);
		}
		Parts.ladder(p,0,0,18,1,SOUTH);
		p.set(-1,19,0,OAK_FENCE);
		p.set(-1,20,0,OBSERVER.defaultBlockState().setValue(FACING,NORTH));
		p.set(1,19,0,LANTERN);
	}

	// Косари бросили погрузку. Щелястый сенной сарай с высоким сеновалом.
	// Широкие ворота, по краям тюки, наверху две постели из соломы.
	private static void hay(Plan p) {
		hall(p,6,5,OLD,SPRUCE_PLANKS,SPRUCE_STAIRS,false);
		p.air(-1,1,5,1,3,5);
		for (int s : BOTH) {
			box(p,s*3,1,-4,s*5,2,3,HAY_BLOCK);
			box(p,s*4,3,-4,s*5,3,-1,HAY_BLOCK);
			box(p,6*s,1,-2,6*s,4,-2,SPRUCE_FENCE);
		}
		p.fill(-5,4,-4,5,4,0,DECK);
		box(p,-2,5,-3,-2,5,-2,HAY_BLOCK);
		box(p,2,5,-3,2,5,-2,HAY_BLOCK);
		box(p,1,1,0,1,4,0,SPRUCE_LOG);
		Parts.ladder(p,1,1,4,1,SOUTH);
		p.set(0,1,-4,COBWEB);
	}

	// Лесник починил ключ до морозов. Половинки брёвен вокруг незамёрзшего зеркала.
	// Сзади носик, по бокам венцы, спереди мостки.
	private static void spring(Plan p) {
		site(p,5,5,SNOW_BLOCK);
		box(p,-2,-3,-2,2,-1,2,SPRUCE_WOOD);
		box(p,-1,-2,-1,1,-1,1,WATER);
		for (int s : BOTH) {
			box(p,s*2,0,-2,s*2,0,2,SPRUCE_LOG);
			post(p,s*2,-2,3,SPRUCE_LOG);
		}
		box(p,-2,0,-2,2,0,-2,SPRUCE_LOG);
		p.set(0,1,-2,DISPENSER.defaultBlockState().setValue(FACING,SOUTH));
		canopy(p,-3,-3,3,-1,4,SPRUCE_PLANKS);
		p.fill(-1,-1,2,1,-1,4,DECK);
		p.set(2,1,2,LANTERN);
	}

	// Водители помнят погибшего напарника. Тёмный крест на валуне с лампадой.
	// Спереди огонь, у подножия два букета.
	private static void cross(Plan p) {
		site(p,4,4,SNOW_BLOCK);
		p.fill(-2,0,-1,2,0,1,MASONRY);
		post(p,0,0,7,DARK_OAK_LOG);
		p.fill(-2,5,0,2,5,0,Parts.log(DARK_OAK_LOG,Direction.Axis.X));
		p.fill(-1,6,0,1,6,0,DRIFT);
		p.set(0,6,0,DARK_OAK_LOG);
		p.set(0,1,1,LANTERN);
		for (int s : BOTH) p.set(s,1,1,POTTED_POPPY);
	}

	// Охотник не вернулся с путика. Низкий сруб с трофеями и навесом для шкур.
	// Койка слева, справа жаровня, у крыльца растяжка.
	private static void hunter(Plan p) {
		hall(p,5,5,OLD,DARK_OAK_PLANKS,DARK_OAK_STAIRS,false);
		Parts.bed(p,-4,1,-4,NORTH,BROWN_BED);
		tea(p,-2,1,1,false);
		stove(p,4,1,-4,10,false);
		cache(p,4,1,3,"hut");
		box(p,-2,2,-4,-1,2,-4,SPRUCE_PLANKS);
		box(p,-2,3,-4,-1,3,-4,SKELETON_SKULL);
		for (int s : BOTH) post(p,6,s*3,3,SPRUCE_FENCE);
		canopy(p,6,-3,7,3,4,SPRUCE_PLANKS);
		box(p,6,3,-2,6,3,2,BROWN_WOOL);
	}

	// Киоскёр не успел снять газеты. Павильон «Союзпечать» с выбитым окном и синим фризом.
	// Спереди лоток, сзади подшивки и две кассы на одного продавца.
	private static void press(Plan p) {
		site(p,7,7,SNOW_BLOCK);
		walls(p,-5,-3,5,3,0,4,PALE,STRIPPED_SPRUCE_LOG);
		canopy(p,-6,-4,6,4,5,BLUE_CONCRETE);
		box(p,-4,2,3,1,3,3,GLASS_PANE);
		p.air(-2,2,3,0,3,3);
		box(p,-4,1,4,1,1,4,BIRCH_PLANKS);
		for (int x : new int[]{-4,-3,1}) p.set(x,2,4,StoryInit.FILES);
		Parts.door(p,3,1,3,OAK_DOOR,SOUTH,true);
		Parts.steps(p,(x,z)->0,3,1,4,SOUTH,1,STONE_STAIRS,STONE);
		box(p,-4,1,-2,4,3,-2,BOOKSHELF);
		box(p,-2,1,1,-1,1,1,BARREL);
		p.set(-2,1,0,Parts.stair(SPRUCE_STAIRS,NORTH));
		p.set(0,4,4,Parts.facing(StoryInit.CHART,SOUTH));
	}

	// Туристы ушли до темноты. Выносная деревянная площадка с двойной трубой.
	// Подъём с юга, у северного края бинокль на поворотной стойке.
	private static void view(Plan p) {
		site(p,8,9,SNOW_BLOCK);
		for (int s : BOTH) {
			for (int z : new int[]{-5,0,4}) post(p,6*s,z,3,SPRUCE_LOG);
			box(p,7*s,4,-5,7*s,4,4,SPRUCE_FENCE);
			box(p,2*s,4,4,7*s,4,4,SPRUCE_FENCE);
		}
		p.fill(-7,3,-5,7,3,4,DECK);
		box(p,-7,4,-5,7,4,-5,SPRUCE_FENCE);
		for (int x = -1; x <= 0; x++) {
			p.set(x,4,-4,IRON_BARS);
			p.set(x,5,-4,OBSERVER.defaultBlockState().setValue(FACING,NORTH));
			p.set(x,5,-5,TINTED_GLASS);
		}
		Parts.steps(p,(x,z)->0,0,4,5,SOUTH,1,SPRUCE_STAIRS,SPRUCE_LOG);
	}

	// Лесник ушёл за дровами и оставил свет. Светлый дом под зелёной крышей с дровником.
	// Справа койка, у окна стол, у западной стены запас поленьев.
	private static void ranger(Plan p) {
		hall(p,5,4,PINE,OXIDIZED_CUT_COPPER,OXIDIZED_CUT_COPPER_STAIRS,true);
		Parts.bed(p,4,1,-3,NORTH,RED_BED);
		stove(p,-4,1,-3,10,true);
		tea(p,2,1,1,true);
		cache(p,-4,1,3,"hut");
		p.set(0,3,-3,Parts.facing(StoryInit.CHART,SOUTH));
		p.fill(-7,0,-2,-6,2,2,Parts.log(SPRUCE_LOG,Direction.Axis.X));
		p.fill(-7,3,-2,-6,3,2,DRIFT);
		Parts.tree(p,-2,1,-2);
	}

	// Электрик сорвал пломбу. Бетонная будка с наружными изоляторами и охладителем.
	// За дверью щит, вдоль правой стены батарея, в углу две сумки.
	private static void power(Plan p) {
		hall(p,5,4,MASONRY,STONE_BRICKS,STONE_BRICK_STAIRS,false);
		box(p,3,1,-3,4,3,2,IRON_BARS);
		box(p,-4,1,-3,1,3,-3,IRON_BLOCK);
		p.set(-1,2,-2,Parts.facing(StoryInit.FUSE_BOX,SOUTH));
		box(p,-4,1,2,-3,1,2,StoryInit.BOOTS);
		for (int x : new int[]{-2,0,2}) {
			box(p,x,8,0,x,10,0,IRON_BARS);
			p.set(x,11,0,QUARTZ_PILLAR);
			p.set(x,12,0,LIGHTNING_ROD);
		}
	}

	// Егери обновили название перед закрытием. Стела «Седой лес» из тёмного камня с белыми буквами.
	// Два яруса над ступенчатым цоколем, на обороте ель.
	private static void stele(Plan p) {
		site(p,12,6,SNOW_BLOCK);
		p.fill(-11,0,-2,11,1,2,MASONRY);
		box(p,-10,2,-1,10,13,0,DEEPSLATE_BRICKS);
		sign(p,"СЕДОЙ",8,1,GREEN_TERRACOTTA);
		sign(p,"ЛЕС",2,1,GREEN_TERRACOTTA);
		canopy(p,-11,-2,11,2,14,STONE_BRICKS);
		for (int i = 0; i < 6; i++) box(p,-i,11-i,-2,i,11-i,-2,GREEN_CONCRETE);
		box(p,0,2,-2,0,5,-2,SPRUCE_LOG);
	}
}
