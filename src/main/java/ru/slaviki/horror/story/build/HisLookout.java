package ru.slaviki.horror.story.build;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.story.CabinetBlock;
import ru.slaviki.horror.story.CageLampBlock;
import ru.slaviki.horror.story.DeskLampBlock;
import ru.slaviki.horror.story.PropBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.yule.GarlandBlock;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static ru.slaviki.horror.story.build.Lookouts.EDGE;
import static ru.slaviki.horror.story.build.Lookouts.IN;
import static ru.slaviki.horror.story.build.Lookouts.RAIL;
import static ru.slaviki.horror.story.build.Lookouts.WALL;

/**
 * Вышка, где хозяйничает он. Издали такая же, даже лучше: свет горит, труба дымит. Снизу вверх четыре честные улики: места генератора и
 * провода нет, а свет есть; мокрый сапог на лестнице; ведро с тряпкой у вымытых окон; сапоги в ряд, каждый на две ноги.
 * Внутри девять приборов и холодный чай. Уйти можно всегда: спуск висит прямо против двери, с другой стороны мостика.
 * Приборов сети здесь нет нарочно: для раций и терминалов этой вышки не существует, на карте парка её тоже нет.
 */
final class HisLookout {
	private HisLookout() {
	}

	static void build(Plan p, int deck, Plan.Ground ground) {
		p.mark("deck", 0, deck + 1, 0);
		p.glade(-9, -9, 9, 9, deck + 24);
		p.glade(-13, 5, -10, 7, deck + 24);
		Lookouts.frame(p, deck);
		Lookouts.platform(p, deck);
		Lookouts.stairs(p, deck, ground);
		Lookouts.room(p, deck);
		p.mark("door", -WALL, deck + 1, 1);
		Lookouts.roof(p, deck);
		inside(p, deck);
		Lookouts.rails(p, deck);
		walkway(p, deck, ground);
		// все лампы горят сами по себе
		p.blocks.replaceAll((at, state) -> state.getBlock() instanceof CageLampBlock || state.getBlock() instanceof GarlandBlock ? state.setValue(CageLampBlock.LIT, true) : state);
	}

	private static BlockState boots(Direction toes) {
		return StoryInit.BOOTS.defaultBlockState().setValue(PropBlock.FACING, toes);
	}

	private static void inside(Plan p, int deck) {
		int y = deck + 1;
		// стол на девятерых: по три прибора, в каждой тройке один полный и холодный
		for (int z = -1; z <= 1; z++) {
			p.set(0, y, z, StoryInit.TABLE);
			p.set(0, y + 1, z, MugsBlock.of(3, 0).setValue(MugsBlock.EXTRA, true));
			p.set(-1, y, z, Parts.stair(Lookouts.STEP, WEST));
			p.set(1, y, z, Parts.stair(Lookouts.STEP, EAST));
		}
		p.set(0, y, -2, Parts.stair(Lookouts.STEP, NORTH));
		p.set(0, y, 2, Parts.stair(Lookouts.STEP, SOUTH));
		// девятый стул не у стола, а в углу, лицом к двери
		p.set(IN, y, IN, Parts.stair(Lookouts.STEP, EAST));
		p.set(0, deck + 3, 0, Lookouts.lamp());

		p.chest(0, y, -IN, StoryInit.CABINET.defaultBlockState().setValue(CabinetBlock.FACING, SOUTH), Parts.loot("his"));
		p.mark("chest", 0, y, -IN);
		BlockState desk = StoryInit.DESK.defaultBlockState();
		p.set(1, y, -IN, desk.setValue(PropBlock.FACING, SOUTH));
		p.set(1, y + 1, -IN, StoryInit.FILES.defaultBlockState().setValue(PropBlock.FACING, SOUTH));
		p.set(2, y, -IN, desk.setValue(PropBlock.FACING, SOUTH));
		p.set(2, y + 1, -IN, StoryInit.DEAD_RADIO.defaultBlockState().setValue(PropBlock.FACING, SOUTH));
		p.mark("radio", 2, y + 1, -IN);
		p.set(IN, y, -IN, desk.setValue(PropBlock.FACING, SOUTH));
		p.set(IN, y + 1, -IN, StoryInit.DESK_LAMP.defaultBlockState().setValue(DeskLampBlock.FACING, SOUTH).setValue(CageLampBlock.LIT, true));
		Parts.wardrobe(p, -IN, y, -IN, EAST, Wood.SPRUCE);
		// заправлена, как в казарме: на ней никто не лежал
		Parts.bed(p, IN, y, -1, NORTH, Blocks.WHITE_BED);
		p.set(-IN, y + 1, IN, StoryInit.CLOCK.defaultBlockState().setValue(PropBlock.FACING, EAST));
		// печка у южной стены и труба с дымом
		p.set(IN - 1, y, IN, Parts.furnace(NORTH).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, true));
		p.fill(IN - 1, y + 1, IN, IN - 1, deck + 8, IN, Blocks.COBBLESTONE_WALL.defaultBlockState());
		p.set(IN - 1, deck + 8, IN, Blocks.COBBLESTONE);
		p.set(IN - 1, deck + 9, IN, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
		p.mark("smoke", IN - 1, deck + 9, IN);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			p.set(IN - 1 + side.getStepX(), deck + 9, IN + side.getStepZ(), Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, side).setValue(TrapDoorBlock.OPEN, true));
		}
	}

	private static void walkway(Plan p, int deck, Plan.Ground ground) {
		int y = deck + 1;
		p.set(EDGE, deck + 3, -EDGE, Lookouts.lamp());
		p.set(EDGE, deck + 3, EDGE, Lookouts.lamp());
		p.set(-EDGE, deck + 3, -EDGE, Lookouts.lamp());
		// сапоги в ряд вдоль северной стены, носками к стене, один к одному
		for (int x = -3; x <= 0; x++) {
			p.set(x, y, -WALL - 1, boots(SOUTH));
		}
		p.mark("boots", -1, y, -WALL - 1);
		// ведро и тряпка: окна здесь моют
		p.mark("bucket", 2, y, WALL + 1);
		p.set(2, y, WALL + 1, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 2));
		p.set(3, y, WALL + 1, Blocks.WHITE_CARPET);
		// у него светло и там, где у наших темно: огни с севера
		for (int i = -RAIL; i <= RAIL; i++) {
			Parts.garland(p, i, deck + 3, -RAIL - 1, NORTH);
		}
		// один сапог он обронил внизу, у первой ступени
		int gx = -9, gy = ground.at(gx, 4);
		p.drop(gx, gy - 1, 4, Blocks.COARSE_DIRT.defaultBlockState());
		p.set(gx, gy, 4, boots(EAST));
		p.mark("boot", gx, gy, 4);
		// площадка под генератор выложена, а самого генератора не было никогда
		int plinth = Integer.MIN_VALUE;
		for (int x = -5; x <= -3; x++) {
			for (int z = -11; z <= -9; z++) {
				plinth = Math.max(plinth, ground.at(x, z));
			}
		}
		for (int x = -5; x <= -3; x++) {
			for (int z = -11; z <= -9; z++) {
				p.drop(x, plinth - 1, z, Blocks.COBBLESTONE.defaultBlockState());
				p.set(x, plinth + 2, z, Parts.slab(Blocks.DARK_OAK_SLAB, false));
				if (x != -4 && z != -10) {
					p.fill(x, plinth, z, x, plinth + 1, z, Blocks.SPRUCE_FENCE.defaultBlockState());
				}
			}
		}
		p.mark("plinth", -4, plinth, -10);
		p.glade(-6, -12, -2, -8, deck + 24);
		// спуск с восточного края: выход, про который он не подумал или который его не беспокоит
		p.set(RAIL, deck, 0, Lookouts.PLANKS);
		ParkPlaces.zip(p, ground, RAIL, y, 0, EAST, Route.LONG);
	}
}
