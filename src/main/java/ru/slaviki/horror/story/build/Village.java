package ru.slaviki.horror.story.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.yule.GiftBlock;
import ru.slaviki.horror.story.yule.SnowmanBlock;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static ru.slaviki.horror.story.build.Parts.AIR;

/**
 * Выселки: пять дворов вдоль улицы, общий стол под ёлкой, людей нет. Прибрано, накрыто, постели застелены.
 * В каждом доме тарелок на одну больше, чем кроватей, и снеговиков у калитки столько же, сколько тарелок.
 */
final class Village {
	private static final Plan.Mix BASE = Plan.Mix.of(Blocks.COBBLESTONE, 3, Blocks.MOSSY_COBBLESTONE, 2, Blocks.STONE, 1);

	/** Что случилось с домом: жилой, брошен настежь, заколочен снаружи и внутри горит свет, крыша провалилась */
	private enum Fate { KEPT, OPEN, SHUT, FALLEN }

	private record Yard(int x, int z, Rotation turn, Fate fate, int beds, Block log, Block roof, Block bed, boolean chest) {
	}

	private static final Yard[] YARDS = {
			new Yard(-14, -10, Rotation.NONE, Fate.KEPT, 2, Blocks.SPRUCE_LOG, Blocks.DARK_OAK_STAIRS, Blocks.WHITE_BED, true),
			new Yard(1, -11, Rotation.NONE, Fate.SHUT, 1, Blocks.DARK_OAK_LOG, Blocks.SPRUCE_STAIRS, Blocks.RED_BED, false),
			new Yard(15, -10, Rotation.NONE, Fate.FALLEN, 1, Blocks.SPRUCE_LOG, Blocks.DARK_OAK_STAIRS, Blocks.GRAY_BED, true),
			new Yard(-8, 12, Rotation.CLOCKWISE_180, Fate.OPEN, 1, Blocks.STRIPPED_SPRUCE_LOG, Blocks.DARK_OAK_STAIRS, Blocks.BROWN_BED, true),
			new Yard(9, 12, Rotation.CLOCKWISE_180, Fate.KEPT, 2, Blocks.SPRUCE_LOG, Blocks.SPRUCE_STAIRS, Blocks.BLUE_BED, true),
	};

	private Village() {
	}

	static void build(Plan p, Plan.Ground ground) {
		street(p, ground);
		for (int idx = 0; idx < YARDS.length; idx++) {
			Yard yard = YARDS[idx];
			int base = Integer.MIN_VALUE;
			for (int x = -3; x <= 3; x += 3) {
				for (int z = -3; z <= 3; z += 3) {
					base = Math.max(base, ground.at(yard.x + x, yard.z + z));
				}
			}
			int y = base;
			Plan house = new Plan(p.random);
			izba(house, (x, z) -> {
				BlockPos at = new BlockPos(x, 0, z).rotate(yard.turn);
				return ground.at(at.getX() + yard.x, at.getZ() + yard.z) - y;
			}, yard);
			Plan turned = house.join().turn(yard.turn);
			p.merge(turned, yard.x, y, yard.z);
			p.mark("yard" + idx, yard.x, y + 1, yard.z);
			if (yard.fate == Fate.SHUT) {
				BlockPos lp = new BlockPos(0, 3, 2).rotate(yard.turn);
				p.mark("lamp", yard.x + lp.getX(), y + lp.getY(), yard.z + lp.getZ());
			}
		}
		// путь начинается с улицы, а не с чьего-то крыльца
		p.mark("start", -6, ground.at(-6, 1), 1);
	}

	// ---------- улица ----------

	private static void street(Plan p, Plan.Ground ground) {
		p.glade(-20, -5, 20, 6, 30);
		int y = Integer.MIN_VALUE;
		for (int x = -4; x <= 5; x++) {
			for (int z = -2; z <= 2; z++) {
				y = Math.max(y, ground.at(x, z));
			}
		}
		for (int x = -4; x <= 5; x++) {
			for (int z = -2; z <= 2; z++) {
				p.drop(x, y - 1, z, p.random.nextInt(4) == 0 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.SNOW_BLOCK.defaultBlockState());
				p.air(x, y, z, x, y + 3, z);
			}
		}
		// стол на четырнадцать душ и пятнадцатый стул во главе
		for (int x = -3; x <= 3; x++) {
			p.set(x, y, 0, Parts.slab(Blocks.SPRUCE_SLAB, true));
			p.set(x, y + 1, 0, x % 2 == 0 ? Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE.defaultBlockState() : Castle.candle(1 + p.random.nextInt(3), false));
			p.set(x, y, -1, Parts.stair(Blocks.SPRUCE_STAIRS, NORTH));
			p.set(x, y, 1, Parts.stair(Blocks.SPRUCE_STAIRS, SOUTH));
		}
		p.set(-4, y, 0, Parts.stair(Blocks.DARK_OAK_STAIRS, WEST));
		Parts.tree(p, 5, y, 0);
		// столбы вдоль улицы и мёртвая гирлянда на каждом
		for (int[] at : new int[][]{{-17, 3}, {-5, -4}, {8, -4}, {17, 3}}) {
			int g = ground.at(at[0], at[1]);
			p.drop(at[0], g - 1, at[1], Blocks.COARSE_DIRT.defaultBlockState());
			p.fill(at[0], g, at[1], at[0], g + 3, at[1], Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
			for (Direction out : Direction.Plane.HORIZONTAL) {
				Parts.garland(p, at[0] + out.getStepX(), g + 3, at[1] + out.getStepZ(), out);
			}
		}
	}

	// ---------- изба ----------

	/** Сруб 7x7 фасадом на юг, конёк вдоль z, крыльцо справа */
	private static void izba(Plan p, Plan.Ground ground, Yard yard) {
		boolean fallen = yard.fate == Fate.FALLEN;
		p.glade(-6, -5, 6, 8, 30);
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				p.drop(x, -1, z, BASE.pick(p.random));
				p.set(x, 0, z, Blocks.SPRUCE_PLANKS);
				p.air(x, 1, z, x, 3, z);
			}
		}
		for (int x = 1; x <= 3; x++) {
			p.drop(x, -1, 4, BASE.pick(p.random));
			p.set(x, 0, 4, Parts.slab(Blocks.SPRUCE_SLAB, true));
			p.air(x, 1, 4, x, 3, 4);
		}
		Parts.steps(p, ground, 2, 1, 5, SOUTH, 0, Blocks.SPRUCE_STAIRS, Blocks.COBBLESTONE);
		BlockState logX = Parts.log(yard.log, Direction.Axis.X), logZ = Parts.log(yard.log, Direction.Axis.Z);
		for (int y = 1; y <= 3; y++) {
			for (int i = -3; i <= 3; i++) {
				boolean corner = Math.abs(i) == 3 && y % 2 == 0;
				p.set(i, y, -3, corner ? logZ : logX);
				p.set(i, y, 3, corner ? logZ : logX);
				if (Math.abs(i) < 3) {
					p.set(-3, y, i, logZ);
					p.set(3, y, i, logZ);
				}
			}
		}
		roof(p, yard, fallen);
		stove(p, fallen);
		door(p, yard.fate);
		// окна на улицу в резных ставнях, боковые попроще
		boolean open = yard.fate != Fate.OPEN;
		for (int x : new int[]{-2, 0}) {
			// в провалившемся доме одно окно выбито вместе со ставней
			p.set(x, 2, 3, fallen && x == 0 ? AIR : Blocks.GLASS_PANE.defaultBlockState());
			if (!fallen || x < 0) {
				Parts.shutter(p, x, 2, 4, SOUTH, Wood.SPRUCE, open);
			}
		}
		p.set(-3, 2, 1, Blocks.GLASS_PANE);
		Parts.shutter(p, -4, 2, 1, WEST, Wood.SPRUCE, false);
		p.set(3, 2, 0, Blocks.GLASS_PANE);
		Parts.shutter(p, 4, 2, 0, EAST, Wood.SPRUCE, true);
		if (!fallen) {
			for (int x = -3; x <= 0; x++) {
				Parts.garland(p, x, 3, 4, SOUTH);
			}
		}
		inside(p, yard);
		outside(p, ground, yard);
	}

	private static void roof(Plan p, Yard yard, boolean fallen) {
		p.fill(-2, 4, -2, 2, 4, 2, Blocks.SPRUCE_PLANKS.defaultBlockState());
		for (int i = 0; i <= 4; i++) {
			for (int z = -4; z <= 4; z++) {
				if (i == 4) {
					p.set(0, 7, z, Blocks.SPRUCE_PLANKS);
					p.set(0, 8, z, Parts.slab(Blocks.SPRUCE_SLAB, false));
					continue;
				}
				p.set(-4 + i, 4 + i, z, Parts.stair(yard.roof, EAST));
				p.set(4 - i, 4 + i, z, Parts.stair(yard.roof, WEST));
			}
			for (int z : new int[]{-3, 3}) {
				for (int x = -3 + i; x <= 3 - i && i < 4; x++) {
					p.set(x, 4 + i, z, i == 1 && x == 0 ? Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, z > 0 ? SOUTH : NORTH).setValue(TrapDoorBlock.OPEN, true) : Blocks.SPRUCE_PLANKS.defaultBlockState());
				}
			}
		}
		if (fallen) {
			// снег продавил скат: дыра над столом, доски на полу
			for (int i = 0; i < 3; i++) {
				for (int z = 0; z <= 2 - (i == 0 ? 1 : 0); z++) {
					p.set(4 - i, 4 + i, z, AIR);
				}
			}
			p.fill(0, 4, 0, 2, 4, 2, AIR);
		}
	}

	/** Белёная печь с лежанкой, труба через конёк */
	private static void stove(Plan p, boolean fallen) {
		p.fill(-2, 1, -2, -1, 1, -1, Blocks.WHITE_TERRACOTTA.defaultBlockState());
		p.set(-1, 1, -1, Parts.furnace(SOUTH));
		p.set(-2, 1, -1, Blocks.WHITE_TERRACOTTA);
		p.set(-1, 2, -2, Parts.slab(Blocks.SMOOTH_QUARTZ_SLAB, false));
		p.set(-2, 2, -1, Parts.slab(Blocks.SMOOTH_QUARTZ_SLAB, false));
		p.fill(-2, 2, -2, -2, 8, -2, fallen ? BASE.pick(p.random) : Blocks.BRICKS.defaultBlockState());
		p.set(-2, 9, -2, Blocks.BRICK_WALL);
	}

	private static void door(Plan p, Fate fate) {
		Parts.door(p, 2, 1, 3, Blocks.SPRUCE_DOOR, NORTH, fate == Fate.OPEN || fate == Fate.FALLEN);
		if (fate == Fate.SHUT) {
			// доски прибиты с улицы: запирали не от того, кто снаружи
			for (int y = 1; y <= 2; y++) {
				p.set(2, y, 4, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, SOUTH).setValue(TrapDoorBlock.OPEN, true));
			}
		}
	}

	private static void inside(Plan p, Yard yard) {
		for (int i = 0; i < yard.beds; i++) {
			Parts.bed(p, 2 - i, 1, -2, NORTH, yard.bed);
		}
		// тарелок на одну больше, чем кроватей; стулья задвинуты
		for (int i = 0; i <= yard.beds; i++) {
			int x = -2 + i;
			p.set(x, 1, 1, Parts.slab(Blocks.SPRUCE_SLAB, true));
			p.set(x, 2, 1, Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE);
			p.set(x, 1, 2, Parts.stair(Blocks.SPRUCE_STAIRS, SOUTH));
		}
		if (yard.beds == 1 && yard.fate == Fate.OPEN) {
			Parts.wardrobe(p, 1, 1, -2, SOUTH, Wood.SPRUCE);
		}
		if (yard.chest) {
			p.chest(2, 1, 0, Parts.barrel(WEST), Parts.loot("village"));
			p.mark("chest", 2, 1, 0);
		}
		switch (yard.fate) {
			case SHUT -> {
				// у самого окна: огонь видно с улицы
				p.set(0, 3, 2, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
				Parts.tree(p, 2, 1, 0);
				p.set(1, 1, 0, StoryInit.GIFT.defaultBlockState().setValue(GiftBlock.WRAP, GiftBlock.HIS));
				// две кружки, и над одной ещё пар
				p.set(0, 1, -2, Blocks.BOOKSHELF);
				p.set(0, 2, -2, ru.slaviki.horror.home.MugsBlock.of(2, 1));
			}
			case OPEN -> {
				// дверь не закрыли в начале декабря
				p.set(2, 1, 2, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
				p.set(2, 1, 1, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2));
				p.set(1, 1, 1, Blocks.SNOW);
			}
			case FALLEN -> {
				p.set(1, 1, 0, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4));
				p.set(0, 1, 0, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2));
				p.set(1, 1, -1, Parts.slab(Blocks.SPRUCE_SLAB, false));
				p.set(-2, 3, 2, Blocks.COBWEB);
			}
			default -> {
				// свечи горят, хотя зажечь их некому. Слабее фонаря в заколоченном доме: с улицы первым виден он
				p.set(0, 1, -2, Blocks.BARREL);
				p.set(0, 2, -2, Castle.candle(3, true));
				p.set(-1, 2, -1, Castle.candle(4, true));
				p.set(2, 2, 0, Blocks.POTTED_SPRUCE_SAPLING);
				// гирлянда над кроватями, до первой руки
				for (int x = 0; x <= 2; x++) {
					Parts.garland(p, x, 3, -2, SOUTH);
				}
				// лишний стул повёрнут от стола к окну
				p.set(-2 + yard.beds, 1, 2, Parts.stair(Blocks.SPRUCE_STAIRS, NORTH));
			}
		}
		if (yard.fate != Fate.FALLEN) {
			Block stripe = yard.bed == Blocks.BLUE_BED ? Blocks.BLUE_CARPET : yard.bed == Blocks.BROWN_BED ? Blocks.BROWN_CARPET : Blocks.RED_CARPET;
			Parts.rug(p, -2, 0, 1, 0, 1, stripe, Blocks.WHITE_CARPET);
		}
	}

	/** Поленница, забор с прорехами и снеговики: по одному на каждого, кто садится за стол */
	private static void outside(Plan p, Plan.Ground ground, Yard yard) {
		for (int z = -1; z <= 1; z++) {
			int y = ground.at(-5, z);
			p.drop(-5, y - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
			p.set(-5, y, z, Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.X));
		}
		for (int x = -5; x <= 5; x++) {
			if (Math.abs(x - 2) < 2 || p.random.nextInt(5) == 0) {
				continue;
			}
			int y = ground.at(x, 8);
			p.drop(x, y - 1, 8, Blocks.COARSE_DIRT.defaultBlockState());
			p.set(x, y, 8, Blocks.SPRUCE_FENCE);
		}
		int[][] places = {{-4, 6}, {-2, 7}, {-1, 5}};
		for (int i = 0; i <= yard.beds; i++) {
			int x = places[i][0], z = places[i][1], y = ground.at(x, z);
			p.drop(x, y - 1, z, Blocks.SNOW_BLOCK.defaultBlockState());
			p.air(x, y, z, x, y + 1, z);
			// все смотрят на улицу, и только: повернутся они потом
			p.set(x, y, z, StoryInit.SNOWMAN.defaultBlockState().setValue(SnowmanBlock.TURN, 4));
		}
	}
}
