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
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DELAY;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.EAST_REDSTONE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WEST_REDSTONE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.NORTH_REDSTONE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SOUTH_REDSTONE;
import static net.minecraft.world.level.block.state.properties.RedstoneSide.SIDE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static ru.slaviki.horror.park.build.VillageParts.*;

final class LakeCamp {
	static void add(Map<String, Kit.Draw> d) {
		d.put("lake_net",(p,g) -> fisher(p,CYAN_TERRACOTTA,COBWEB,true));
		d.put("lake_pike",(p,g) -> fisher(p,BLUE_TERRACOTTA,BARREL,false));
		d.put("lake_oar",(p,g) -> fisher(p,WHITE_TERRACOTTA,CRAFTING_TABLE,true));
		d.put("lake_smoke",(p,g) -> fisher(p,RED_TERRACOTTA,SMOKER,true));
		d.put("lake_watch",(p,g) -> fisher(p,GREEN_TERRACOTTA,CARTOGRAPHY_TABLE,false));
		d.put("lake_ice",(p,g) -> ice(p));
		d.put("lake_boats",(p,g) -> boats(p));
		d.put("lake_dryer",(p,g) -> dryer(p));
		d.put("lake_pier",(p,g) -> pier(p));
		d.put("lake_light",(p,g) -> beacon(p));
		d.put("camp_red",(p,g) -> dorm(p,RED_BED,RED_CONCRETE));
		d.put("camp_blue",(p,g) -> dorm(p,BLUE_BED,BLUE_CONCRETE));
		d.put("camp_gold",(p,g) -> dorm(p,YELLOW_BED,YELLOW_CONCRETE));
		d.put("camp_food",(p,g) -> dining(p));
		d.put("camp_radio",(p,g) -> radio(p));
		d.put("camp_flag",(p,g) -> flag(p));
		d.put("camp_horn",(p,g) -> horn(p));
		d.put("camp_arbor",(p,g) -> arbor(p));
		d.put("camp_gate",(p,g) -> gate(p));
	}

	// Артель ушла на лёд без снастей. Крашеный пояс, высокие сваи, площадка над снегом.
	// У западной стены койка, на востоке печь и стол, под настилом пустые бочки.
	private static void fisher(Plan p, Block paint, Block gear, boolean warm) {
		site(p,7,9,SNOW_BLOCK);
		for (int x : new int[]{-5,0,5}) for (int z : new int[]{-3,0,3}) post(p,x,z,2,SPRUCE_LOG);
		walls(p,-5,-3,5,3,2,4,warm ? PINE : OLD,SPRUCE_LOG);
		box(p,-4,6,3,4,6,3,paint);
		roof(p,0,5,-3,3,7,PINE,DARK_OAK_PLANKS,DARK_OAK_STAIRS);
		porch(p,0,3,2,2,warm);
		for (int s : BOTH) {
			window(p,s*3,4,3,!warm);
			box(p,s*4,0,0,s*4,0,1,BARREL);
			box(p,s*5,4,-1,s*5,5,0,GLASS_PANE);
		}
		Parts.bed(p,-4,3,-2,NORTH,BLUE_BED);
		stove(p,4,3,-2,12,warm);
		tea(p,2,3,0,warm);
		cache(p,-4,3,1,"pier");
		p.set(-2,3,-2,gear);
		Parts.rug(p,-2,0,0,2,3,BLUE_CARPET,WHITE_CARPET);
		lamp(p,0,5,3);
	}

	// Рыбак не вынул леску. Маленькая будка с ледяным фартуком и окрашенным коньком.
	// Под лавкой снасти, напротив единственной лунки две табуретки.
	private static void ice(Plan p) {
		site(p,7,7,PACKED_ICE);
		walls(p,-3,-3,3,3,-1,4,PINE,SPRUCE_LOG);
		roof(p,0,3,-3,3,4,PINE,RED_NETHER_BRICKS,RED_NETHER_BRICK_STAIRS);
		Parts.door(p,0,0,3,OAK_DOOR,SOUTH,false);
		box(p,-1,1,-3,1,2,-3,GLASS_PANE);
		box(p,-1,-4,-2,1,-1,0,PACKED_ICE);
		box(p,0,-3,-1,0,-1,-1,WATER);
		p.mark("hole",0,-1,-1);
		for (int s : BOTH) p.set(s,0,0,SPRUCE_SLAB);
		cache(p,2,0,-2,"pier");
		p.set(2,1,-2,LANTERN);
		p.set(-2,0,2,WATER_CAULDRON);
		p.set(-2,1,3,GLASS_PANE);
		Parts.steps(p,(x,z)->0,0,0,4,SOUTH,1,SPRUCE_STAIRS,SPRUCE_LOG);
	}

	// Лодочник застрял посреди ремонта. Просмолённый эллинг с распахнутыми воротами.
	// На козлах киль и борта, у стены лишнее весло.
	private static void boats(Plan p) {
		hall(p,6,5,OLD,DEEPSLATE_TILES,DEEPSLATE_TILE_STAIRS,false);
		p.air(-1,1,5,1,3,5);
		for (int s : BOTH) {
			box(p,-2,1,s*2,2,1,s*2,SPRUCE_LOG);
			p.fill(s,2,-2,s,2,2,Parts.stair(OAK_STAIRS,s < 0 ? WEST : EAST));
			p.set(0,2,3*s,Parts.stair(OAK_STAIRS,s < 0 ? NORTH : SOUTH));
		}
		box(p,0,2,-2,0,2,2,OAK_SLAB);
		for (int z : new int[]{-3,0,3}) {
			box(p,-5,1,z,-5,3,z,OAK_FENCE);
			p.set(-5,4,z,OAK_TRAPDOOR);
		}
		cache(p,5,1,-4,"pier");
	}

	// Сети промёрзли на жердях. Рваная белая сетка под лиственничной перекладиной.
	// Два пролёта вдоль берега, под ними катушки.
	private static void dryer(Plan p) {
		site(p,6,4,SNOW_BLOCK);
		for (int x : new int[]{-5,0,5}) post(p,x,0,4,SPRUCE_LOG);
		p.fill(-6,4,0,6,4,0,Parts.log(SPRUCE_LOG,Direction.Axis.X));
		for (int x = -4; x <= 4; x++) if (x != 0) {
			box(p,x,1+Math.abs(x)%3,0,x,3,0,COBWEB);
			p.set(x,0,-1,Parts.barrel(UP));
		}
		p.fill(-6,5,0,6,5,0,DRIFT);
	}

	// У причала остался один швартов. Т-образный настил на сваях, белые кнехты.
	// Трап с берега, с дальнего конца лестница на лёд.
	private static void pier(Plan p) {
		site(p,7,7,PACKED_ICE);
		p.fill(-2,0,-5,2,0,5,DECK);
		p.fill(-6,0,-6,6,0,-3,DECK);
		for (int s : BOTH) {
			for (int z : new int[]{0,5}) post(p,2*s,z,1,SPRUCE_LOG);
			post(p,6*s,-5,1,STRIPPED_BIRCH_LOG);
			p.set(6*s,2,-5,LANTERN);
		}
		p.fill(2,1,1,2,1,4,CHAIN.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
		Parts.ladder(p,0,0,0,-7,NORTH);
		Parts.steps(p,(x,z)->0,0,1,6,SOUTH,1,SPRUCE_STAIRS,SPRUCE_LOG);
	}

	// Смотритель бросил маяк на автономном питании. Полосатая опора, рубиновый огонь.
	// Под фонарём кольцо с факелом и двумя повторителями, по восемь тактов на полупериод.
	private static void beacon(Plan p) {
		site(p,4,4,PACKED_ICE);
		for (int y = 0; y < 11; y++) box(p,-1,y,-1,1,y,1,y/3%2 == 0 ? WHITE_CONCRETE : RED_CONCRETE);
		box(p,-2,11,-2,2,11,2,IRON_BLOCK);
		Parts.ladder(p,0,0,11,2,SOUTH);
		BlockState wire = REDSTONE_WIRE.defaultBlockState();
		p.set(-1,12,1,IRON_BLOCK);
		p.set(0,12,1,Parts.facing(REDSTONE_WALL_TORCH,EAST));
		p.set(1,12,1,wire.setValue(WEST_REDSTONE,SIDE).setValue(NORTH_REDSTONE,SIDE));
		p.set(1,12,0,wire.setValue(SOUTH_REDSTONE,SIDE).setValue(NORTH_REDSTONE,SIDE));
		p.set(1,12,-1,wire.setValue(SOUTH_REDSTONE,SIDE).setValue(WEST_REDSTONE,SIDE));
		p.set(0,12,-1,Parts.facing(REPEATER,EAST).setValue(DELAY,4));
		p.set(-1,12,-1,wire.setValue(EAST_REDSTONE,SIDE).setValue(SOUTH_REDSTONE,SIDE));
		p.set(-1,12,0,Parts.facing(REPEATER,NORTH).setValue(DELAY,4));
		p.set(0,13,1,REDSTONE_LAMP);
		for (int s : BOTH) box(p,2*s,12,-2,2*s,13,2,RED_STAINED_GLASS);
		box(p,-1,12,2,1,13,2,RED_STAINED_GLASS);
		canopy(p,-2,-2,2,2,14,RED_CONCRETE);
		p.set(0,16,0,LIGHTNING_ROD);
	}

	// На отбое отозвались девять ребят. Светлые казармы с полосой в цвет отряда.
	// По четыре койки с каждой стороны, у каждой пары окно, девятая тумба в торце.
	private static void dorm(Plan p, Block bed, Block stripe) {
		hall(p,10,7,PALE,SPRUCE_PLANKS,SPRUCE_STAIRS,true);
		box(p,-9,5,7,9,5,7,stripe);
		for (int i = 0; i < 8; i++) {
			int s = i < 4 ? -1 : 1, z = -5+3*(i%4);
			Parts.bed(p,s*9,1,z,s < 0 ? WEST : EAST,bed);
			p.mark("bunk"+i,s*9,1,z);
			p.set(s*9,1,z+1,BARREL);
			p.set(s*9,2,z+1,FLOWER_POT);
			if (i%2 == 0) {
				box(p,s*10,2,z,s*10,3,z+2,GLASS_PANE);
				p.mark("pane"+i/2,s*10,3,z+1);
				box(p,s*11,1,z,s*11,1,z+2,SPRUCE_PLANKS);
				p.fill(s*11,2,z,s*11,2,z+2,DRIFT);
			}
		}
		cache(p,0,1,-6,"camp");
		p.set(0,2,-6,FLOWER_POT);
		Parts.rug(p,-2,-4,2,5,1,WHITE_CARPET,RED_CARPET,GRAY_CARPET);
		p.set(-4,1,-6,StoryInit.BOOTS);
		Parts.tree(p,5,1,-5);
	}

	// Повара разлили лишнюю порцию. Белёный зал с парой вытяжных труб.
	// Четыре длинных стола, раздача и открытая кухня за ней.
	private static void dining(Plan p) {
		hall(p,11,8,PALE,WEATHERED_CUT_COPPER,WEATHERED_CUT_COPPER_STAIRS,true);
		for (int s : BOTH) {
			stove(p,s*8,1,-7,12,true);
			for (int z : new int[]{0,4}) for (int x = 3; x <= 8; x++) {
				p.set(x*s,1,z,BIRCH_PLANKS);
				p.set(x*s,2,z,FLOWER_POT);
				p.set(x*s,1,z+1,Parts.stair(SPRUCE_STAIRS,SOUTH));
			}
		}
		box(p,-8,1,-3,8,1,-3,SMOOTH_QUARTZ);
		p.set(0,2,-3,FLOWER_POT);
		for (int x : new int[]{-6,-3,3,6}) p.set(x,2,-3,CAKE);
		cache(p,0,1,-7,"camp");
	}

	// Женя оставил ленту крутиться. Штаб с решётчатой мачтой и рупором.
	// Слева карты и место вожатого, справа за дверью радиорубка и вторая пара сапог.
	private static void radio(Plan p) {
		hall(p,8,5,PINE,RED_NETHER_BRICKS,RED_NETHER_BRICK_STAIRS,true);
		box(p,2,1,-4,2,5,4,STRIPPED_BIRCH_WOOD);
		Parts.door(p,2,1,1,SPRUCE_DOOR,EAST,false);
		tea(p,-4,1,0,true);
		p.set(-4,3,-4,Parts.facing(StoryInit.CHART,SOUTH));
		box(p,4,1,-4,7,1,-4,SPRUCE_PLANKS);
		p.set(5,2,-4,Parts.facing(StoryInit.DEAD_RADIO,SOUTH));
		p.mark("console",5,2,-4);
		p.set(6,2,-4,StoryInit.FILES);
		p.set(5,1,-2,Parts.stair(SPRUCE_STAIRS,SOUTH));
		box(p,6,1,3,7,1,3,StoryInit.BOOTS);
		box(p,-6,7,-3,-6,16,-3,IRON_BARS);
		box(p,-8,15,-3,-4,15,-3,IRON_BARS);
		speaker(p,0,6,6);
		p.mark("speaker",0,6,6);
	}

	private static void speaker(Plan p, int x, int y, int z) {
		p.set(x,y,z,NOTE_BLOCK);
		p.set(x,y,z+1,DROPPER.defaultBlockState().setValue(FACING,SOUTH));
	}

	// На линейку никто не вышел. Белый флагшток и красное полотнище над трибуной.
	// У северной кромки подиум, на снегу полосы для отрядов.
	private static void flag(Plan p) {
		site(p,11,8,SNOW_BLOCK);
		p.fill(-4,0,-7,4,0,-4,DECK);
		post(p,0,-6,15,IRON_BARS);
		box(p,1,13,-6,5,15,-6,RED_WOOL);
		box(p,5,12,-6,6,14,-6,RED_WOOL);
		p.set(0,1,-4,LECTERN);
		for (int z = -1; z <= 5; z+=2) box(p,-9,-1,z,9,-1,z,SMOOTH_STONE);
	}

	// Дежурный оставил рупор включённым. Столб с жестяным раструбом.
	// Щиток внизу, динамик над проходом.
	private static void horn(Plan p) {
		site(p,2,2,SNOW_BLOCK);
		post(p,0,0,8,SPRUCE_LOG);
		speaker(p,0,7,1);
		p.set(0,2,1,Parts.facing(StoryInit.FUSE_BOX,SOUTH));
		p.set(0,9,0,SNOW);
	}

	// Вожатые не допили чай. Сквозная беседка с бревенчатыми углами.
	// Стол на помосте, по краям низкая решётка.
	private static void arbor(Plan p) {
		site(p,6,6,SNOW_BLOCK);
		p.fill(-4,0,-4,4,0,4,DECK);
		for (int s : BOTH) {
			box(p,4*s,1,-4,4*s,1,4,BIRCH_FENCE);
			for (int z : new int[]{-4,4}) post(p,4*s,z,5,SPRUCE_LOG);
		}
		roof(p,0,4,-4,4,5,PINE,SPRUCE_PLANKS,SPRUCE_STAIRS);
		tea(p,0,1,-1,true);
		Parts.steps(p,(x,z)->0,0,1,5,SOUTH,1,SPRUCE_STAIRS,SPRUCE_LOG);
	}

	// Путёвки кончились. Красная арка со знаком ели между двумя пилонами.
	// По центру проезд шириной семь блоков, по бокам ограда.
	private static void gate(Plan p) {
		site(p,12,4,SNOW_BLOCK);
		for (int s : BOTH) {
			box(p,4*s,0,-1,5*s,7,1,QUARTZ_PILLAR);
			box(p,6*s,0,0,12*s,2,0,SPRUCE_FENCE);
			fir(p,9*s,-2,7,true);
		}
		canopy(p,-6,-1,6,1,7,RED_CONCRETE);
		for (int i = 0; i <= 2; i++) box(p,-i,10-i,0,i,10-i,0,GREEN_CONCRETE);
		for (int x = -5; x <= 5; x++) Parts.lights(p,x,7,2,SOUTH);
	}
}
