package ru.slaviki.horror.park.build;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.build.Parts;
import ru.slaviki.horror.story.build.Plan;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.CANDLES;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;

final class VillageParts {
	static final Plan.Mix PINE = Plan.Mix.of(SPRUCE_PLANKS, 6, STRIPPED_SPRUCE_WOOD, 3, STRIPPED_DARK_OAK_WOOD, 1);
	static final Plan.Mix OLD = Plan.Mix.of(DARK_OAK_PLANKS, 6, DARK_OAK_WOOD, 2, STRIPPED_DARK_OAK_WOOD, 3);
	static final Plan.Mix PALE = Plan.Mix.of(BIRCH_PLANKS, 6, STRIPPED_BIRCH_WOOD, 2, OAK_PLANKS, 1);
	static final Plan.Mix BRICK = Plan.Mix.of(BRICKS, 8, GRANITE, 2, POLISHED_GRANITE, 1);
	static final Plan.Mix MASONRY = Plan.Mix.of(STONE_BRICKS, 6, CRACKED_STONE_BRICKS, 2, ANDESITE, 1);
	static final Plan.Mix DECK = Plan.Mix.of(SPRUCE_PLANKS, 7, OAK_PLANKS, 1);
	static final Plan.Mix DRIFT = Plan.Mix.of(SNOW, 6, SNOW.defaultBlockState().setValue(LAYERS, 2), 3,
			SNOW.defaultBlockState().setValue(LAYERS, 3), 1);
	static final int[] BOTH = {-1, 1};

	static void box(Plan p, int x, int y, int z, int u, int v, int w, Block block) {
		p.fill(x,y,z,u,v,w,block.defaultBlockState());
	}

	static void post(Plan p, int x, int z, int top, Block block) {
		p.drop(x,0,z,block.defaultBlockState());
		if (top > 0) box(p,x,1,z,x,top,z,block);
	}

	static void site(Plan p, int a, int b, Block surface) {
		p.glade(-a,-b,a,b,30);
		p.cut(-a,0,-b,a,3,b);
		for (int x = -a; x <= a; x++) for (int z = -b; z <= b; z++) {
			p.drop(x,-1,z,surface.defaultBlockState());
		}
		p.mark("start",0,0,b);
	}

	static void walls(Plan p, int x1, int z1, int x2, int z2, int floor, int h, Plan.Mix mix, Block beam) {
		p.fill(x1,floor,z1,x2,floor,z2,DECK);
		for (int x : new int[]{x1,x2}) p.fill(x,floor+1,z1,x,floor+h,z2,mix);
		for (int z : new int[]{z1,z2}) {
			p.fill(x1,floor+1,z,x2,floor+h,z,mix);
			for (int x : new int[]{x1,x2}) {
				p.drop(x,floor,z,beam.defaultBlockState());
				box(p,x,floor+1,z,x,floor+h,z,beam);
			}
		}
	}

	// Полшага по высоте на блок, замкнутые фронтоны под обоими свесами.
	static void roof(Plan p, int cx, int a, int back, int front, int eave, Plan.Mix wall, Block tile, Block stairs) {
		for (int i = -a-1; i <= a+1; i++) {
			int x = cx+i, rise = a+1-Math.abs(i), y = eave + rise/2;
			for (int z : new int[]{back,front}) {
				if (y > eave) p.fill(x,eave,z,x,y-1,z,wall);
				if (rise > 0) p.set(x,y-1,z+(z == front ? 1 : -1),Parts.bracket(SPRUCE_STAIRS,z == front ? NORTH : SOUTH));
			}
			if (rise % 2 == 0 && i != 0) {
				p.fill(x,y,back-1,x,y,front+1,Parts.stair(stairs,i < 0 ? EAST : WEST));
			} else {
				box(p,x,y,back-1,x,y,front+1,tile);
				p.fill(x,y+1,back-1,x,y+1,front+1,DRIFT);
			}
		}
		for (int s : BOTH) {
			int x = cx+s*(a+1);
			box(p,x,eave-2,back+1,x,eave-1,back+1,PACKED_ICE);
			p.set(x,eave-1,front-1,ICE);
		}
	}

	static void canopy(Plan p, int x1, int z1, int x2, int z2, int y, Block block) {
		box(p,x1,y,z1,x2,y,z2,block);
		for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) {
			p.add(x,y+1,z,DRIFT.pick(p.random));
		}
	}

	static void porch(Plan p, int x, int z, int w, int floor, boolean glow) {
		p.fill(x-w,floor,z+1,x+w,floor,z+2,DECK);
		for (int s : BOTH) {
			int end = x+w*s;
			p.drop(end,floor,z+2,SPRUCE_LOG.defaultBlockState());
			box(p,end,floor+1,z+2,end,floor+3,z+2,SPRUCE_FENCE);
			p.set(end,floor+3,z+1,Parts.bracket(SPRUCE_STAIRS,NORTH));
		}
		canopy(p,x-w,z+1,x+w,z+2,floor+4,DARK_OAK_PLANKS);
		for (int i = x-w; i <= x+w; i++) {
			if (glow) Parts.lights(p,i,floor+4,z+3,SOUTH);
			else Parts.garland(p,i,floor+4,z+3,SOUTH);
		}
		Parts.door(p,x,floor+1,z,SPRUCE_DOOR,SOUTH,false);
		Parts.steps(p,(u,v) -> 0,x,floor+1,z+3,SOUTH,1,SPRUCE_STAIRS,COBBLESTONE);
	}

	static void window(Plan p, int x, int y, int z, boolean boarded) {
		box(p,x,y,z,x,y+1,z,GLASS_PANE);
		p.set(x,y-1,z+1,Parts.slab(SPRUCE_SLAB,true));
		p.set(x,y,z+1,SNOW);
		for (int s : BOTH) box(p,x+s,y,z+1,x+s,y+1,z+1,STRIPPED_BIRCH_LOG);
		p.set(x,y+2,z+1,Parts.bracket(BIRCH_STAIRS,NORTH));
		if (boarded) p.fill(x-1,y+1,z+1,x+1,y+1,z+1,Parts.log(SPRUCE_LOG,Direction.Axis.X));
	}

	static void hall(Plan p, int a, int b, Plan.Mix wall, Block tile, Block stairs, boolean warm) {
		site(p,a+2,b+4,SNOW_BLOCK);
		walls(p,-a,-b,a,b,0,5,wall,SPRUCE_LOG);
		roof(p,0,a,-b,b,6,wall,tile,stairs);
		porch(p,0,b,2,0,warm);
		for (int s : BOTH) {
			window(p,s*(a-2),2,b,!warm);
			box(p,s*a,2,-1,s*a,3,1,GLASS_PANE);
			if (warm) p.set(s*(a-1),4,-b+1,SHROOMLIGHT);
		}
	}

	static void stove(Plan p, int x, int y, int z, int top, boolean hot) {
		p.set(x,y,z,Parts.furnace(SOUTH).setValue(LIT,hot));
		p.fill(x,y+1,z,x,top,z,BRICK);
		p.set(x,top+1,z,BRICK_WALL);
	}

	static void candle(Plan p, int x, int y, int z, int count, boolean lit) {
		p.set(x,y,z,RED_CANDLE.defaultBlockState().setValue(CANDLES,count).setValue(LIT,lit));
	}

	static void tea(Plan p, int x, int y, int z, boolean lit) {
		p.set(x-1,y,z,ModBlocks.table("spruce","none",OAK_SLAB));
		p.set(x,y,z,ModBlocks.table("spruce","none",SPRUCE_SLAB));
		p.set(x+1,y,z,ModBlocks.table("spruce","none",OAK_SLAB));
		p.set(x-1,y+1,z,ModBlocks.crockery("wood_crockery_combo",SOUTH,Parts.facing(Decor.DISHES,SOUTH)));
		p.set(x+1,y+1,z,ModBlocks.jamJar(SOUTH,2,FLOWER_POT.defaultBlockState()));
		candle(p,x,y+1,z,1,lit);
		p.set(x,y,z+1,ModBlocks.chair("spruce",NORTH,"none",SPRUCE_STAIRS));
	}

	static void cache(Plan p, int x, int y, int z, String table) {
		p.chest(x,y,z,Parts.barrel(SOUTH),Parts.loot(table));
	}

	static void lamp(Plan p, int x, int y, int z) {
		p.set(x,y,z,REDSTONE_LAMP);
		p.mark("lamp0",x,y,z);
	}

	static void fir(Plan p, int x, int z, int h, boolean bright) {
		post(p,x,z,h-1,SPRUCE_LOG);
		BlockState leaves = SPRUCE_LEAVES.defaultBlockState().setValue(PERSISTENT,true);
		for (int y = 2; y <= h; y++) {
			int r = Math.min(3,(h-y+1)/2);
			for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) {
				if (Math.abs(i)+Math.abs(j) > r+1) continue;
				p.set(x+i,y,z+j,bright && Math.abs(i)==r && j==0 && y%2==0 ? SHROOMLIGHT.defaultBlockState() : leaves);
				p.set(x+i,y+1,z+j,SNOW);
			}
			if (bright && r > 0 && y%2 == 0) {
				p.set(x,y,z+r,RED_WOOL);
				Parts.lights(p,x,y,z+r+1,SOUTH);
			}
		}
		if (bright) p.set(x,h+1,z,GLOWSTONE);
	}
}
