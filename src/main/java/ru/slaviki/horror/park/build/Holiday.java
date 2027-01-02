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
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static ru.slaviki.horror.park.build.VillageParts.*;

final class Holiday {
	static void add(Map<String, Kit.Draw> d) {
		d.put("frost_palace",(p,g) -> palace(p));
		d.put("frost_mail",(p,g) -> mail(p));
		d.put("frost_shop",(p,g) -> workshop(p));
		d.put("frost_stable",(p,g) -> stable(p));
		d.put("frost_gate",(p,g) -> gate(p));
		d.put("frost_walk",(p,g) -> walk(p));
		d.put("frost_rink",(p,g) -> rink(p));
	}

	// Дед Мороз готовит дом к празднику. Белая резьба, красные шатры и золотые навершия.
	// От парадного крыльца ковёр к креслу, слева камин, справа ёлка, в башнях читальни.
	private static void palace(Plan p) {
		site(p,19,13,SNOW_BLOCK);
		walls(p,-10,-8,10,8,0,8,PALE,MANGROVE_LOG);
		roof(p,0,10,-8,8,9,PALE,RED_NETHER_BRICKS,RED_NETHER_BRICK_STAIRS);
		for (int s : BOTH) {
			int x = s*14;
			walls(p,x-4,-3,x+4,5,0,12,PINE,MANGROVE_LOG);
			Parts.door(p,10*s,1,1,BIRCH_DOOR,s < 0 ? EAST : WEST,false);
			box(p,x-2,1,-2,x+2,4,-2,BOOKSHELF);
			p.set(x,1,-1,LECTERN);
			p.set(x,1,3,LANTERN);
			for (int y : new int[]{2,7}) {
				window(p,x,y,5,false);
				box(p,18*s,y,0,18*s,y+2,2,YELLOW_STAINED_GLASS_PANE);
				p.set(x,y+1,4,SHROOMLIGHT);
			}
			for (int r = 5; r >= 0; r--) {
				int y = 23-r*2;
				canopy(p,x-r,1-r,x+r,1+r,y,RED_NETHER_BRICKS);
				box(p,x-r,y+1,1-r,x+r,y+1,1+r,r%2 == 0 ? CRIMSON_PLANKS : RED_NETHER_BRICKS);
				for (int k = -r; k <= r; k+=2) p.set(x+k,y+1,1+r,SNOW_BLOCK);
			}
			p.set(x,25,1,GOLD_BLOCK);
			p.set(x,26,1,END_ROD);
			for (int i : new int[]{4,8}) {
				window(p,s*i,2,8,false);
				window(p,s*i,6,8,false);
				box(p,s*i,1,7,s*i,1,7,BARREL);
				candle(p,s*i,2,7,3,true);
			}
			for (int i : new int[]{3,5,7,9}) {
				p.set(s*i,9,9,Parts.bracket(QUARTZ_STAIRS,NORTH));
				box(p,s*i,5,9,s*i,5,9,CHISELED_QUARTZ_BLOCK);
			}
			box(p,s*6,1,-7,s*8,2,-7,BOOKSHELF);
			p.set(s*7,3,-7,LANTERN);
			fir(p,s*14,10,8,true);
		}
		porch(p,0,8,3,0,true);
		roof(p,0,3,8,11,5,PALE,RED_NETHER_BRICKS,RED_NETHER_BRICK_STAIRS);
		for (int s : BOTH) p.set(4*s,6,9,AIR);
		for (int s : BOTH) post(p,3*s,11,5,QUARTZ_PILLAR);
		for (int x = -10; x <= 10; x++) Parts.lights(p,x,8,9,SOUTH);
		box(p,-2,1,-7,2,1,-5,RED_WOOL);
		box(p,-1,2,-7,1,5,-7,CRIMSON_PLANKS);
		for (int s : BOTH) p.set(s,2,-6,GOLD_BLOCK);
		p.set(0,2,-6,Parts.stair(CRIMSON_STAIRS,NORTH));
		p.set(0,6,-7,GLOWSTONE);
		stove(p,-8,1,-3,15,true);
		for (int z : new int[]{-4,-2}) box(p,-8,1,z,-8,3,z,BRICKS);
		Parts.tree(p,7,1,0);
		Parts.rug(p,-2,-4,2,7,1,YELLOW_CARPET,RED_CARPET,RED_CARPET,RED_CARPET,RED_CARPET);
		tea(p,-5,1,3,true);
		p.set(-5,1,2,Parts.stair(SPRUCE_STAIRS,NORTH));
		cache(p,9,1,-6,"castle");
	}

	// Почтальон рассортировал письма, но одно спрятал за шкафом. Светлая почта с красной каймой.
	// Шесть ячеек за стойкой, под западным окном стол разбора.
	private static void mail(Plan p) {
		hall(p,7,5,PALE,RED_NETHER_BRICKS,RED_NETHER_BRICK_STAIRS,true);
		box(p,-4,1,-1,4,1,-1,MANGROVE_PLANKS);
		box(p,-4,1,-4,4,3,-4,BOOKSHELF);
		for (int i = 0; i < 6; i++) {
			int x = i-3;
			p.set(x,2,-4,Parts.facing(StoryInit.FILES,SOUTH));
			p.mark("letter"+i,x,2,-4);
		}
		p.set(4,1,-4,StoryInit.FILES);
		p.set(4,1,-3,BARREL);
		p.set(-6,1,2,CARTOGRAPHY_TABLE);
		p.set(-6,2,2,LANTERN);
		Parts.tree(p,5,1,3);
		Parts.rug(p,-2,1,2,4,1,RED_CARPET,WHITE_CARPET);
	}

	// Мастера сушат краску на игрушечном поезде. Медная крыша, полосатые стойки.
	// Слева токарный угол, у дальней стены поезд, справа ткацкие станки.
	private static void workshop(Plan p) {
		hall(p,7,6,PINE,OXIDIZED_CUT_COPPER,OXIDIZED_CUT_COPPER_STAIRS,true);
		for (int s : BOTH) for (int y = 1; y <= 5; y++) p.set(7*s,y,6,y%2 == 0 ? WHITE_CONCRETE : RED_CONCRETE);
		box(p,-5,1,-4,5,1,-4,STRIPPED_BIRCH_WOOD);
		for (int i = -4; i <= 4; i+=2) {
			p.set(i,2,-4,i == 4 ? RED_CONCRETE : i < 0 ? GREEN_WOOL : YELLOW_WOOL);
			p.set(i,2,-3,STONE_BUTTON.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
		}
		p.set(4,3,-4,BLACKSTONE_WALL);
		p.set(-6,1,1,STONECUTTER);
		p.set(-6,1,2,CRAFTING_TABLE);
		box(p,6,1,0,6,1,2,LOOM);
		p.set(6,2,1,LANTERN);
		Parts.tree(p,-4,1,4);
		Parts.rug(p,-2,-2,2,4,1,GREEN_CARPET,WHITE_CARPET);
	}

	// Конюх подал праздничные сани. Длинная конюшня с тёплыми фонарями над воротами.
	// Стойла по бокам, в широком проходе красный кузов на железных полозьях.
	private static void stable(Plan p) {
		hall(p,10,6,PINE,RED_NETHER_BRICKS,RED_NETHER_BRICK_STAIRS,true);
		p.air(-2,1,6,2,3,6);
		for (int s : BOTH) {
			for (int z : new int[]{-5,0,5}) box(p,4*s,1,z,9*s,2,z,SPRUCE_FENCE);
			for (int z : new int[]{-3,2}) {
				box(p,s*8,1,z,s*9,1,z+1,HAY_BLOCK);
				p.set(s*5,1,z,WATER_CAULDRON);
				p.set(s*6,3,z-2,LANTERN);
			}
			box(p,s,1,-3,s,1,2,POLISHED_ANDESITE);
			p.set(s,1,3,Parts.stair(POLISHED_ANDESITE_STAIRS,SOUTH));
			box(p,s*2,2,-2,s*2,2,1,CRIMSON_TRAPDOOR);
			p.set(s*2,2,2,GOLD_BLOCK);
		}
		box(p,-1,2,-3,1,2,2,RED_WOOL);
		box(p,-1,3,-3,1,4,-3,CRIMSON_PLANKS);
		p.fill(-1,3,-2,1,3,-2,Parts.stair(CRIMSON_STAIRS,NORTH));
		p.mark("sleigh",0,2,2);
	}

	// Встречающие зажгли ледяные ворота. Ступенчатый свод, иглы и янтарная звезда.
	// Широкий проезд между двумя полыми пилонами.
	private static void gate(Plan p) {
		site(p,12,4,SNOW_BLOCK);
		for (int s : BOTH) {
			box(p,s*5,0,-2,s*9,8,2,PACKED_ICE);
			box(p,s*6,1,-1,s*8,7,1,BLUE_ICE);
			for (int y = 1; y <= 7; y+=2) p.set(s*7,y,2,SHROOMLIGHT);
			box(p,s*6,9,-1,s*8,11,1,BLUE_ICE);
			box(p,s*7,12,0,s*7,14,0,PACKED_ICE);
			for (int i = 0; i <= 4; i++) box(p,i*s,10-i,-1,i*s,11,1,PACKED_ICE);
		}
		box(p,-1,12,0,1,12,0,GLOWSTONE);
		box(p,0,11,0,0,13,0,GOLD_BLOCK);
		for (int x = -5; x <= 5; x++) Parts.lights(p,x,11,2,SOUTH);
	}

	// Садовник украсил каждую ель. Два ряда заснеженных крон и огни в камне.
	// По оси дорожка, между елями низкие фонари.
	private static void walk(Plan p) {
		site(p,10,14,SNOW_BLOCK);
		p.fill(-2,-1,-14,2,-1,14,MASONRY);
		for (int s : BOTH) {
			for (int z = -10; z <= 10; z+=10) fir(p,6*s,z,z == 0 ? 10 : 8,true);
			for (int z = -12; z <= 12; z+=4) {
				p.set(3*s,-1,z,SHROOMLIGHT);
				p.set(3*s,0,z,WHITE_CARPET);
			}
		}
	}

	// На катке только что залили лёд. Круг из голубого льда с огоньками по борту.
	// Прокат у южной кромки, в центре чистое поле.
	private static void rink(Plan p) {
		site(p,12,12,SNOW_BLOCK);
		for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) {
			int r = x*x+z*z;
			if (r <= 100) p.set(x,-1,z,PACKED_ICE);
			else if (r <= 121 && (Math.abs(x)>2 || z<0)) p.set(x,0,z,(x+z)%5 == 0 ? SHROOMLIGHT : BIRCH_PLANKS);
		}
		for (int s : BOTH) {
			box(p,s*5,0,11,s*8,0,11,BARREL);
			p.set(s*6,1,11,StoryInit.BOOTS);
			p.set(s*8,1,11,LANTERN);
		}
	}
}
