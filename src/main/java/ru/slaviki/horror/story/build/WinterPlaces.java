package ru.slaviki.horror.story.build;

import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.story.PropBlock;
import ru.slaviki.horror.story.StoryInit;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;

/** Зимние места смены: каток, вахтовка, ретранслятор, почта. Всё вровень с землёй и в снегу, вход с юга. */
public final class WinterPlaces {
	private static final BlockState FENCE = Blocks.SPRUCE_FENCE.defaultBlockState();
	private static final BlockState PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();
	private static final BlockState PANE = Blocks.GLASS_PANE.defaultBlockState();

	private WinterPlaces() {
	}

	/** Площадка вровень с землёй: холм срезан, ямы досыпаны. Голую землю в конце заметает снегом */
	private static void yard(Plan p, int x1, int z1, int x2, int z2) {
		p.glade(x1, z1, x2, z2, 30);
		for (int x = x1; x <= x2; x++) {
			for (int z = z1; z <= z2; z++) {
				p.drop(x, -1, z, Blocks.DIRT.defaultBlockState());
				p.air(x, 0, z, x, 8, z);
			}
		}
		p.later(() -> {
			for (int x = x1; x <= x2; x++) {
				for (int z = z1; z <= z2; z++) {
					BlockState under = p.get(x, -1, z);
					if (under != null && under.is(Blocks.DIRT)) {
						snow(p, x, 0, z, 1);
					}
				}
			}
		});
	}

	/** Только в пустую клетку над целым верхом: иначе снег осыплется при первом же соседе */
	private static void snow(Plan p, int x, int y, int z, int layers) {
		BlockState under = p.get(x, y - 1, z);
		if (p.empty(x, y, z) && under != null
				&& Block.isFaceFull(under.getCollisionShape(EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO), Direction.UP)) {
			p.set(x, y, z, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers));
		}
	}

	private static void lamp(Plan p, int x, int y, int z) {
		p.set(x, y, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
	}

	/** Рубильник на стене; out - от стены */
	private static void lever(Plan p, int x, int y, int z, Direction out) {
		p.set(x, y, z, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, out));
		p.mark("lever", x, y, z);
	}

	private static void chest(Plan p, int x, int y, int z, BlockState state, String loot) {
		p.chest(x, y, z, state, Parts.loot(loot));
		p.mark("chest", x, y, z);
	}

	/** Коробка стен с полом: углы из брёвен, высота три, перекрытие на y = 3 */
	private static void cabin(Plan p, int x1, int z1, int x2, int z2, Block wall) {
		p.fill(x1, -1, z1, x2, -1, z2, PLANKS);
		p.fill(x1, 0, z1, x2, 2, z2, wall.defaultBlockState());
		p.air(x1 + 1, 0, z1 + 1, x2 - 1, 2, z2 - 1);
		for (int x : new int[]{x1, x2}) {
			for (int z : new int[]{z1, z2}) {
				p.fill(x, 0, z, x, 2, z, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
			}
		}
		p.fill(x1, 3, z1, x2, 3, z2, PLANKS);
	}

	/** Плоская крыша со свесом в блок: тёмная кромка, на ней шапка снега, к середине выше */
	private static void cap(Plan p, int x1, int z1, int x2, int z2, int y, Block edge) {
		for (int x = x1 - 1; x <= x2 + 1; x++) {
			for (int z = z1 - 1; z <= z2 + 1; z++) {
				boolean out = x < x1 || x > x2 || z < z1 || z > z2;
				if (out) {
					p.add(x, y, z, Parts.slab(edge, true));
				}
				snow(p, x, y + 1, z, out ? 2 + p.random.nextInt(2) : x == x1 || x == x2 || z == z1 || z == z2 ? 4 : 5 + p.random.nextInt(2));
			}
		}
	}

	/** Тропа, которую протоптали к двери */
	private static void path(Plan p, int x, int z1, int z2) {
		for (int z = z1; z <= z2; z++) {
			p.set(x, -1, z, Blocks.DIRT_PATH);
		}
	}

	/** Фонарь на столбике */
	private static void post(Plan p, int x, int z) {
		p.set(x, 0, z, FENCE);
		p.set(x, 1, z, FENCE);
		p.set(x, 2, z, Blocks.LANTERN);
	}

	// ---------- каток ----------

	private static boolean onIce(int x, int z) {
		return Math.pow(x / 8.5, 2) + Math.pow(z / 6.5, 2) <= 1;
	}

	private static boolean rim(int x, int z) {
		if (onIce(x, z)) {
			return false;
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (onIce(x + dx, z + dz)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Лёд 17x13, бортик из снега и заборчика, по кругу столбы с погашенными гирляндами, будка проката и ёлка */
	public static void rink(Plan p, Plan.Ground ground) {
		yard(p, -13, -9, 16, 9);
		for (int x = -9; x <= 9; x++) {
			for (int z = -7; z <= 7; z++) {
				if (onIce(x, z)) {
					// плотный лёд: обычный растаял бы под фонарём
					p.drop(x, -2, z, Blocks.DIRT.defaultBlockState());
					p.set(x, -1, z, Blocks.PACKED_ICE);
				} else if (rim(x, z) && !(z > 0 && Math.abs(x) <= 1)) {
					if (z < 0) {
						p.set(x, 0, z, FENCE);
					} else {
						snow(p, x, 0, z, 5);
					}
				}
			}
		}
		for (int[] at : new int[][]{{-9, -3}, {-9, 3}, {9, -3}, {9, 3}, {-4, -7}, {4, -7}, {-4, 7}, {4, 7}}) {
			p.fill(at[0], 0, at[1], at[0], 3, at[1], FENCE);
			for (Direction dir : Math.abs(at[0]) == 9 ? new Direction[]{NORTH, SOUTH} : new Direction[]{WEST, EAST}) {
				int x = at[0] + dir.getStepX(), z = at[1] + dir.getStepZ();
				p.set(x, 3, z, FENCE);
				Parts.garland(p, x, 2, z, dir);
			}
		}
		// щиток: стойка и на ней рубильник, от гирлянд в стороне, чтобы они не слушали редстоун
		p.set(3, 0, 8, FENCE);
		p.set(3, 1, 8, Blocks.POLISHED_ANDESITE);
		lever(p, 3, 1, 9, SOUTH);
		// будка проката 4x5
		cabin(p, 11, -2, 14, 2, Blocks.SPRUCE_PLANKS);
		cap(p, 11, -2, 14, 2, 3, Blocks.DARK_OAK_SLAB);
		Parts.door(p, 11, 0, 0, Blocks.SPRUCE_DOOR, WEST, false);
		p.set(11, 1, -1, PANE);
		lamp(p, 12, 2, 0);
		chest(p, 13, 0, 1, Parts.barrel(WEST), "rink");
		p.set(13, 0, -1, Parts.stair(Blocks.SPRUCE_STAIRS, EAST));
		// лавка спиной к дороге
		for (int x = 5; x <= 7; x++) {
			p.set(x, 0, 8, Parts.stair(Blocks.SPRUCE_STAIRS, SOUTH));
		}
		Parts.tree(p, -12, 0, 0);
		Parts.steps(p, ground, 0, 0, 10, SOUTH, 1, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS);
	}

	// ---------- вахтовка ----------

	/** Автобус смены 4x11 носом на восток: рыжий низ, белый верх, крыша скруглена. Северный борт в сугробе, одна фара ещё горит */
	public static void bus(Plan p, Plan.Ground ground) {
		yard(p, -8, -5, 8, 6);
		BlockState low = Blocks.ORANGE_TERRACOTTA.defaultBlockState(), high = Blocks.SMOOTH_QUARTZ.defaultBlockState();
		for (int x = -5; x <= 5; x++) {
			for (int z = -2; z <= 1; z++) {
				boolean side = z == -2 || z == 1, end = x == -5 || x == 5;
				boolean wheel = side && (x == -3 || x == 4);
				// днище выше земли, между колёсами просвет
				p.set(x, 0, z, wheel ? Blocks.BLACK_CONCRETE.defaultBlockState() : side || end ? Parts.slab(Blocks.WAXED_EXPOSED_CUT_COPPER_SLAB, true) : Blocks.GRAY_CONCRETE.defaultBlockState());
				if (side || end) {
					boolean pillar = side ? end || x == -2 || x == 1 : false;
					p.set(x, 1, z, low);
					p.fill(x, 2, z, x, 3, z, pillar ? high : PANE);
				}
				p.set(x, 4, z, side ? Parts.stair(Blocks.SMOOTH_QUARTZ_STAIRS, z < 0 ? SOUTH : NORTH) : end ? Parts.stair(Blocks.SMOOTH_QUARTZ_STAIRS, x < 0 ? EAST : WEST) : high);
				snow(p, x, 5, z, x > -3 && x < 2 ? 3 : 2);
			}
		}
		// морда: решётка, бампер, мёртвая фара и живая
		for (int z = -2; z <= 1; z++) {
			p.set(6, 0, z, Parts.slab(Blocks.POLISHED_ANDESITE_SLAB, true));
		}
		p.set(5, 1, -2, Blocks.REDSTONE_LAMP);
		p.set(5, 1, 1, Blocks.OCHRE_FROGLIGHT);
		p.fill(6, 1, -1, 6, 1, 0, Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, EAST).setValue(TrapDoorBlock.OPEN, true));
		// дверь сорвана, одно стекло выбито
		p.air(2, 1, 1, 2, 2, 1);
		p.air(-1, 2, 1, -1, 3, 1);
		p.set(2, 0, 2, Parts.stair(Blocks.POLISHED_ANDESITE_STAIRS, NORTH));
		for (int x : new int[]{-4, -2, 0}) {
			p.set(x, 1, -1, Parts.stair(Blocks.SPRUCE_STAIRS, WEST));
		}
		// кабина: кресло водителя и руль
		p.set(3, 1, -1, Parts.stair(Blocks.DARK_OAK_STAIRS, WEST));
		p.set(4, 1, -1, Blocks.GRINDSTONE.defaultBlockState().setValue(net.minecraft.world.level.block.GrindstoneBlock.FACE, AttachFace.FLOOR));
		chest(p, -4, 1, 0, Parts.barrel(Direction.UP), "bus");
		chest(p, 1, 1, -1, Parts.facing(Blocks.CHEST, SOUTH), "bus_cab");
		lamp(p, 0, 3, 0);
		// обжились, пока ждали: нитка от аккумулятора, откидной столик, половик, карта за креслом. Мест три, кружек четыре
		for (int x = -4; x <= 1; x++) {
			Parts.lights(p, x, 3, -1, SOUTH);
		}
		p.set(-1, 1, -1, Parts.slab(Blocks.SPRUCE_SLAB, true));
		p.set(-1, 2, -1, ru.slaviki.horror.home.MugsBlock.of(4, 0));
		Parts.rug(p, -3, 0, -2, 0, 1, Blocks.BROWN_CARPET);
		Parts.rug(p, 0, 0, 1, 0, 1, Blocks.BROWN_CARPET);
		p.set(1, 2, -1, StoryInit.CHART.defaultBlockState().setValue(PropBlock.FACING, SOUTH));
		// намело в салон под выбитым окном
		snow(p, -1, 1, 0, 2);
		// сугроб с наветренной стороны, выше к корме
		for (int x = -7; x <= 5; x++) {
			boolean deep = x < 1;
			if (deep) {
				p.set(x, 0, -3, Blocks.SNOW_BLOCK);
				snow(p, x, 1, -3, 3 + p.random.nextInt(5));
			} else {
				snow(p, x, 0, -3, 4 + p.random.nextInt(3));
			}
			snow(p, x, 0, -4, (deep ? 4 : 2) + p.random.nextInt(3));
		}
		for (int z = -2; z <= 1; z++) {
			snow(p, -6, 0, z, 6 - z);
		}
		// грелись снаружи, пока было чем: потухший костёр, брёвна вокруг, ящик
		p.set(-2, 0, 4, Blocks.CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false));
		p.set(-4, 0, 4, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Z));
		p.set(-2, 0, 6, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X));
		p.set(0, 0, 4, Parts.stair(Blocks.SPRUCE_STAIRS, EAST));
		path(p, 2, 2, 6);
		Parts.steps(p, ground, 2, 0, 7, SOUTH, 0, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS);
	}

	// ---------- ретранслятор ----------

	/** Решётчатая мачта с тарелкой и красным огнём, кабель по земле, будка с рубильником и мёртвой рацией */
	public static void relay(Plan p, Plan.Ground ground) {
		yard(p, -8, -4, 7, 5);
		BlockState bars = Blocks.IRON_BARS.defaultBlockState();
		for (int x = -5; x <= -3; x += 2) {
			for (int z = -1; z <= 1; z += 2) {
				p.drop(x, -1, z, Blocks.COBBLESTONE.defaultBlockState());
				p.set(x, 0, z, Blocks.POLISHED_ANDESITE);
				p.fill(x, 1, z, x, 13, z, bars);
			}
		}
		for (int y : new int[]{4, 9, 14}) {
			p.fill(-5, y, -1, -3, y, 1, bars);
			if (y < 14) {
				p.air(-4, y, 0, -4, y, 0);
			}
		}
		// на верхней площадке огонь: мачту видно ночью издалека
		p.set(-4, 14, 0, Blocks.SMOOTH_STONE);
		p.fill(-4, 15, 0, -4, 18, 0, bars);
		p.set(-4, 19, 0, Blocks.LIGHTNING_ROD);
		for (int[] at : new int[][]{{-5, -1}, {-3, 1}}) {
			p.set(at[0], 14, at[1], Blocks.SMOOTH_STONE);
			p.set(at[0], 15, at[1], Blocks.REDSTONE_TORCH);
		}
		// тарелка смотрит на юг: чаша из кварца, в середине штырь
		for (int[] at : new int[][]{{-5, 10}, {-3, 10}, {-4, 9}, {-4, 11}}) {
			p.set(at[0], at[1], 2, Blocks.SMOOTH_QUARTZ);
		}
		// углы срезаны ступенями, чтобы чаша была круглой
		for (int x : new int[]{-5, -3}) {
			BlockState corner = Parts.stair(Blocks.SMOOTH_QUARTZ_STAIRS, x < -4 ? EAST : WEST);
			p.set(x, 11, 2, corner);
			p.set(x, 9, 2, corner.setValue(net.minecraft.world.level.block.StairBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP));
		}
		p.set(-4, 10, 2, Blocks.IRON_BLOCK);
		p.set(-4, 10, 3, Blocks.LIGHTNING_ROD.defaultBlockState().setValue(net.minecraft.world.level.block.LightningRodBlock.FACING, SOUTH));

		cabin(p, 1, -2, 5, 2, Blocks.STONE_BRICKS);
		Plan.Mix stone = Plan.Mix.of(Blocks.STONE_BRICKS, 6, Blocks.CRACKED_STONE_BRICKS, 2, Blocks.MOSSY_STONE_BRICKS, 1);
		for (int z : new int[]{-2, 2}) {
			p.fill(2, 0, z, 4, 2, z, stone);
		}
		for (int x : new int[]{1, 5}) {
			p.fill(x, 0, -1, x, 2, 1, stone);
		}
		cap(p, 1, -2, 5, 2, 3, Blocks.DEEPSLATE_TILE_SLAB);
		Parts.door(p, 3, 0, 2, Blocks.SPRUCE_DOOR, SOUTH, false);
		for (int x : new int[]{1, 5}) {
			p.set(x, 1, 0, PANE);
		}
		// кабель от мачты к будке
		for (int x = -3; x <= 0; x++) {
			wire(p, x, 0, 0, Direction.DOWN);
		}
		lever(p, 3, 1, -1, SOUTH);
		p.set(2, 0, -1, Parts.barrel(SOUTH));
		p.set(2, 1, -1, StoryInit.DEAD_RADIO.defaultBlockState().setValue(PropBlock.FACING, SOUTH));
		chest(p, 4, 0, -1, Parts.barrel(SOUTH), "relay");
		p.set(2, 0, 1, Parts.stair(Blocks.SPRUCE_STAIRS, WEST));
		lamp(p, 3, 2, 0);
		// запасные ящики и занесённый снегом край
		p.set(6, 0, -1, Parts.barrel(Direction.UP));
		snow(p, 6, 1, -1, 2);
		for (int x = 1; x <= 6; x++) {
			snow(p, x, 0, -3, 3 + p.random.nextInt(4));
		}
		path(p, 3, 3, 5);
		post(p, 1, 4);
		Parts.steps(p, ground, 3, 0, 6, SOUTH, 0, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS);
	}

	private static void wire(Plan p, int x, int y, int z, Direction wall) {
		p.set(x, y, z, StoryInit.CABLE.defaultBlockState().setValue(ru.slaviki.horror.story.CableBlock.WALL, wall));
	}

	// ---------- почта ----------

	/**
	 * Почта Деда Мороза: изба 7x7 под крутой снежной крышей, фронтоном к дороге. Гирлянды горят, в чердачном окне свет, из трубы дым:
	 * самое тёплое место в лесу. Внутри конторка, бочки с письмами, печь; снаружи ящик и сани с мешком.
	 */
	public static void post(Plan p, Plan.Ground ground) {
		yard(p, -6, -5, 6, 7);
		cabin(p, -3, -3, 3, 3, Blocks.SPRUCE_PLANKS);
		for (int k = 4; k >= 0; k--) {
			int y = 7 - k;
			for (int z = -4; z <= 4; z++) {
				boolean trim = Math.abs(z) == 4;
				for (int x : k == 0 ? new int[]{0} : new int[]{-k, k}) {
					p.set(x, y, z, !trim ? PLANKS : k == 0 ? Parts.slab(Blocks.DARK_OAK_SLAB, false) : Parts.stair(Blocks.DARK_OAK_STAIRS, x < 0 ? EAST : WEST));
					snow(p, x, y + 1, z, k == 0 ? 3 : 5 + p.random.nextInt(2));
				}
			}
			// фронтоны
			for (int x = -k + 1; x < k && y > 3; x++) {
				p.set(x, y, -3, PLANKS);
				p.set(x, y, 3, PLANKS);
			}
		}
		p.set(0, 4, 3, PANE);
		p.set(0, 4, 2, Blocks.LANTERN);
		Parts.door(p, 0, 0, 3, Blocks.SPRUCE_DOOR, SOUTH, false);
		for (Direction side : new Direction[]{WEST, EAST}) {
			p.set(side.getStepX() * 3, 1, 0, PANE);
			Parts.shutter(p, side.getStepX() * 4, 1, 0, side, Wood.DARK_OAK, true);
			p.set(side.getStepX() * 2, 1, 3, PANE);
			Parts.shutter(p, side.getStepX() * 2, 1, 4, SOUTH, Wood.DARK_OAK, true);
		}
		BlockState lights = StoryInit.GARLAND.defaultBlockState().setValue(ru.slaviki.horror.story.yule.GarlandBlock.LIT, true);
		for (int i = -3; i <= 3; i++) {
			p.set(-4, 2, i, lights.setValue(ru.slaviki.horror.story.yule.GarlandBlock.FACING, WEST));
			p.set(4, 2, i, lights.setValue(ru.slaviki.horror.story.yule.GarlandBlock.FACING, EAST));
			p.set(i, 2, 4, lights.setValue(ru.slaviki.horror.story.yule.GarlandBlock.FACING, SOUTH));
		}
		// конторка, за ней полки с письмами
		for (int x = -2; x <= 0; x++) {
			p.set(x, 0, -1, StoryInit.DESK.defaultBlockState().setValue(PropBlock.FACING, SOUTH));
		}
		p.set(-2, 1, -1, StoryInit.FILES.defaultBlockState().setValue(PropBlock.FACING, SOUTH));
		p.fill(-2, 0, -2, -1, 1, -2, Parts.barrel(SOUTH));
		p.set(-2, 2, -2, Parts.barrel(SOUTH));
		chest(p, 0, 0, -2, Parts.barrel(Direction.UP), "post");
		Parts.rug(p, -1, 0, 1, 1, 0, Blocks.RED_CARPET);
		p.set(-1, 1, -1, ru.slaviki.horror.home.MugsBlock.of(3, 0));
		p.set(0, 1, -1, StoryInit.DESK_LAMP.defaultBlockState().setValue(ru.slaviki.horror.story.DeskLampBlock.FACING, SOUTH).setValue(ru.slaviki.horror.story.CageLampBlock.LIT, true));
		p.set(-2, 0, 1, Parts.stair(Blocks.SPRUCE_STAIRS, WEST));
		p.set(2, 0, 1, Blocks.BOOKSHELF);
		p.set(2, 1, 1, Blocks.POTTED_SPRUCE_SAPLING);
		// вместо одного фонаря посередине: топится печь, на конторке лампа, горят нитки над полками и над окнами
		for (int i = -2; i <= 2; i++) {
			if (i > -2 && i < 2) {
				Parts.lights(p, i, 2, -2, SOUTH);
			}
			Parts.lights(p, i, 2, 2, NORTH);
		}
		p.set(2, 0, 2, Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.Z));     // дрова в углу
		// печь и труба, над трубой дым
		p.set(2, 0, -2, Parts.furnace(SOUTH).setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.LIT, true));
		p.fill(2, 1, -2, 2, 2, -2, Blocks.BRICK_WALL.defaultBlockState());
		p.fill(2, 3, -2, 2, 7, -2, Blocks.BRICKS.defaultBlockState());
		p.set(2, 8, -2, Blocks.CAMPFIRE);
		// поленница под свесом
		for (int z = -3; z <= -2; z++) {
			p.fill(-4, 0, z, -4, 1, z, Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.X));
		}
		// почтовый ящик на столбике
		p.set(2, 0, 6, FENCE);
		p.set(2, 1, 6, Parts.barrel(SOUTH));
		p.mark("mailbox", 2, 1, 6);
		snow(p, 2, 2, 6, 2);
		post(p, -2, 6);
		// сани с мешком
		p.set(-6, 0, 5, Parts.stair(Blocks.DARK_OAK_STAIRS, WEST));
		p.set(-5, 0, 5, Parts.slab(Blocks.DARK_OAK_SLAB, true));
		p.set(-4, 0, 5, Parts.slab(Blocks.DARK_OAK_SLAB, true));
		p.set(-5, 1, 5, Blocks.RED_WOOL);
		p.set(-4, 1, 5, Blocks.GREEN_WOOL);
		p.set(-5, 2, 5, Blocks.RED_CARPET);
		path(p, 0, 4, 7);
		Parts.steps(p, ground, 0, 0, 8, SOUTH, 0, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS);
	}
}
