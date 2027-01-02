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
import static ru.slaviki.horror.park.build.VillageParts.*;

final class Yards {
	static void add(Map<String, Kit.Draw> d) {
		d.put("ked_mezzanine", (p,g) -> mezzanine(p,true,BOOKSHELF));
		d.put("ked_watch", (p,g) -> lodge(p,false,GRINDSTONE));
		d.put("ked_teacher", (p,g) -> teacher(p,true));
		d.put("ked_twins", (p,g) -> twins(p,true));
		d.put("ked_veranda", (p,g) -> fifth(p,true,COMPOSTER));
		d.put("ked_tailor", (p,g) -> fifth(p,false,LOOM));
		d.put("ked_baker", (p,g) -> mezzanine(p,true,SMOKER));
		d.put("ked_postman", (p,g) -> lodge(p,true,CARTOGRAPHY_TABLE));
		d.put("ked_driver", (p,g) -> fifth(p,true,SMITHING_TABLE));
		d.put("fir_reader", (p,g) -> teacher(p,false));
		d.put("fir_empty", (p,g) -> mezzanine(p,false,COBWEB));
		d.put("fir_twins", (p,g) -> twins(p,false));
		d.put("fir_guard", (p,g) -> lodge(p,false,CAULDRON));
		d.put("fir_silent", (p,g) -> fifth(p,false,NOTE_BLOCK));
		d.put("fir_bellman", (p,g) -> lodge(p,false,ANVIL));
		d.put("ked_wire", (p,g) -> wire(p));
		d.put("ked_well", (p,g) -> well(p));
	}

	// Хозяева заперли сарай, но оставили инструменты у поленницы. Низкий тёс и тёмная ограда.
	// По задней меже сарай и дрова, от калитки тропа к сеням.
	private static void yard(Plan p, int gate, Block tool, boolean warm) {
		site(p,10,10,SNOW_BLOCK);
		for (int s : BOTH) {
			box(p,10*s,0,-10,10*s,0,10,SPRUCE_FENCE);
			box(p,-10,0,10*s,10,0,10*s,SPRUCE_FENCE);
			for (int z = -10; z <= 10; z+=5) post(p,s*10,z,1,SPRUCE_LOG);
			post(p,gate+s*2,10,1,DARK_OAK_LOG);
			p.set(gate+s*2,2,10,warm ? LANTERN : SNOW);
		}
		p.air(gate-1,0,10,gate+1,0,10);
		p.fill(gate-1,-1,5,gate+1,-1,10,Plan.Mix.of(GRAVEL,3,COARSE_DIRT,2,SNOW_BLOCK,5));
		walls(p,-8,-9,-4,-6,-1,4,OLD,SPRUCE_LOG);
		Parts.door(p,-6,0,-6,OAK_DOOR,SOUTH,false);
		canopy(p,-9,-10,-3,-5,4,SPRUCE_PLANKS);
		box(p,-8,3,-9,-4,3,-6,DARK_OAK_PLANKS);
		p.set(-7,0,-8,BARREL);
		p.set(-5,0,-8,CRAFTING_TABLE);
		p.set(-5,1,-8,FLOWER_POT);
		p.set(-7,1,-8,FLOWER_POT);
		p.fill(2,0,-9,7,1,-8,Parts.log(SPRUCE_LOG,Direction.Axis.Z));
		p.fill(3,2,-9,6,2,-8,Parts.log(BIRCH_LOG,Direction.Axis.Z));
		p.fill(3,3,-9,6,3,-8,DRIFT);
		p.set(8,0,-7,tool);
		if (warm) fir(p,-8,7,5,true);
		else {
			box(p,-9,0,6,-7,0,8,SNOW);
			p.set(-8,0,7,StoryInit.BOOTS);
		}
		p.mark("start",gate,0,10);
	}

	private static void room(Plan p, int l, int r, boolean warm, Block bed) {
		String wood = warm ? "spruce" : "dark_oak";
		String color = bed == RED_BED ? "red" : bed == BLUE_BED ? "blue" : bed == WHITE_BED ? "white" : "brown";
		ModBlocks.placeBed(p,l,1,-3,NORTH,wood,color,bed);
		tea(p,r-1,1,1,warm);
		stove(p,r,1,-3,11,warm);
		cache(p,l,1,2,"village");
		Parts.rug(p,l+1,-1,r-2,1,1,GRAY_CARPET,warm ? RED_CARPET : BROWN_CARPET);
	}

	// Переписчица, пекарь и пропавший жилец спали под самой крышей. Белый мезонин над срубом.
	// Внизу стол и печь, по западной стене лестница, наверху спальня с окном во двор.
	private static void mezzanine(Plan p, boolean warm, Block job) {
		yard(p,0,job,warm);
		Plan.Mix wood = warm ? PINE : OLD;
		walls(p,-5,-4,5,4,0,5,wood,SPRUCE_LOG);
		roof(p,0,5,-4,4,6,wood,DARK_OAK_PLANKS,DARK_OAK_STAIRS);
		porch(p,0,4,2,0,warm);
		for (int s : BOTH) window(p,3*s,2,4,!warm);
		p.fill(-4,5,-3,4,5,3,DECK);
		p.air(-2,6,-2,2,10,5);
		walls(p,-2,-2,2,4,5,4,PALE,DARK_OAK_LOG);
		roof(p,0,2,-2,4,10,PALE,SPRUCE_PLANKS,SPRUCE_STAIRS);
		window(p,0,7,4,!warm);
		p.air(-1,5,-1,-1,5,-1);
		box(p,-1,1,-2,-1,5,-2,SPRUCE_LOG);
		Parts.ladder(p,-1,1,6,-1,SOUTH);
		ModBlocks.placeBed(p,1,6,0,NORTH,warm ? "spruce" : "dark_oak","white",WHITE_BED);
		box(p,-1,6,2,0,6,2,BARREL);
		for (int x = -1; x <= 0; x++) p.set(x,7,2,FLOWER_POT);
		tea(p,2,1,0,warm);
		cache(p,-4,1,1,"village");
		stove(p,4,1,-3,10,warm);
		p.set(-4,1,-2,job);
		if (job == SMOKER) box(p,-4,2,-2,-4,10,-2,BRICKS);
		Parts.rug(p,-2,1,0,3,1,RED_CARPET,WHITE_CARPET);
		lamp(p,0,4,4);
	}

	// В пятистенке зашили одну дверь после переписи. Стеклянная веранда под медной кровлей.
	// Слева спальня, справа кухня с рабочим углом, у входа мокрые сапоги.
	private static void fifth(Plan p, boolean warm, Block job) {
		yard(p,2,job,warm);
		Plan.Mix wood = warm ? PINE : OLD;
		walls(p,-6,-4,6,3,0,5,wood,DARK_OAK_LOG);
		roof(p,0,6,-4,3,6,wood,SPRUCE_PLANKS,SPRUCE_STAIRS);
		box(p,-1,1,-3,-1,5,2,SPRUCE_PLANKS);
		Parts.door(p,-1,1,0,BIRCH_DOOR,EAST,false);
		ModBlocks.placeBed(p,-5,1,-3,NORTH,warm ? "spruce" : "dark_oak","gray",GRAY_BED);
		box(p,-3,1,-3,-2,1,-3,BOOKSHELF);
		for (int x = -3; x <= -2; x++) p.set(x,2,-3,FLOWER_POT);
		window(p,-4,2,3,!warm);
		tea(p,3,1,0,warm);
		stove(p,5,1,-3,11,warm);
		p.set(0,1,-3,job);
		cache(p,1,1,-3,"village");
		walls(p,0,3,5,6,0,3,PALE,SPRUCE_LOG);
		Parts.door(p,2,1,3,OAK_DOOR,SOUTH,false);
		box(p,1,2,6,4,3,6,GLASS_PANE);
		box(p,5,2,4,5,3,5,GLASS_PANE);
		canopy(p,0,3,6,7,4,WEATHERED_CUT_COPPER);
		Parts.door(p,2,1,6,SPRUCE_DOOR,SOUTH,false);
		Parts.steps(p,(x,z)->0,2,1,7,SOUTH,1,SPRUCE_STAIRS,COBBLESTONE);
		for (int x : new int[]{1,4}) p.set(x,1,4,StoryInit.BOOTS);
		lamp(p,2,3,6);
		for (int x = 0; x <= 5; x++) Parts.garland(p,x,4,8,SOUTH);
	}

	// Сторож ушёл на обход. Узкая тёмная избушка с дозорной площадкой и флюгером.
	// Кровать за печью, у окна стол, снаружи скобы на настил.
	private static void lodge(Plan p, boolean warm, Block job) {
		yard(p,0,job,warm);
		walls(p,-4,-4,4,4,0,4,OLD,SPRUCE_LOG);
		roof(p,0,4,-4,4,5,OLD,DEEPSLATE_TILES,DEEPSLATE_TILE_STAIRS);
		porch(p,0,4,1,0,warm);
		window(p,-2,2,4,!warm);
		room(p,-3,3,warm,BROWN_BED);
		p.set(0,1,-3,job);
		for (int x : new int[]{5,8}) for (int z : new int[]{-2,1}) post(p,x,z,8,SPRUCE_LOG);
		box(p,5,6,-2,8,6,1,SPRUCE_PLANKS);
		for (int x : new int[]{5,8}) box(p,x,7,-2,x,7,1,SPRUCE_FENCE);
		box(p,5,7,-2,8,7,-2,SPRUCE_FENCE);
		box(p,6,0,1,6,6,1,SPRUCE_LOG);
		Parts.ladder(p,6,0,6,2,SOUTH);
		canopy(p,5,-2,9,2,9,DARK_OAK_PLANKS);
		box(p,8,10,0,8,11,0,IRON_BARS);
		p.set(7,11,0,RED_WOOL);
		lamp(p,0,3,4);
	}

	// Две семьи заперли барак одновременно. Длинный дощатый фасад под общей крышей.
	// Глухая перегородка посередине, отдельные печи, двери и кровати.
	private static void twins(Plan p, boolean warm) {
		yard(p,0,BARREL,warm);
		walls(p,-8,-4,8,4,0,4,warm ? PINE : OLD,SPRUCE_LOG);
		roof(p,0,8,-4,4,5,OLD,DARK_OAK_PLANKS,DARK_OAK_STAIRS);
		box(p,0,1,-3,0,8,3,SPRUCE_PLANKS);
		for (int s : BOTH) {
			porch(p,s*4,4,1,0,warm);
			window(p,s*6,2,4,!warm);
			room(p,s*4-3,s*4+3,warm,s < 0 ? BLUE_BED : RED_BED);
		}
		lamp(p,0,3,4);
		p.mark("start",0,0,9);
	}

	// Учительница продолжала ставить двойки пустому классу. Светлый дом с зелёным коньком.
	// Библиотека слева от центрального прохода, стол с двумя чернильницами справа.
	private static void teacher(Plan p, boolean warm) {
		yard(p,0,LECTERN,warm);
		walls(p,-6,-4,6,4,0,5,warm ? PALE : OLD,DARK_OAK_LOG);
		roof(p,0,6,-4,4,6,PALE,OXIDIZED_CUT_COPPER,OXIDIZED_CUT_COPPER_STAIRS);
		porch(p,0,4,2,0,warm);
		for (int s : BOTH) window(p,s*4,2,4,!warm);
		room(p,-5,5,warm,WHITE_BED);
		box(p,-3,1,-3,0,3,-3,BOOKSHELF);
		p.set(-2,1,-2,LECTERN);
		p.set(-3,1,1,Parts.stair(OAK_STAIRS,NORTH));
		p.set(-4,1,3,BARREL);
		candle(p,-4,2,3,2,warm);
		lamp(p,0,4,4);
	}

	// Линия оборвалась у последнего двора. Два смоляных столба с двойной траверсой.
	// Два пролёта цепи над проходом, снизу щиток.
	private static void wire(Plan p) {
		p.glade(-10,-2,10,2,16);
		for (int x : new int[]{-10,0,10}) {
			post(p,x,0,7,DARK_OAK_LOG);
			p.fill(x,7,-2,x,7,2,Parts.log(SPRUCE_LOG,Direction.Axis.Z));
			for (int s : BOTH) p.set(x,8,s*2,POLISHED_DIORITE);
		}
		for (int s : BOTH) for (int x = -9; x <= 9; x++) {
			if (x != 0) p.set(x,8,s*2,CHAIN.defaultBlockState().setValue(AXIS,Direction.Axis.X));
		}
		p.set(0,2,1,Parts.facing(StoryInit.FUSE_BOX,SOUTH));
		p.mark("start",2,0,2);
	}

	// Воду больше не берут. Над каменным кольцом остался ворот под двускатным навесом.
	// В центре шахта, у южного края два ведра.
	private static void well(Plan p) {
		site(p,4,4,SNOW_BLOCK);
		p.fill(-2,-3,-2,2,0,2,MASONRY);
		box(p,-1,-2,-1,1,-1,1,WATER);
		p.air(-1,0,-1,1,0,1);
		for (int s : BOTH) post(p,s*2,0,4,SPRUCE_LOG);
		p.fill(-1,2,0,1,2,0,Parts.log(OAK_LOG,Direction.Axis.X));
		box(p,0,0,0,0,1,0,CHAIN);
		roof(p,0,2,-1,1,4,PINE,SPRUCE_PLANKS,SPRUCE_STAIRS);
		box(p,2,0,3,3,0,3,CAULDRON);
	}
}
