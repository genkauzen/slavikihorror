package ru.slaviki.horror.story.build;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.story.Relic;
import ru.slaviki.horror.story.SarcophagusBlock;
import ru.slaviki.horror.story.StoryInit;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static ru.slaviki.horror.story.build.Parts.AIR;

/** Малые места: брошенный лагерь, склеп на поляне, пустая сторожка, колодец. В каждом сундук с запиской. */
public final class Places {
	public static final Plan.Mix OLD = Plan.Mix.of(Blocks.STONE_BRICKS, 5, Blocks.CRACKED_STONE_BRICKS, 3, Blocks.MOSSY_STONE_BRICKS, 3, Blocks.COBBLED_DEEPSLATE, 1);
	public static final Plan.Mix BASE = Plan.Mix.of(Blocks.COBBLESTONE, 3, Blocks.MOSSY_COBBLESTONE, 3, Blocks.COBBLED_DEEPSLATE, 1);

	private Places() {
	}

	/** Земля под прямоугольником: самая высокая колонка, пустоты под остальными засыпаны */
	public static int pad(Plan p, Plan.Ground ground, int x1, int z1, int x2, int z2, int up, Block fill) {
		int y = Math.max(Math.max(ground.at(x1, z1), ground.at(x2, z2)), Math.max(ground.at(x1, z2), ground.at(x2, z1)));
		for (int x = x1; x <= x2; x++) {
			for (int z = z1; z <= z2; z++) {
				p.drop(x, y - 1, z, fill.defaultBlockState());
				if (up > 0) {
					p.air(x, y, z, x, y + up - 1, z);
				}
			}
		}
		return y;
	}

	// ---------- лагерь ----------

	public static void camp(Plan p, Plan.Ground ground) {
		p.glade(-8, -8, 8, 8, 30);
		int fire = pad(p, ground, -1, -1, 1, 1, 3, Blocks.COARSE_DIRT);
		p.set(0, fire, 0, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
		p.mark("fire", 0, fire, 0);
		p.mark("start", 1, fire, 1);
		int[][] stones = {{-1, 0}, {1, 0}, {0, -1}};
		for (int[] at : stones) {
			p.set(at[0], fire, at[1], Parts.slab(Blocks.COBBLESTONE_SLAB, false));
		}
		// бревно, на котором сидели
		int bench = pad(p, ground, -1, 3, 1, 3, 2, Blocks.COARSE_DIRT);
		p.fill(-1, bench, 3, 1, bench, 3, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X));

		tent(p, ground, -6, -3, Blocks.LIGHT_GRAY_WOOL, Blocks.WHITE_WOOL, Blocks.GRAY_BED, false);
		tent(p, ground, 4, -4, Blocks.LIGHT_GRAY_WOOL, Blocks.BROWN_WOOL, Blocks.BROWN_BED, true);

		int box = pad(p, ground, -3, 3, -2, 4, 2, Blocks.COARSE_DIRT);
		p.chest(-3, box, 3, Parts.barrel(EAST), Parts.loot("camp"));
		p.set(-3, box, 4, Blocks.BARREL);
		p.set(-3, box + 1, 4, Parts.slab(Blocks.SPRUCE_SLAB, false));
		p.mark("chest", -3, box, 3);
		// фонарь на шесте
		int post = ground.at(3, 2);
		p.drop(3, post - 1, 2, Blocks.COARSE_DIRT.defaultBlockState());
		p.fill(3, post, 2, 3, post + 2, 2, Blocks.SPRUCE_FENCE.defaultBlockState());
		p.set(2, post + 2, 2, Blocks.SPRUCE_FENCE);
		p.set(2, post + 1, 2, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		// ёлка в лагере маленькая и так и осталась голой
		int fir = ground.at(6, 3);
		p.drop(6, fir - 1, 3, Blocks.COARSE_DIRT.defaultBlockState());
		Parts.tree(p, 6, fir, 3);
		// три одинаковых холмика и четвёртая яма, вырытая по той же мерке
		for (int i = 0; i < 4; i++) {
			int x = -6 + i * 3;
			int y = pad(p, ground, x, 6, x, 7, 1, Blocks.COARSE_DIRT);
			if (i < 3) {
				p.set(x, y - 1, 6, Blocks.PODZOL);
				p.set(x, y, 6, Blocks.COARSE_DIRT);
				p.set(x, y, 7, i == 1 ? Blocks.PODZOL : Blocks.COARSE_DIRT);
				int head = ground.at(x, 8);
				p.drop(x, Math.min(head, y) - 1, 8, Blocks.COARSE_DIRT.defaultBlockState());
				p.fill(x, Math.min(head, y), 8, x, y + 1, 8, Blocks.SPRUCE_FENCE.defaultBlockState());
			} else {
				for (int z = 6; z <= 7; z++) {
					p.set(x, y - 1, z, AIR);
					p.drop(x, y - 2, z, Blocks.COARSE_DIRT.defaultBlockState());
				}
				p.mark("pit1", x, y - 1, 6);
				p.mark("pit2", x, y - 1, 7);
				p.set(x + 1, y, 6, Blocks.COARSE_DIRT);
				p.drop(x + 1, y - 1, 6, Blocks.COARSE_DIRT.defaultBlockState());
			}
		}
	}

	/** Палатка 3x5 коньком вдоль z; torn - полотно с одной стороны сорвано */
	private static void tent(Plan p, Plan.Ground ground, int x, int z, Block cloth, Block patch, Block bed, boolean torn) {
		int y = pad(p, ground, x - 2, z - 2, x + 2, z + 2, 4, Blocks.COARSE_DIRT);
		Plan.Mix wool = Plan.Mix.of(cloth, 7, patch, 2);
		for (int i = -2; i <= 2; i++) {
			for (int side = -1; side <= 1; side += 2) {
				if (torn && side > 0 && i > -1) {
					if (i == 0) {
						p.set(x + 2, y, z + i, wool.pick(p.random));
					}
					continue;
				}
				p.set(x + side * 2, y, z + i, wool.pick(p.random));
				p.set(x + side, y + 1, z + i, wool.pick(p.random));
				p.set(x + side * 2, y + 1, z + i, i == -2 || i == 2 ? wool.pick(p.random) : AIR);
			}
			p.set(x, y + 2, z + i, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Z));
			p.set(x, y + 3, z + i, wool.pick(p.random));
			for (int side = -1; side <= 1; side += 2) {
				if (!(torn && side > 0 && i > -1)) {
					p.set(x + side, y + 2, z + i, wool.pick(p.random));
					p.set(x + side, y + 1, z + i, AIR);
					p.set(x + side * 2, y + 1, z + i, wool.pick(p.random));
				}
			}
		}
		p.fill(x, y, z - 2, x, y + 1, z - 2, Blocks.SPRUCE_FENCE.defaultBlockState());
		p.fill(x, y, z + 2, x, y + 1, z + 2, Blocks.SPRUCE_FENCE.defaultBlockState());
		for (int side = -1; side <= 1; side += 2) {
			p.set(x + side, y, z - 2, wool.pick(p.random));
			p.set(x + side, y + 1, z - 2, wool.pick(p.random));
		}
		Parts.bed(p, x - 1, y, z - 1, NORTH, bed);
	}

	// ---------- склеп на поляне ----------

	public static void crypt(Plan p, Plan.Ground ground) {
		p.glade(-7, -8, 7, 8, 30);
		int w = 3;
		int back = -4;
		int front = 4;
		for (int x = -w - 1; x <= w + 1; x++) {
			for (int z = back - 1; z <= front + 1; z++) {
				p.drop(x, -1, z, BASE.pick(p.random));
				p.air(x, 0, z, x, 6, z);
			}
		}
		for (int y = 0; y < 4; y++) {
			for (int x = -w; x <= w; x++) {
				p.set(x, y, back, OLD.pick(p.random));
				p.set(x, y, front, OLD.pick(p.random));
			}
			for (int z = back; z <= front; z++) {
				p.set(-w, y, z, OLD.pick(p.random));
				p.set(w, y, z, OLD.pick(p.random));
			}
		}
		// пилястры по углам и на фасаде
		for (int x : new int[]{-w - 1, w + 1}) {
			for (int z : new int[]{back, 0, front}) {
				p.fill(x, 0, z, x, 3, z, Blocks.POLISHED_ANDESITE.defaultBlockState());
				p.set(x, 0, z, Blocks.CHISELED_STONE_BRICKS);
			}
		}
		// двускатная крыша, конёк вдоль z
		for (int i = 0; i <= 4; i++) {
			for (int z = back - 1; z <= front + 1; z++) {
				boolean fallen = i == 2 && z > -2 && z < 1;
				if (i < 4) {
					p.set(-w - 1 + i, 4 + i, z, Parts.stair(Blocks.DEEPSLATE_TILE_STAIRS, EAST));
					p.set(w + 1 - i, 4 + i, z, fallen ? AIR : Parts.stair(Blocks.DEEPSLATE_TILE_STAIRS, WEST));
				} else {
					p.set(0, 7, z, Blocks.DEEPSLATE_TILES);
					p.set(0, 8, z, Parts.slab(Blocks.DEEPSLATE_TILE_SLAB, false));
				}
			}
			for (int z : new int[]{back, front}) {
				for (int x = -w + i; x <= w - i; x++) {
					p.set(x, 4 + i, z, OLD.pick(p.random));
				}
			}
		}
		p.set(0, 5, front, Blocks.IRON_BARS);
		p.set(0, 8, front + 1, Blocks.STONE_BRICK_WALL);
		p.set(0, 9, front + 1, Blocks.LIGHTNING_ROD);
		// вход: арка с приоткрытой решёткой
		p.air(-1, 0, front, 1, 2, front);
		p.set(-1, 2, front, Parts.bracket(Blocks.STONE_BRICK_STAIRS, WEST));
		p.set(1, 2, front, Parts.bracket(Blocks.STONE_BRICK_STAIRS, EAST));
		p.fill(-1, 0, front, -1, 1, front, Blocks.IRON_BARS.defaultBlockState());
		Parts.steps(p, ground, 0, 0, front + 1, SOUTH, 1, Blocks.STONE_BRICK_STAIRS, Blocks.COBBLESTONE);

		// лестница вниз вдоль западной стены: с юга на север, потом камера под полом
		int deep = -6;
		for (int x = -2; x <= 2; x++) {
			for (int z = back + 1; z <= front - 1; z++) {
				p.set(x, -1, z, Blocks.POLISHED_ANDESITE);
			}
		}
		for (int x = -w; x <= w; x++) {
			for (int z = back; z <= front; z++) {
				for (int y = deep - 1; y < -1; y++) {
					boolean edge = Math.abs(x) == w || z == back || z == front || y < deep;
					p.set(x, y, z, edge ? OLD.pick(p.random) : AIR);
				}
				p.drops.put(net.minecraft.core.BlockPos.asLong(x, deep - 1, z), Blocks.COBBLESTONE.defaultBlockState());
			}
		}
		for (int i = 0; i < 6; i++) {
			int z = 2 - i;
			p.set(-2, -1 - i, z, Parts.stair(Blocks.STONE_BRICK_STAIRS, SOUTH));
			for (int y = deep; y < -1 - i; y++) {
				p.set(-2, y, z, OLD.pick(p.random));
			}
			if (i < 4) {
				p.set(-2, -1, z, i == 0 ? Parts.stair(Blocks.STONE_BRICK_STAIRS, SOUTH) : AIR);
			}
		}
		for (int z = -1; z <= 2; z++) {
			p.set(-1, 0, z, z == 2 ? AIR : Blocks.STONE_BRICK_WALL.defaultBlockState());
		}
		p.set(-2, 0, -2, Blocks.STONE_BRICK_WALL);
		// саркофаг у восточной стены
		p.set(1, deep, -1, Parts.stair(Blocks.POLISHED_ANDESITE_STAIRS, SOUTH));
		p.set(1, deep, 0, StoryInit.SARCOPHAGUS.defaultBlockState().setValue(SarcophagusBlock.FACING, WEST).setValue(Relic.SOIL.property, true));
		p.set(1, deep, 1, Parts.stair(Blocks.POLISHED_ANDESITE_STAIRS, NORTH));
		p.mark("grave", 1, deep, 0);
		p.set(2, deep, -3, Castle.candle(2, false));
		p.set(2, deep, 3, Castle.candle(3, false));
		p.chest(0, deep, 3, Parts.barrel(NORTH), Parts.loot("crypt"));
		p.mark("chest", 0, deep, 3);
		p.set(2, -2, -3, Blocks.COBWEB);
		p.set(2, deep + 1, 3, Blocks.COBWEB);
		p.set(2, 0, -3, Blocks.COBWEB);
		// скамья в верхнем помещении и плиты вокруг
		p.set(1, 0, -3, Parts.stair(Blocks.STONE_BRICK_STAIRS, NORTH));
		for (int[] at : new int[][]{{-6, 3}, {-6, 0}, {6, 2}, {6, -2}, {-6, -4}}) {
			int y = ground.at(at[0], at[1]);
			p.drop(at[0], y - 1, at[1], Blocks.PODZOL.defaultBlockState());
			p.set(at[0], y, at[1], p.random.nextBoolean() ? Blocks.MOSSY_STONE_BRICK_WALL.defaultBlockState() : Parts.stair(Blocks.MOSSY_STONE_BRICK_STAIRS, at[0] > 0 ? EAST : WEST));
		}
	}

	// ---------- сторожка ----------

	public static void hut(Plan p, Plan.Ground ground) {
		p.glade(-7, -7, 7, 8, 30);
		BlockState logX = Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.X);
		BlockState logZ = Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.Z);
		for (int x = -4; x <= 4; x++) {
			for (int z = -3; z <= 5; z++) {
				boolean inside = z <= 3;
				p.drop(x, -1, z, BASE.pick(p.random));
				p.set(x, 0, z, inside ? Blocks.SPRUCE_PLANKS.defaultBlockState() : Parts.slab(Blocks.SPRUCE_SLAB, true));
				p.air(x, 1, z, x, 4, z);
			}
		}
		Parts.steps(p, ground, 0, 1, 6, SOUTH, 1, Blocks.SPRUCE_STAIRS, Blocks.COBBLESTONE);
		// сруб: венцы внахлёст
		for (int y = 1; y <= 3; y++) {
			for (int x = -4; x <= 4; x++) {
				p.set(x, y, -3, logX);
				p.set(x, y, 3, logX);
			}
			for (int z = -3; z <= 3; z++) {
				p.set(-4, y, z, y % 2 == 0 || Math.abs(z) < 3 ? logZ : logX);
				p.set(4, y, z, y % 2 == 0 || Math.abs(z) < 3 ? logZ : logX);
			}
		}
		// крыша: конёк вдоль x, свес над крыльцом на столбах
		for (int x = -5; x <= 5; x++) {
			for (int i = 0; i <= 4; i++) {
				p.set(x, 4 + i, -4 + i, Parts.stair(Blocks.DARK_OAK_STAIRS, SOUTH));
				if (i < 4) {
					p.set(x, 4 + i, 4 - i, Parts.stair(Blocks.DARK_OAK_STAIRS, NORTH));
				}
			}
			p.set(x, 8, 0, Blocks.DARK_OAK_PLANKS);
			p.set(x, 9, 0, Parts.slab(Blocks.DARK_OAK_SLAB, false));
			p.set(x, 4, 5, Parts.slab(Blocks.DARK_OAK_SLAB, false));
			p.set(x, 3, 6, Parts.slab(Blocks.DARK_OAK_SLAB, true));
		}
		for (int x : new int[]{-4, 4}) {
			for (int i = 0; i < 4; i++) {
				for (int z = -3 + i; z <= 3 - i; z++) {
					p.set(x, 4 + i, z, Blocks.SPRUCE_PLANKS);
				}
			}
			p.fill(x, 1, 5, x, 3, 5, Blocks.SPRUCE_FENCE.defaultBlockState());
			p.set(x, 3, 5, Blocks.STRIPPED_SPRUCE_LOG);
			p.set(x, 3, 4, logZ);
		}
		p.fill(-3, 3, 5, 3, 3, 5, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X));
		p.set(-3, 1, 5, Blocks.SPRUCE_FENCE);
		p.set(-2, 1, 5, Blocks.SPRUCE_FENCE);
		p.set(3, 1, 5, Blocks.SPRUCE_FENCE);
		p.set(2, 1, 5, Blocks.SPRUCE_FENCE);
		Parts.door(p, 0, 1, 3, Blocks.SPRUCE_DOOR, NORTH, true);
		p.mark("door", 0, 1, 3);
		p.mark("room", 0, 1, 0);
		// окна: одно заколочено, у другого ставни нараспашку
		for (int x : new int[]{-2, 2}) {
			p.set(x, 2, 3, Blocks.GLASS_PANE);
			Parts.shutter(p, x, 2, 4, SOUTH, Wood.SPRUCE, x > 0);
			p.set(x, 2, -3, Blocks.GLASS_PANE);
			Parts.shutter(p, x, 2, -4, NORTH, Wood.SPRUCE, false);
		}
		p.set(-4, 2, 0, Blocks.GLASS_PANE);
		Parts.shutter(p, -5, 2, 0, WEST, Wood.SPRUCE, false);
		// труба
		for (int y = -1; y <= 9; y++) {
			p.set(5, y, -1, BASE.pick(p.random));
			p.set(5, y, 0, y < 6 ? BASE.pick(p.random) : AIR);
		}
		p.drop(5, -1, -1, Blocks.COBBLESTONE.defaultBlockState());
		p.drop(5, -1, 0, Blocks.COBBLESTONE.defaultBlockState());
		p.set(5, 6, 0, Parts.stair(Blocks.COBBLESTONE_STAIRS, NORTH));
		p.set(5, 10, -1, Blocks.COBBLESTONE_WALL);
		// печь топится: ушёл он недавно
		p.set(4, 1, -1, Parts.furnace(WEST).setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.LIT, true));
		p.set(4, 2, -1, Blocks.COBBLESTONE);
		// хозяин успел повесить огни над крыльцом. Их можно зажечь рукой
		for (int x = -3; x <= 3; x++) {
			Parts.garland(p, x, 2, 5, SOUTH);
		}
		// матица под коньком и нитка под ней, тоже до первой руки
		p.fill(-3, 4, 0, 3, 4, 0, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X));
		for (int x = -3; x <= 3; x++) {
			Parts.garland(p, x, 3, 0, SOUTH);
		}
		// внутри: постель заправлена, стол накрыт на одного, книга в бочке у двери. Свечи догорают у изголовья и на столе под окном
		Parts.bed(p, -3, 1, -2, NORTH, Blocks.WHITE_BED);
		p.set(-2, 1, -2, Blocks.BOOKSHELF);
		p.set(-2, 2, -2, Castle.candle(3, true));
		Parts.rug(p, -2, -1, 0, 0, 1, Blocks.RED_CARPET);
		Parts.wardrobe(p, 1, 1, -2, SOUTH, Wood.SPRUCE);
		p.fill(2, 1, 1, 2, 1, 2, Parts.slab(Blocks.SPRUCE_SLAB, true));
		p.set(2, 2, 1, Blocks.SPRUCE_PRESSURE_PLATE);
		p.set(2, 2, 2, Castle.candle(4, true));
		p.set(3, 1, 2, Blocks.BARREL);
		p.set(3, 2, 2, ru.slaviki.horror.home.MugsBlock.of(2, 0));
		// дрова у печи
		p.set(3, 1, -2, logX);
		p.set(3, 2, -2, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X));
		// карта на стене, часы стоят на том же времени, что и на вышках. Стул лицом к окну, а ставня закрыта
		p.set(-3, 2, 1, StoryInit.CHART.defaultBlockState().setValue(ru.slaviki.horror.story.PropBlock.FACING, EAST));
		p.set(3, 2, 1, StoryInit.CLOCK.defaultBlockState().setValue(ru.slaviki.horror.story.PropBlock.FACING, WEST));
		p.set(-3, 1, 0, Parts.stair(Blocks.SPRUCE_STAIRS, EAST));
		p.set(3, 1, 1, Parts.stair(Blocks.SPRUCE_STAIRS, EAST));
		p.chest(-3, 1, 2, Parts.barrel(EAST), Parts.loot("hut"));
		p.mark("chest", -3, 1, 2);
		p.set(-3, 2, 2, Blocks.POTTED_SPRUCE_SAPLING);
		// поленница и колода
		int y = ground.at(-6, 1);
		int y2 = ground.at(-6, 2);
		p.drop(-6, y - 1, 1, Blocks.COARSE_DIRT.defaultBlockState());
		p.drop(-6, y2 - 1, 2, Blocks.COARSE_DIRT.defaultBlockState());
		p.set(-6, y, 1, logZ);
		p.set(-6, y2, 2, logZ);
	}

	// ---------- колодец ----------

	public static void well(Plan p, Plan.Ground ground) {
		p.glade(-4, -4, 4, 4, 30);
		int deep = -11;
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				if (Math.abs(x) + Math.abs(z) > 5) {
					continue;
				}
				p.drop(x, -1, z, (Math.abs(x) + Math.abs(z)) % 3 == 0 ? Blocks.GRAVEL.defaultBlockState() : BASE.pick(p.random));
				p.air(x, 0, z, x, 4, z);
			}
		}
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2;
				boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
				for (int y = deep; y <= 0; y++) {
					if (edge) {
						if (!corner || y < 0) {
							p.set(x, y, z, OLD.pick(p.random));
						}
					} else {
						p.set(x, y, z, y == deep ? Blocks.GRAVEL.defaultBlockState() : y <= deep + 2 ? Blocks.WATER.defaultBlockState() : AIR);
					}
				}
				p.drops.remove(net.minecraft.core.BlockPos.asLong(x, -1, z));
				p.drops.put(net.minecraft.core.BlockPos.asLong(x, deep, z), Blocks.COBBLESTONE.defaultBlockState());
			}
		}
		p.set(1, 0, 2, Parts.slab(Blocks.STONE_BRICK_SLAB, false));
		// скобы: вылезти можно, спускаться не хочется
		Parts.ladder(p, 0, deep + 1, 0, -1, SOUTH);
		// навес с воротом
		for (int side = -1; side <= 1; side += 2) {
			p.fill(side * 2, 1, 0, side * 2, 3, 0, Blocks.SPRUCE_FENCE.defaultBlockState());
		}
		p.fill(-2, 3, 0, 2, 3, 0, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X));
		p.fill(0, -4, 0, 0, 2, 0, Blocks.CHAIN.defaultBlockState());
		for (int x = -3; x <= 3; x++) {
			p.set(x, 4, -1, Parts.stair(Blocks.DARK_OAK_STAIRS, SOUTH));
			p.set(x, 4, 1, x == 2 ? AIR : Parts.stair(Blocks.DARK_OAK_STAIRS, NORTH));
			p.set(x, 4, 0, Blocks.SPRUCE_PLANKS);
			p.set(x, 5, 0, Parts.slab(Blocks.DARK_OAK_SLAB, false));
		}
		int y = Math.max(0, ground.at(3, 1));
		p.drop(3, y - 1, 1, Blocks.COBBLESTONE.defaultBlockState());
		p.chest(3, y, 1, Parts.barrel(EAST), Parts.loot("well"));
		p.mark("chest", 3, y, 1);
		p.mark("start", 4, ground.at(4, 1), 1);
	}
}
