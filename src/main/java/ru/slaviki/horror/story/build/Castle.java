package ru.slaviki.horror.story.build;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.story.DoorBellBlock;
import ru.slaviki.horror.story.StoryInit;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static ru.slaviki.horror.story.build.Parts.AIR;

/**
 * Замок: двор за стеной, парадный зал с галереей, флигель, аркада, четыре неравные башни, под залом склеп и ход из него в восточную башню.
 * Ворота на юге (+z), y = 0 - двор.
 */
public final class Castle {
	private static final int WALL = 17;
	private static final int WALK = 8;
	/** Пол склепа, где стоят */
	private static final int DEEP = -9;

	private static final Plan.Mix STONE = Plan.Mix.of(Blocks.STONE_BRICKS, 12, Blocks.CRACKED_STONE_BRICKS, 4, Blocks.MOSSY_STONE_BRICKS, 1, Blocks.DEEPSLATE_BRICKS, 3, Blocks.ANDESITE, 1);
	private static final Plan.Mix DARK = Plan.Mix.of(Blocks.DEEPSLATE_BRICKS, 9, Blocks.CRACKED_DEEPSLATE_BRICKS, 3, Blocks.DEEPSLATE_TILES, 1, Blocks.COBBLED_DEEPSLATE, 2);
	private static final Plan.Mix FLOOR = Plan.Mix.of(Blocks.DEEPSLATE_TILES, 6, Blocks.CRACKED_DEEPSLATE_TILES, 2, Blocks.POLISHED_DEEPSLATE, 2);
	private static final Plan.Mix YARD = Plan.Mix.of(Blocks.COBBLESTONE, 4, Blocks.MOSSY_COBBLESTONE, 2, Blocks.GRAVEL, 4, Blocks.ANDESITE, 1, Blocks.PACKED_MUD, 1);     // не земля: на земле соседний кусок мира посадил бы ель
	private static final BlockState TILE = Blocks.DEEPSLATE_TILES.defaultBlockState();

	private Castle() {
	}

	public static void build(Plan p, Plan.Ground ground) {
		p.cut(-22, 0, -22, 22, 46, 22);
		p.glade(-24, -24, 24, 24, 60);
		// цоколь: вся площадка стоит на сплошном основании до земли
		for (int x = -18; x <= 18; x++) {
			for (int z = -18; z <= 18; z++) {
				p.set(x, -1, z, (Math.max(Math.abs(x), Math.abs(z)) > 15 ? DARK : YARD).pick(p.random));
				p.drops.put(net.minecraft.core.BlockPos.asLong(x, -1, z), (Math.max(Math.abs(x), Math.abs(z)) > 15 ? STONE : DARK).pick(p.random));
			}
		}
		crypt(p);
		walls(p);
		hall(p);
		wing(p);
		arcade(p);
		tower(p, -WALL, -WALL, 32, 13, EAST);
		tower(p, WALL, -WALL, 23, 13, WEST);
		tower(p, -WALL, WALL, 16, 12, EAST);
		tower(p, WALL, WALL, 28, 13, WEST);
		gate(p, ground);
		yard(p);
		passage(p);
	}

	// ---------- башни ----------

	private static boolean round(int x, int z, int r) {
		return Math.max(Math.abs(x), Math.abs(z)) <= r && Math.abs(x) + Math.abs(z) <= r * 3 / 2;
	}

	/** Восьмигранная башня с шатром. in - дверь во двор. */
	private static void tower(Plan p, int cx, int cz, int high, int spire, Direction in) {
		int r = 3;
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				if (!round(x, z, r)) {
					continue;
				}
				boolean edge = !round(x, z, r - 1);
				p.set(cx + x, -1, cz + z, FLOOR.pick(p.random));
				p.drops.put(net.minecraft.core.BlockPos.asLong(cx + x, -1, cz + z), DARK.pick(p.random));
				for (int y = 0; y < high; y++) {
					p.set(cx + x, y, cz + z, edge ? (y < 5 ? DARK : STONE).pick(p.random) : AIR);
				}
			}
		}
		int side = -Integer.signum(cz);
		for (int y = WALK + 5; y < high - 6; y += 7) {
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				if (dir.getStepZ() != -side) {     // там лестница, ей нужна глухая стена
					slit(p, cx + dir.getStepX() * r, y, cz + dir.getStepZ() * r, 2);
				}
			}
		}
		crown(p, cx, cz, r, high, spire);

		// три яруса: низ, ход по стене, верхняя комната; лестница у дальней от двора стены
		int top = high - 4;
		for (int floor : new int[]{WALK - 1, top - 1}) {
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					if (round(x, z, 2)) {
						p.set(cx + x, floor, cz + z, Blocks.DARK_OAK_PLANKS);
					}
				}
			}
		}
		Direction out = side > 0 ? SOUTH : NORTH;
		Parts.ladder(p, cx, 0, top - 1, cz - side * 2, out);
		Parts.hatch(p, cx, top - 1, cz - side * 2, out, Wood.DARK_OAK);
		int door = in.getStepX();
		p.air(cx + door * 3, 0, cz, cx + door * 3, 1, cz);
		Parts.door(p, cx + door * 3, 0, cz, Blocks.DARK_OAK_DOOR, in.getOpposite(), p.random.nextBoolean());
		// выходы на стену
		p.air(cx + door * 3, WALK, cz, cx + door * 3, WALK + 1, cz);
		p.air(cx, WALK, cz + side * 3, cx, WALK + 1, cz + side * 3);
		p.chest(cx + door, top, cz + side, Parts.barrel(Direction.UP), Parts.loot("castle"));
		p.set(cx - door * 2, top + 1, cz - side, Blocks.COBWEB);
		p.set(cx - door * 2, WALK + 2, cz, Blocks.COBWEB);
	}

	/** Свес на кронштейнах, бойницы и шатёр */
	private static void crown(Plan p, int cx, int cz, int r, int high, int spire) {
		int wide = r + 1;
		for (int x = -wide; x <= wide; x++) {
			for (int z = -wide; z <= wide; z++) {
				if (!round(x, z, wide) || round(x, z, r)) {
					continue;
				}
				Direction wall = Math.abs(x) > Math.abs(z) ? x > 0 ? WEST : EAST : z > 0 ? NORTH : SOUTH;
				p.set(cx + x, high - 5, cz + z, Parts.bracket(Blocks.DEEPSLATE_BRICK_STAIRS, wall));
				p.set(cx + x, high - 4, cz + z, DARK.pick(p.random));
				p.set(cx + x, high - 1, cz + z, DARK.pick(p.random));
			}
		}
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			slit(p, cx + dir.getStepX() * r, high - 3, cz + dir.getStepZ() * r, 2);
		}
		spire(p, cx, cz, wide + .6, high, spire);
	}

	/** Острый шатёр: пустой внутри, чуть вогнутый, с железной иглой */
	private static void spire(Plan p, int cx, int cz, double wide, int y0, int high) {
		int r = (int) Math.ceil(wide);
		for (int i = 0; i < high; i++) {
			double t = i / (double) high;
			double now = wide * Math.pow(1 - t, 1.3);
			double next = wide * Math.pow(1 - (i + 1.0) / high, 1.3);
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					double d = Math.hypot(x, z);
					if (d <= Math.max(now, .4) && (d > next - 1.05 || i == 0)) {
						p.set(cx + x, y0 + i, cz + z, i == 0 && d > wide - 1 ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : p.random.nextInt(9) == 0 ? Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState() : TILE);
					}
				}
			}
		}
		p.set(cx, y0 + high, cz, Blocks.DEEPSLATE_TILE_WALL);
		p.set(cx, y0 + high + 1, cz, Blocks.LIGHTNING_ROD);
	}

	private static void slit(Plan p, int x, int y, int z, int high) {
		p.fill(x, y, z, x, y + high - 1, z, Blocks.IRON_BARS.defaultBlockState());
	}

	// ---------- стена и ворота ----------

	private static void walls(Plan p) {
		for (int i = -15; i <= 15; i++) {
			for (int side = -1; side <= 1; side += 2) {
				for (int depth = 0; depth < 2; depth++) {
					int at = side * (WALL - depth);
					for (int y = 0; y < WALK; y++) {
						Plan.Mix mix = y < 3 ? DARK : STONE;
						p.set(i, y, at, mix.pick(p.random));
						p.set(at, y, i, mix.pick(p.random));
					}
				}
				// зубцы: высокий и низкий через один, местами выбиты
				int high = i % 3 == 0 ? 0 : p.random.nextInt(9) == 0 ? 1 : 2;
				for (int y = 0; y < high; y++) {
					p.set(i, WALK + y, side * (WALL + 1), STONE.pick(p.random));
					p.set(side * (WALL + 1), WALK + y, i, STONE.pick(p.random));
				}
				if (high == 0) {
					p.set(i, WALK, side * (WALL + 1), Parts.slab(Blocks.STONE_BRICK_SLAB, false));
					p.set(side * (WALL + 1), WALK, i, Parts.slab(Blocks.STONE_BRICK_SLAB, false));
				}
				p.set(i, WALK - 1, side * (WALL + 1), Parts.bracket(Blocks.STONE_BRICK_STAIRS, side > 0 ? NORTH : SOUTH));
				p.set(side * (WALL + 1), WALK - 1, i, Parts.bracket(Blocks.STONE_BRICK_STAIRS, side > 0 ? WEST : EAST));
			}
			// контрфорсы снаружи
			if (Math.abs(i) % 6 == 5 && Math.abs(i) > 6) {
				for (int side = -1; side <= 1; side += 2) {
					p.fill(i, 0, side * 18, i, 4, side * 18, DARK);
					p.set(i, 5, side * 18, Parts.stair(Blocks.DEEPSLATE_BRICK_STAIRS, side > 0 ? NORTH : SOUTH));
					p.fill(side * 18, 0, i, side * 18, 4, i, DARK);
					p.set(side * 18, 5, i, Parts.stair(Blocks.DEEPSLATE_BRICK_STAIRS, side > 0 ? WEST : EAST));
				}
			}
		}
	}

	private static void gate(Plan p, Plan.Ground ground) {
		// две тонкие башенки и арка между ними
		for (int side = -1; side <= 1; side += 2) {
			int cx = side * 5;
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					if (round(x, z, 2)) {
						p.drop(cx + x, -1, WALL + z, DARK.pick(p.random));
						for (int y = 0; y < 16; y++) {
							boolean edge = !round(x, z, 1);
							p.set(cx + x, y, WALL + z, edge || y == 7 || y == 11 ? (y < 4 ? DARK : STONE).pick(p.random) : AIR);
						}
					}
				}
			}
			slit(p, cx, 4, WALL + 2, 2);
			slit(p, cx, 13, WALL + 2, 2);
			slit(p, cx + side * 2, 13, WALL, 2);
			spire(p, cx, WALL, 2.8, 16, 11);
		}
		for (int x = -2; x <= 2; x++) {
			for (int z = WALL - 2; z <= WALL + 2; z++) {
				int arch = Math.abs(x) == 2 ? 3 : Math.abs(x) == 1 ? 5 : 6;
				p.drop(x, -1, z, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
				for (int y = 0; y <= 11; y++) {
					p.set(x, y, z, y < arch ? AIR : y == 11 ? AIR : STONE.pick(p.random));
				}
				p.set(x, 11, z, z == WALL + 2 || z == WALL - 2 ? x % 2 == 0 ? Blocks.STONE_BRICKS.defaultBlockState() : Parts.slab(Blocks.STONE_BRICK_SLAB, false) : AIR);
			}
			// опускная решётка застряла на полпути
			for (int y = 3; y < (Math.abs(x) == 2 ? 3 : Math.abs(x) == 1 ? 5 : 6); y++) {
				p.set(x, y, WALL + 1, Blocks.IRON_BARS);
			}
		}
		slit(p, 0, 8, WALL + 2, 2);
		// проход по стене насквозь через надвратную комнату
		p.air(-3, WALK, WALL - 1, 3, WALK + 1, WALL);
		p.fill(-3, WALK - 1, WALL - 1, 3, WALK - 1, WALL, Blocks.STONE_BRICKS.defaultBlockState());
		for (int side = -1; side <= 1; side += 2) {
			p.air(side * 3, WALK, WALL, side * 7, WALK + 1, WALL);
		}
		p.air(-2, 0, WALL + 3, 2, 3, WALL + 3);
		Parts.steps(p, ground, 0, 0, WALL + 3, SOUTH, 2, Blocks.DEEPSLATE_BRICK_STAIRS, Blocks.DEEPSLATE_BRICKS);
	}

	// ---------- парадный зал ----------

	private static void hall(Plan p) {
		int x1 = -13;
		int x2 = 13;
		int z1 = -15;
		int z2 = -3;
		int high = 13;
		p.fill(x1 + 1, -1, z1 + 1, x2 - 1, -1, z2 - 1, FLOOR);
		p.fill(x1, 0, z1, x2, high, z2, AIR);
		for (int y = 0; y <= high; y++) {
			Plan.Mix mix = y < 3 ? DARK : STONE;
			for (int x = x1; x <= x2; x++) {
				p.set(x, y, z1, mix.pick(p.random));
				p.set(x, y, z2, mix.pick(p.random));
			}
			for (int z = z1; z <= z2; z++) {
				p.set(x1, y, z, mix.pick(p.random));
				p.set(x2, y, z, mix.pick(p.random));
			}
		}
		// стрельчатые окна во двор и на север, между ними контрфорсы
		for (int x : new int[]{-10, -6, 6, 10}) {
			lancet(p, x, 3, z2, 7);
			lancet(p, x, 6, z1, 5);
		}
		for (int x : new int[]{-12, -8, -4, 4, 8, 12}) {
			p.fill(x, 0, z2 + 1, x, 8, z2 + 1, DARK);
			p.set(x, 9, z2 + 1, Parts.stair(Blocks.DEEPSLATE_BRICK_STAIRS, NORTH));
			p.set(x, 10, z2 + 1, AIR);
		}

		// крутая двускатная крыша: два блока вверх на каждый внутрь
		int middle = (z1 + z2) / 2;
		int half = (z2 - z1) / 2 + 1;
		for (int i = 0; i <= half; i++) {
			int y = high + i * 2 - 1;
			for (int x = x1 - 1; x <= x2 + 1; x++) {
				for (int side = -1; side <= 1; side += 2) {
					int z = middle + side * (half - i);
					p.set(x, y, z, i == 0 ? Parts.bracket(Blocks.DEEPSLATE_TILE_STAIRS, side > 0 ? NORTH : SOUTH) : p.random.nextInt(11) == 0 ? Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState() : TILE);
					p.set(x, y + 1, z, Parts.stair(Blocks.DEEPSLATE_TILE_STAIRS, side > 0 ? NORTH : SOUTH));
				}
			}
			if (i < half) {
				for (int z = middle - half + i + 1; z <= middle + half - i - 1; z++) {
					for (int x : new int[]{x1, x2}) {
						p.set(x, y, z, STONE.pick(p.random));
						p.set(x, y + 1, z, STONE.pick(p.random));
					}
				}
			}
		}
		int ridge = high + half * 2;
		for (int x = x1 - 1; x <= x2 + 1; x++) {
			p.set(x, ridge, middle, TILE);
			p.set(x, ridge + 1, middle, x % 3 == 0 ? Blocks.DEEPSLATE_TILE_WALL.defaultBlockState() : Parts.slab(Blocks.DEEPSLATE_TILE_SLAB, false));
		}
		// игла над серединой конька: её видно раньше башен
		for (int y = ridge - 1; y <= ridge + 4; y++) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					boolean corner = x != 0 && z != 0;
					p.set(x, y, middle + z, y < ridge + 2 || y == ridge + 4 ? DARK.pick(p.random) : corner ? Blocks.POLISHED_DEEPSLATE_WALL.defaultBlockState() : AIR);
				}
			}
		}
		p.set(0, ridge + 3, middle, Parts.bell(net.minecraft.world.level.block.state.properties.BellAttachType.CEILING, NORTH));
		spire(p, 0, middle, 2.4, ridge + 5, 9);
		for (int x : new int[]{x1, x2}) {      // окно-роза в щипце
			for (int y = 0; y < 5; y++) {
				for (int z = -2; z <= 2; z++) {
					if (Math.abs(z) + Math.abs(y - 2) <= 2) {
						p.set(x, high + 2 + y, middle + z, Blocks.GRAY_STAINED_GLASS_PANE);
					}
				}
			}
		}

		// стропила, цепи и люстры
		for (int x = -9; x <= 9; x += 6) {
			for (int z = z1 + 1; z < z2; z++) {
				p.set(x, high, z, Parts.log(Blocks.DARK_OAK_LOG, Direction.Axis.Z));
			}
			p.fill(x, high + 1, middle, x, ridge - 2, middle, Blocks.DARK_OAK_LOG.defaultBlockState());
			p.fill(x, 9, middle, x, high - 1, middle, Blocks.CHAIN.defaultBlockState());
			p.set(x, 8, middle, x == -3 ? Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true) : Blocks.CHAIN.defaultBlockState());
		}
		// колонны
		for (int x : new int[]{-9, -3, 3, 9}) {
			for (int z : new int[]{z2 - 2}) {
				p.set(x, 0, z, Blocks.POLISHED_DEEPSLATE);
				p.fill(x, 1, z, x, high - 1, z, Blocks.POLISHED_BASALT.defaultBlockState());
				p.set(x, high - 1, z, Blocks.POLISHED_DEEPSLATE);
			}
		}

		// парадная дверь и колокольчик
		lancet(p, 0, 5, z2, 5);
		for (int x = -1; x <= 1; x++) {
			p.air(x, 0, z2, x, 2, z2);
			p.set(x, 2, z2, x == 0 ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : Blocks.IRON_BARS.defaultBlockState());
			p.fill(x, 0, z2, x, 1, z2, Blocks.IRON_BARS.defaultBlockState());
			p.set(x, 3, z2, x == 0 ? Blocks.CHISELED_DEEPSLATE.defaultBlockState() : Parts.stair(Blocks.DEEPSLATE_BRICK_STAIRS, x < 0 ? EAST : WEST).setValue(net.minecraft.world.level.block.StairBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP));
		}
		Parts.door(p, 0, 0, z2, Blocks.DARK_OAK_DOOR, NORTH, false);
		p.set(2, 1, z2 + 1, StoryInit.DOOR_BELL.defaultBlockState().setValue(DoorBellBlock.FACING, SOUTH));
		p.mark("bell", 2, 1, z2 + 1);

		// ковёр от двери, длинный стол, накрытый на одного
		p.fill(0, 0, z2 - 1, 0, 0, middle + 2, Blocks.RED_CARPET.defaultBlockState());
		for (int x = -6; x <= 6; x++) {
			boolean leg = Math.abs(x) == 6 || Math.abs(x) == 2;
			for (int z = middle; z <= middle + 1; z++) {
				p.set(x, 0, z, leg ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : Parts.slab(Blocks.DARK_OAK_SLAB, true));
			}
			if (Math.abs(x) % 2 == 1) {
				p.set(x, 0, middle - 1, Parts.stair(Blocks.DARK_OAK_STAIRS, NORTH));
				p.set(x, 0, middle + 2, Parts.stair(Blocks.DARK_OAK_STAIRS, SOUTH));
			}
		}
		p.set(0, 0, middle + 2, Blocks.RED_CARPET);
		p.set(-7, 0, middle, Parts.stair(Blocks.DARK_OAK_STAIRS, WEST));
		p.set(-6, 1, middle, candle(1, true));
		p.set(-6, 1, middle + 1, Blocks.FLOWER_POT);
		p.set(4, 1, middle, candle(3, false));
		p.set(0, 1, middle + 1, candle(2, false));

		// камин на востоке
		p.fill(12, 0, middle - 2, 12, 5, middle + 2, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
		p.fill(12, 0, middle - 1, 12, 1, middle + 1, AIR);
		p.fill(12, 0, middle - 1, 12, 0, middle + 1, Blocks.CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false));
		p.set(11, 3, middle, wallBanner(Blocks.BLACK_WALL_BANNER, WEST));
		Parts.wardrobe(p, 12, 0, z1 + 1, SOUTH, Wood.DARK_OAK);
		p.chest(12, 0, z2 - 1, Parts.barrel(Direction.UP), Parts.loot("castle"));

		// галерея вдоль севера: лестница на неё поднимается с востока на запад
		int gallery = 6;
		for (int i = 0; i <= gallery; i++) {
			for (int z = z1 + 1; z <= z1 + 2; z++) {
				p.set(4 - i, i, z, Parts.stair(Blocks.DARK_OAK_STAIRS, WEST));
				if (i > 0) {
					p.set(4 - i, i - 1, z, Blocks.DARK_OAK_PLANKS);
				}
			}
			p.fill(4 - i, 0, z1 + 3, 4 - i, i, z1 + 3, i == gallery ? Blocks.DARK_OAK_LOG.defaultBlockState() : AIR);
		}
		p.fill(-12, gallery, z1 + 1, -3, gallery, z1 + 3, Blocks.DARK_OAK_PLANKS.defaultBlockState());
		for (int x = -12; x <= -3; x++) {
			p.set(x, gallery + 1, z1 + 3, Blocks.DARK_OAK_FENCE);
		}
		for (int x : new int[]{-12, -8, -3}) {
			p.fill(x, 0, z1 + 3, x, gallery - 1, z1 + 3, Blocks.DARK_OAK_LOG.defaultBlockState());
		}
		Parts.wardrobe(p, -7, gallery + 1, z1 + 1, SOUTH, Wood.DARK_OAK);
		p.set(-10, gallery + 1, z1 + 1, Blocks.BOOKSHELF);
		p.set(-9, gallery + 1, z1 + 1, Blocks.BOOKSHELF);
		p.set(-9, gallery + 2, z1 + 1, candle(2, false));
		p.set(-5, gallery + 1, z1 + 1, Blocks.LECTERN);
		// спуск в склеп под галереей
		for (int i = 0; i <= 8; i++) {
			for (int z = z1 + 1; z <= z1 + 2; z++) {
				int x = -4 - i;
				if (x > x1) {
					p.set(x, -1 - i, z, Parts.stair(Blocks.DEEPSLATE_BRICK_STAIRS, EAST));
					for (int up = 1; up <= 4; up++) {
						if (-1 - i + up < 0) {
							p.set(x, -1 - i + up, z, AIR);
						}
					}
				}
			}
		}
		for (int x = -8; x <= -5; x++) {
			if (p.empty(x, 0, z1 + 3)) {
				p.set(x, 0, z1 + 3, Blocks.DARK_OAK_FENCE);
			}
		}
		for (int z = z1 + 1; z <= z1 + 2; z++) {
			p.set(-9, 0, z, Blocks.DARK_OAK_FENCE);
		}
	}

	/** Высокое узкое окно с острым верхом */
	private static void lancet(Plan p, int x, int y, int z, int high) {
		p.fill(x, y, z, x, y + high - 1, z, Blocks.GRAY_STAINED_GLASS_PANE.defaultBlockState());
		p.set(x, y + high, z, Blocks.CHISELED_DEEPSLATE);
		for (int side = -1; side <= 1; side += 2) {
			p.set(x + side, y + high - 1, z, Blocks.DEEPSLATE_BRICKS);
			p.set(x + side, y - 1, z, Blocks.DEEPSLATE_BRICKS);
		}
		p.set(x, y - 1, z, Blocks.POLISHED_DEEPSLATE);
	}

	public static BlockState candle(int count, boolean lit) {
		return Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, count).setValue(CandleBlock.LIT, lit);
	}

	private static BlockState wallBanner(Block banner, Direction out) {
		return banner.defaultBlockState().setValue(WallBannerBlock.FACING, out);
	}

	// ---------- флигель: кухня внизу, спальня наверху ----------

	private static void wing(Plan p) {
		int x1 = 8;
		int x2 = 15;
		int z1 = 1;
		int z2 = 11;
		p.fill(x1 + 1, -1, z1 + 1, x2, -1, z2 - 1, Blocks.SPRUCE_PLANKS.defaultBlockState());
		for (int y = 0; y <= 9; y++) {
			for (int x = x1; x <= x2; x++) {
				for (int z = z1; z <= z2; z++) {
					boolean edge = x == x1 || z == z1 || z == z2;
					if (edge) {
						boolean frame = y > 4 && ((x - x1) % 4 == 0 && x != x2 || (z - z1) % 5 == 0 && x == x1);
						p.set(x, y, z, y < 5 ? DARK.pick(p.random) : frame ? Blocks.DARK_OAK_LOG.defaultBlockState()
								: y == 9 || y == 5 ? Parts.log(Blocks.DARK_OAK_LOG, x == x1 ? Direction.Axis.Z : Direction.Axis.X) : Blocks.MUD_BRICKS.defaultBlockState());
					} else if (x < x2 || y >= WALK) {
						p.set(x, y, z, y == 4 ? Blocks.SPRUCE_PLANKS.defaultBlockState() : AIR);
					}
				}
			}
		}
		p.fill(x2, WALK, z1, x2, 9, z2, Blocks.MUD_BRICKS.defaultBlockState());
		p.fill(x2, 0, z1 + 1, x2, 3, z2 - 1, DARK);
		p.fill(x2, 4, z1 + 1, x2, 7, z2 - 1, STONE);
		// крыша коньком вдоль z
		for (int i = 0; i <= 4; i++) {
			for (int z = z1 - 1; z <= z2 + 1; z++) {
				for (int side = -1; side <= 1; side += 2) {
					int x = side < 0 ? x1 - 1 + i : x2 + 1 - i;
					p.set(x, 9 + i * 2, z, i == 0 ? Parts.bracket(Blocks.DEEPSLATE_TILE_STAIRS, side < 0 ? EAST : WEST) : TILE);
					p.set(x, 10 + i * 2, z, Parts.stair(Blocks.DEEPSLATE_TILE_STAIRS, side < 0 ? EAST : WEST));
				}
			}
			for (int z : new int[]{z1, z2}) {
				for (int x = x1 + i; x <= x2 - i; x++) {
					p.set(x, 9 + i * 2, z, Blocks.MUD_BRICKS);
					p.set(x, 10 + i * 2, z, Blocks.MUD_BRICKS);
				}
			}
		}
		for (int z = z1 - 1; z <= z2 + 1; z++) {
			p.set(11, 19, z, Parts.slab(Blocks.DEEPSLATE_TILE_SLAB, false));
			p.set(12, 19, z, Parts.slab(Blocks.DEEPSLATE_TILE_SLAB, false));
		}
		p.fill(14, 10, 9, 14, 20, 9, Blocks.BRICKS.defaultBlockState());
		p.set(14, 21, 9, Blocks.BRICK_WALL);

		Parts.door(p, x1, 0, 6, Blocks.DARK_OAK_DOOR, EAST, true);
		for (int z : new int[]{3, 9}) {
			p.set(x1, 1, z, Blocks.IRON_BARS);
			p.set(x1, 7, z, Blocks.GLASS_PANE);
			Parts.shutter(p, x1 - 1, 7, z, WEST, Wood.DARK_OAK, z == 3);
		}
		p.set(11, 7, z2, Blocks.GLASS_PANE);
		Parts.shutter(p, 11, 7, z2 + 1, SOUTH, Wood.DARK_OAK, false);
		// кухня
		p.set(14, 0, 9, Parts.furnace(WEST));
		p.set(14, 0, 8, Blocks.SMOKER.defaultBlockState().setValue(net.minecraft.world.level.block.SmokerBlock.FACING, WEST));
		p.fill(14, 1, 9, 14, 3, 9, Blocks.BRICKS.defaultBlockState());
		p.set(14, 0, 7, Blocks.CAULDRON);
		p.chest(9, 0, 10, Parts.barrel(Direction.UP), Parts.loot("castle"));
		p.set(10, 0, 10, Blocks.COMPOSTER);
		p.set(12, 3, 4, Blocks.CHAIN);
		// наверх по приставной лестнице
		Parts.ladder(p, 9, 0, 3, 2, SOUTH);
		Parts.hatch(p, 9, 4, 2, SOUTH, Wood.SPRUCE);
		Parts.bed(p, 13, 5, 9, SOUTH, Blocks.BLACK_BED);
		p.fill(14, 5, 9, 14, 9, 9, Blocks.BRICKS.defaultBlockState());
		Parts.wardrobe(p, 14, 5, 5, WEST, Wood.DARK_OAK);
		p.set(12, 5, 10, Blocks.BOOKSHELF);
		p.set(12, 6, 10, candle(1, true));
		p.chest(14, 5, 2, Parts.barrel(Direction.UP), Parts.loot("castle"));
	}

	// ---------- аркада вдоль западной стены ----------

	private static void arcade(Plan p) {
		for (int z = 0; z <= 13; z++) {
			boolean pillar = z % 4 == 0 || z == 13;
			p.fill(-15, -1, z, -12, -1, z, FLOOR);
			for (int y = 0; y < 4; y++) {
				p.set(-12, y, z, pillar ? (y == 3 ? Blocks.CHISELED_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState() : AIR);
			}
			if (!pillar) {
				int next = z % 4;
				p.set(-12, 3, z, next == 1 ? Parts.bracket(Blocks.STONE_BRICK_STAIRS, NORTH) : next == 3 || z == 12 ? Parts.bracket(Blocks.STONE_BRICK_STAIRS, SOUTH) : AIR);
			}
			p.set(-12, 4, z, STONE.pick(p.random));
			p.fill(-15, 4, z, -13, 4, z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
			p.set(-11, 4, z, Parts.stair(Blocks.DEEPSLATE_TILE_STAIRS, WEST));
			p.set(-12, 5, z, Parts.stair(Blocks.DEEPSLATE_TILE_STAIRS, WEST));
			p.set(-13, 5, z, TILE);
			p.set(-13, 6, z, Parts.stair(Blocks.DEEPSLATE_TILE_STAIRS, WEST));
			p.fill(-15, 5, z, -14, 6, z, TILE);
			p.set(-14, 7, z, Parts.stair(Blocks.DEEPSLATE_TILE_STAIRS, WEST));
			p.set(-15, 7, z, TILE);
		}
		Parts.wardrobe(p, -15, 0, 6, EAST, Wood.SPRUCE);
		p.set(-15, 0, 2, Blocks.BARREL);
		p.set(-15, 0, 10, Blocks.HAY_BLOCK);
		p.set(-15, 1, 10, Blocks.COBWEB);
		p.set(-14, 0, 13, Blocks.COBWEB);
	}

	// ---------- двор ----------

	private static void yard(Plan p) {
		for (int z = -2; z <= 14; z++) {
			for (int x = -1; x <= 1; x++) {
				p.set(x, -1, z, Plan.Mix.of(Blocks.POLISHED_DEEPSLATE, 2, Blocks.DEEPSLATE_TILES, 2, Blocks.CRACKED_DEEPSLATE_TILES, 1).pick(p.random));
			}
		}
		// мёртвое дерево
		int[][] tree = {{-6, 0, 7}, {-6, 1, 7}, {-6, 2, 7}, {-6, 3, 7}, {-6, 4, 7}, {-6, 5, 7}, {-7, 3, 7}, {-7, 4, 7}, {-8, 4, 7}, {-8, 5, 7}, {-5, 5, 7}, {-5, 6, 7}, {-6, 5, 8}, {-6, 6, 8}, {-6, 7, 8}};
		for (int[] at : tree) {
			p.set(at[0], at[1], at[2], Blocks.STRIPPED_DARK_OAK_WOOD);
		}
		for (int[] at : new int[][]{{-8, 6, 7}, {-9, 4, 7}, {-4, 6, 7}, {-5, 7, 7}, {-6, 8, 8}, {-6, 7, 9}, {-7, 5, 7}}) {
			p.set(at[0], at[1], at[2], Blocks.DARK_OAK_FENCE);
		}
		p.set(-6, -1, 7, Blocks.PACKED_MUD);
		// могильные камни у аркады: имена стёрты
		for (int z = 3; z <= 11; z += 2) {
			if (z != 7) {
				p.set(-9, 0, z, z == 5 ? Parts.stair(Blocks.STONE_BRICK_STAIRS, WEST) : Blocks.STONE_BRICK_WALL.defaultBlockState());
				p.set(-8, -1, z, Blocks.PACKED_MUD);
			}
		}
	}

	// ---------- склеп под залом ----------

	private static void room(Plan p, int x1, int y1, int z1, int x2, int y2, int z2) {
		for (int x = x1 - 1; x <= x2 + 1; x++) {
			for (int z = z1 - 1; z <= z2 + 1; z++) {
				for (int y = y1 - 1; y <= y2 + 1; y++) {
					boolean edge = x < x1 || x > x2 || z < z1 || z > z2 || y < y1 || y > y2;
					if (!edge) {
						p.set(x, y, z, AIR);
					} else if (p.get(x, y, z) == null) {
						p.set(x, y, z, (y < y1 ? FLOOR : DARK).pick(p.random));
					}
				}
				p.drops.put(net.minecraft.core.BlockPos.asLong(x, y1 - 1, z), Blocks.COBBLED_DEEPSLATE.defaultBlockState());
			}
		}
	}

	private static void crypt(Plan p) {
		room(p, -9, DEEP, -13, 7, DEEP + 5, -5);
		// площадка под лестницей и проход к залу склепа
		room(p, -15, DEEP, -14, -12, DEEP + 3, -8);
		room(p, -12, DEEP, -10, -10, DEEP + 2, -8);
		for (int x : new int[]{-6, -1, 4}) {
			for (int z : new int[]{-12, -6}) {
				if (x != -1) {
					p.fill(x, DEEP, z, x, DEEP + 5, z, Blocks.POLISHED_BASALT.defaultBlockState());
					p.set(x, DEEP, z, Blocks.CHISELED_DEEPSLATE);
					for (int side = -1; side <= 1; side += 2) {
						p.set(x + side, DEEP + 5, z, Parts.bracket(Blocks.DEEPSLATE_BRICK_STAIRS, side > 0 ? WEST : EAST));
					}
				}
			}
		}
		// ниши в стенах: полки с пустыми гробами
		for (int x : new int[]{-8, -4, 2, 6}) {
			for (int z : new int[]{-14, -4}) {
				p.set(x, DEEP + 1, z, AIR);
				p.set(x, DEEP + 1, z + (z < -9 ? -1 : 1), DARK.pick(p.random));
				p.set(x, DEEP + 1, z, x == 2 ? candle(1, false) : x == -4 ? Blocks.SKELETON_SKULL.defaultBlockState() : Blocks.COBWEB.defaultBlockState());
			}
		}
		// возвышение и саркофаг: плита из трёх блоков, середина - наш блок с углублениями
		int cx = -1;
		int cz = -9;
		for (int x = -3; x <= 3; x++) {
			for (int z = -2; z <= 2; z++) {
				boolean edge = Math.abs(x) == 3 || Math.abs(z) == 2;
				p.set(cx + x, DEEP, cz + z, edge ? Parts.stair(Blocks.POLISHED_DEEPSLATE_STAIRS, x == -3 ? EAST : x == 3 ? WEST : z < 0 ? SOUTH : NORTH) : Blocks.POLISHED_DEEPSLATE.defaultBlockState());
			}
		}
		p.set(cx, DEEP + 1, cz, StoryInit.SARCOPHAGUS.defaultBlockState());
		p.set(cx - 1, DEEP + 1, cz, Parts.stair(Blocks.POLISHED_DEEPSLATE_STAIRS, EAST));
		p.set(cx + 1, DEEP + 1, cz, Parts.stair(Blocks.POLISHED_DEEPSLATE_STAIRS, WEST));
		p.mark("tomb", cx, DEEP + 1, cz);
		// двенадцать свечей: часы последней ночи
		int[][] candles = {{-2, -1}, {-1, -1}, {0, -1}, {1, -1}, {2, -1}, {2, 0}, {2, 1}, {1, 1}, {0, 1}, {-1, 1}, {-2, 1}, {-2, 0}};
		for (int[] at : candles) {
			p.set(cx + at[0], DEEP + 1, cz + at[1], candle(1 + p.random.nextInt(3), false));
		}
		p.chest(-9, DEEP, -13, Parts.barrel(Direction.UP), Parts.loot("tomb"));
		Parts.wardrobe(p, -5, DEEP, -13, SOUTH, Wood.DARK_OAK);
		p.set(-14, DEEP, -8, Blocks.BARREL);
		p.set(-12, DEEP + 3, -13, Blocks.COBWEB);
	}

	/** Тайный ход: за чёрным полотнищем в восточной стене склепа, выходит люком в пол северо-восточной башни */
	private static void passage(Plan p) {
		int z = -9;
		tunnel(p, 8, z, 17, z);
		tunnel(p, 17, -17, 17, z);
		p.set(7, DEEP + 2, z, wallBanner(Blocks.BLACK_WALL_BANNER, WEST));
		p.set(11, DEEP + 1, z, Blocks.COBWEB);
		p.set(17, DEEP + 1, -12, Blocks.COBWEB);
		// колодец с лестницей вверх
		for (int y = DEEP; y < -1; y++) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (p.get(17 + dx, y, -17 + dz) == null) {
						p.set(17 + dx, y, -17 + dz, DARK.pick(p.random));
					}
				}
			}
		}
		Parts.ladder(p, 17, DEEP, -2, -17, NORTH);
		p.fill(17, DEEP, -16, 17, DEEP + 1, -16, AIR);
		p.fill(17, DEEP + 2, -16, 17, -2, -16, DARK);
		Parts.hatch(p, 17, -1, -17, NORTH, Wood.DARK_OAK);
	}

	private static void tunnel(Plan p, int x1, int z1, int x2, int z2) {
		for (int x = x1; x <= x2; x++) {
			for (int z = z1; z <= z2; z++) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						for (int y = DEEP - 1; y <= DEEP + 2; y++) {
							if (p.get(x + dx, y, z + dz) == null) {
								p.set(x + dx, y, z + dz, DARK.pick(p.random));
							}
						}
					}
				}
			}
		}
		p.air(x1, DEEP, z1, x2, DEEP + 1, z2);
	}
}
