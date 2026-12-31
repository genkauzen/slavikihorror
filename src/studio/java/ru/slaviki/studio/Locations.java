package ru.slaviki.studio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Съёмочные площадки. Стоят далеко друг от друга и от точки появления, строятся кодом и всегда одинаково.
 * Координаты в сценах считаются от центра площадки: x влево, y от пола, z вперёд.
 */
final class Locations {
	@FunctionalInterface
	private interface Builder {
		void build(Site site);
	}

	private record Entry(BlockPos origin, Builder builder) { }

	private static final Map<String, Entry> ALL = new LinkedHashMap<>();
	private static final Set<String> BUILT = new HashSet<>();

	static {
		ALL.put("studio", new Entry(new BlockPos(2000, -60, 0), Locations::studio));
		ALL.put("forest", new Entry(new BlockPos(3000, -60, 0), Locations::forest));
		ALL.put("corridor", new Entry(new BlockPos(4000, -60, 0), Locations::corridor));
	}

	private Locations() { }

	static BlockPos origin(String name) {
		Entry entry = ALL.get(name);
		if (entry == null) {
			throw new IllegalArgumentException("Нет локации " + name + ", есть: " + ALL.keySet());
		}
		return entry.origin;
	}

	/** Строит площадку, если в этом запуске её ещё не строили */
	static void build(ServerLevel level, String name, boolean again) {
		if (BUILT.add(name) || again) {
			Entry entry = ALL.get(name);
			entry.builder.build(new Site(level, entry.origin, RandomSource.create(name.hashCode())));
		}
	}

	/** Площадка с координатами от своего центра */
	private record Site(ServerLevel level, BlockPos origin, RandomSource random) {
		void set(int x, int y, int z, BlockState state) {
			level.setBlock(origin.offset(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}

		void set(int x, int y, int z, Block block) {
			set(x, y, z, block.defaultBlockState());
		}

		BlockState get(int x, int y, int z) {
			return level.getBlockState(origin.offset(x, y, z));
		}

		void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
			for (int x = x0; x <= x1; x++) {
				for (int y = y0; y <= y1; y++) {
					for (int z = z0; z <= z1; z++) {
						if (get(x, y, z).getBlock() != block) {
							set(x, y, z, block);
						}
					}
				}
			}
		}

		void light(int x, int y, int z, int power) {
			set(x, y, z, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, power));
		}

		Block pick(Block... blocks) {
			return blocks[random.nextInt(blocks.length)];
		}

		void feature(ResourceKey<ConfiguredFeature<?, ?>> key, int x, int y, int z) {
			level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(key)
					.place(level, level.getChunkSource().getGenerator(), random, origin.offset(x, y, z));
		}
	}

	// ---------- студия: ровный пол, стены растворяются в тумане ----------

	private static void studio(Site s) {
		s.fill(-40, 0, -40, 40, 12, 40, Blocks.AIR);
		s.fill(-40, -1, -40, 40, -1, 40, Blocks.GRAY_CONCRETE);
	}

	// ---------- лес: тропа к поляне, сухие деревья, старые могилы ----------

	private static int ground(int x, int z) {
		double wave = Math.sin(x * .19 + 1.1) * Math.cos(z * .16) + .6 * Math.sin(x * .41 - z * .33);
		double away = Mth.clamp((Math.abs(x - bend(z)) - 3) / 9.0, 0, 1);         // тропа и поляна ровные
		double clearing = Mth.clamp((Math.hypot(x, z) - 6) / 6.0, 0, 1);
		return (int) Math.round(Math.max(0, (wave + 1.1) * 1.3 * away * clearing + away * clearing * Math.hypot(x, z) * .035));
	}

	private static double bend(int z) {
		return Math.sin(z * .13) * 2.2 * Mth.clamp((Math.abs(z) - 5) / 12.0, 0, 1);
	}

	private static void forest(Site s) {
		int r = 46;
		s.fill(-r, 0, -r, r, 34, r, Blocks.AIR);
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				int h = ground(x, z);
				for (int y = -1; y < h - 1; y++) {
					s.set(x, y, z, Blocks.DIRT);
				}
				boolean trail = Math.abs(x - bend(z)) < 1.6 + s.random.nextFloat() * .9;
				float n = s.random.nextFloat();
				Block top = trail ? s.pick(Blocks.DIRT_PATH, Blocks.COARSE_DIRT, Blocks.DIRT_PATH, Blocks.ROOTED_DIRT)
						: n < .42 ? Blocks.PODZOL : n < .56 ? Blocks.COARSE_DIRT : n < .64 ? Blocks.MOSS_BLOCK : Blocks.GRASS_BLOCK;
				s.set(x, h - 1, z, top);
				if (!trail) {
					float p = s.random.nextFloat();
					if (p < .10) {
						s.set(x, h, z, Blocks.SHORT_GRASS);
					} else if (p < .16) {
						s.set(x, h, z, Blocks.FERN);
					} else if (p < .19) {
						s.set(x, h, z, Blocks.DEAD_BUSH);
					} else if (p < .20) {
						s.set(x, h, z, Blocks.BROWN_MUSHROOM);
					}
				}
			}
		}
		// дальше от поляны живой лес, ближе - сухостой
		for (int i = 0; i < 420; i++) {
			int x = s.random.nextInt(2 * r - 8) - r + 4;
			int z = s.random.nextInt(2 * r - 8) - r + 4;
			double d = Math.hypot(x, z);
			if (Math.abs(x - bend(z)) < 4.2 || d < 9) {
				continue;
			}
			int h = ground(x, z);
			if (crowded(s, x, h, z, d < 20 ? 3 : 2)) {
				continue;
			}
			s.set(x, h, z, Blocks.AIR);
			if (d < 20 || s.random.nextFloat() < .35) {
				deadTree(s, x, h, z);
			} else {
				s.feature(s.random.nextFloat() < .7 ? TreeFeatures.SPRUCE : TreeFeatures.FANCY_OAK, x, h, z);
			}
		}
		// могилы у поляны
		int[][] graves = {{-5, 4}, {-6, 7}, {5, 5}, {6, 8}, {-4, 9}};
		for (int[] g : graves) {
			int h = ground(g[0], g[1]);
			s.set(g[0], h, g[1], s.pick(Blocks.MOSSY_COBBLESTONE_WALL, Blocks.COBBLESTONE_WALL, Blocks.STONE_BRICK_WALL));
			for (int k = 1; k <= 2; k++) {
				int hh = ground(g[0], g[1] - k);
				s.set(g[0], hh - 1, g[1] - k, Blocks.COARSE_DIRT);
				s.set(g[0], hh, g[1] - k, Blocks.AIR);
			}
		}
		// покосившийся столб с фонарём и остатки забора вдоль тропы
		for (int z = -18; z <= -6; z += 3) {
			int x = (int) Math.round(bend(z)) + 4;
			int h = ground(x, z);
			s.set(x, h, z, Blocks.DARK_OAK_FENCE);
			if (s.random.nextBoolean()) {
				s.set(x, h + 1, z, Blocks.DARK_OAK_FENCE);
			}
		}
		int h = ground(-4, -3);
		BlockState fence = Blocks.DARK_OAK_FENCE.defaultBlockState();
		for (int y = 0; y < 4; y++) {
			s.set(-4, h + y, -3, fence.setValue(FenceBlock.EAST, y == 3));
		}
		s.set(-3, h + 3, -3, fence.setValue(FenceBlock.WEST, true));
		s.set(-3, h + 2, -3, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
	}

	private static boolean crowded(Site s, int x, int h, int z, int gap) {
		for (int dx = -gap; dx <= gap; dx++) {
			for (int dz = -gap; dz <= gap; dz++) {
				for (int dy = 1; dy <= 3; dy++) {
					if (s.get(x + dx, h + dy, z + dz).getBlock() instanceof RotatedPillarBlock) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Голый ствол с кривыми ветками */
	private static void deadTree(Site s, int x, int y, int z) {
		boolean dark = s.random.nextFloat() < .7;
		BlockState log = (dark ? Blocks.DARK_OAK_LOG : Blocks.SPRUCE_LOG).defaultBlockState();
		BlockState twig = (dark ? Blocks.DARK_OAK_FENCE : Blocks.SPRUCE_FENCE).defaultBlockState();
		int height = 7 + s.random.nextInt(9);
		for (int i = -1; i < height; i++) {
			s.set(x, y + i, z, log);
		}
		s.set(x, y + height, z, twig);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (s.random.nextFloat() < .5 && s.get(x + side.getStepX(), y, z + side.getStepZ()).canBeReplaced()) {
				s.set(x + side.getStepX(), y, z + side.getStepZ(), log);              // корни
			}
		}
		int branches = 2 + s.random.nextInt(4);
		for (int b = 0; b < branches; b++) {
			Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(s.random);
			int by = y + 3 + s.random.nextInt(height - 3);
			int len = 1 + s.random.nextInt(3);
			int bx = x;
			int bz = z;
			for (int i = 0; i < len; i++) {
				bx += side.getStepX();
				bz += side.getStepZ();
				s.set(bx, by, bz, log.setValue(RotatedPillarBlock.AXIS, side.getAxis()));
				if (s.random.nextFloat() < .4) {
					by++;
				}
			}
			s.set(bx, by + 1, bz, twig);
			if (s.random.nextBoolean()) {
				s.set(bx, by + 2, bz, twig);
			}
		}
	}

	// ---------- коридор старого дома: z от -3 до 32, потолок 5 ----------

	private static void corridor(Site s) {
		int len = 32;
		s.fill(-12, -1, -8, 12, 9, len + 6, Blocks.AIR);
		// глухая коробка, чтобы не пробивался дневной свет
		s.fill(-5, -3, -5, 5, 7, len + 3, Blocks.BLACK_CONCRETE);
		s.fill(-2, 0, -3, 2, 4, len, Blocks.AIR);
		for (int z = -4; z <= len + 1; z++) {
			boolean pillar = Math.floorMod(z, 4) == 0;
			for (int x = -2; x <= 2; x++) {
				s.set(x, -1, z, x == 0 ? Blocks.DARK_OAK_PLANKS : s.pick(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS));
				s.set(x, 5, z, pillar ? Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X)
						: Blocks.DARK_OAK_PLANKS.defaultBlockState());
			}
			if (z >= -3 && z <= len) {
				float worn = s.random.nextFloat();
				if (worn > .10) {
					s.set(0, 0, z, Blocks.RED_CARPET);
				}
			}
			for (int side = -1; side <= 1; side += 2) {
				for (int y = 0; y < 5; y++) {
					BlockState wall;
					if (pillar) {
						wall = Blocks.DARK_OAK_LOG.defaultBlockState();
					} else if (y == 0) {
						wall = Blocks.DARK_OAK_PLANKS.defaultBlockState();
					} else if (y == 1) {
						wall = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
					} else {
						wall = s.pick(Blocks.BROWN_TERRACOTTA, Blocks.BROWN_TERRACOTTA, Blocks.BROWN_TERRACOTTA, Blocks.GRAY_TERRACOTTA, Blocks.PACKED_MUD).defaultBlockState();
						if (s.random.nextFloat() < .05) {
							wall = Blocks.BLACK_CONCRETE.defaultBlockState();                    // обвалившаяся штукатурка
						}
					}
					s.set(side * 3, y, z, wall);
				}
			}
			for (int y = 0; y < 5; y++) {
				if (z == -4 || z == len + 1) {
					for (int x = -2; x <= 2; x++) {
						s.set(x, y, z, y < 2 ? Blocks.DARK_OAK_PLANKS : Blocks.BROWN_TERRACOTTA);
					}
				}
			}
		}
		// двери по бокам, одна приоткрыта в темноту
		for (int z = 2; z < len - 2; z += 8) {
			door(s, -3, z, Direction.EAST, z == 10);
			door(s, 3, z + 4, Direction.WEST, false);
		}
		// дверной проём в конце
		door(s, 0, len + 1, Direction.NORTH, false);
		// лампы: горят не все
		for (int z = 4; z < len; z += 8) {
			boolean lit = z == 4 || z == 20;
			s.set(0, 4, z, Blocks.CHAIN);
			s.set(0, 3, z, lit ? Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true) : Blocks.CHAIN.defaultBlockState());
		}
		// мебель и свечи
		int[][] tables = {{-2, 7}, {2, 14}, {-2, 23}};
		for (int[] t : tables) {
			s.set(t[0], 0, t[1], Blocks.BARREL);
			s.set(t[0], 1, t[1], Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 2).setValue(CandleBlock.LIT, t[1] == 23));
		}
		// паутина под потолком и по углам
		for (int i = 0; i < 11; i++) {
			int x = s.random.nextBoolean() ? -2 : 2;
			int y = s.random.nextFloat() < .8 ? 4 : 0;
			int z = s.random.nextInt(len + 2) - 2;
			if (s.get(x, y, z).isAir()) {
				s.set(x, y, z, Blocks.COBWEB);
			}
		}
		// оторванная доска на полу
		s.set(1, 0, 11, Blocks.DARK_OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.BOTTOM));
		s.set(-1, 0, 17, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.BOTTOM));
	}

	private static void door(Site s, int x, int z, Direction facing, boolean open) {
		BlockState state = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.OPEN, open);
		s.set(x, 0, z, state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		s.set(x, 1, z, state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}
}
