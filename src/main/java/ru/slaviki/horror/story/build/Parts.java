package ru.slaviki.horror.story.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.loot.LootTable;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.story.DeviceBlock;
import ru.slaviki.horror.story.StoryInit;

/** Готовые куски построек: косая опора, лестница, мебель, крыша */
public final class Parts {
	public static final BlockState AIR = Blocks.AIR.defaultBlockState();

	private Parts() {
	}

	public static ResourceKey<LootTable> loot(String name) {
		return ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath(StoryInit.ID, "chests/" + name));
	}

	public static BlockState log(Block block, Direction.Axis axis) {
		return block.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
	}

	public static BlockState stair(Block block, Direction up) {
		return block.defaultBlockState().setValue(StairBlock.FACING, up);
	}

	/** Перевёрнутая ступень: кронштейн под свесом; up - к стене */
	public static BlockState bracket(Block block, Direction wall) {
		return stair(block, wall).setValue(StairBlock.HALF, Half.TOP);
	}

	public static BlockState slab(Block block, boolean top) {
		return block.defaultBlockState().setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM);
	}

	public static BlockState facing(Block block, Direction dir) {
		BlockState state = block.defaultBlockState();
		return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.setValue(BlockStateProperties.HORIZONTAL_FACING, dir)
				: state.hasProperty(BlockStateProperties.FACING) ? state.setValue(BlockStateProperties.FACING, dir) : state;
	}

	public static BlockState barrel(Direction dir) {
		return Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, dir);
	}

	public static BlockState device(Block block, Direction dir) {
		return block.defaultBlockState().setValue(DeviceBlock.FACING, dir);
	}

	public static BlockState furnace(Direction dir) {
		return Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
	}

	public static BlockState bell(BellAttachType type, Direction dir) {
		return Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, type).setValue(BellBlock.FACING, dir);
	}

	/** Приставная лестница; out - от стены */
	public static void ladder(Plan p, int x, int y1, int y2, int z, Direction out) {
		p.fill(x, y1, z, x, y2, z, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, out));
	}

	/** Нитка гирлянды лицом наружу. Пока генератор молчит, она не горит */
	public static void garland(Plan p, int x, int y, int z, Direction out) {
		if (p.empty(x, y, z)) {
			p.set(x, y, z, StoryInit.GARLAND.defaultBlockState().setValue(ru.slaviki.horror.story.yule.GarlandBlock.FACING, out));
		}
	}

	/** Нитка, которая уже горит: свет небольшой, у самой стены */
	public static void lights(Plan p, int x, int y, int z, Direction out) {
		if (p.empty(x, y, z)) {
			p.set(x, y, z, StoryInit.GARLAND.defaultBlockState().setValue(ru.slaviki.horror.story.yule.GarlandBlock.FACING, out)
					.setValue(ru.slaviki.horror.story.yule.GarlandBlock.LIT, true));
		}
	}

	/** Половик: ложится только в пустые клетки, мебель обходит. Цвета идут полосами вдоль x */
	public static void rug(Plan p, int x1, int z1, int x2, int z2, int y, Block... stripes) {
		for (int x = x1; x <= x2; x++) {
			for (int z = z1; z <= z2; z++) {
				p.add(x, y, z, stripes[(x - x1) % stripes.length].defaultBlockState());
			}
		}
	}

	public static void tree(Plan p, int x, int y, int z) {
		p.set(x, y, z, StoryInit.TREE.defaultBlockState());
		p.set(x, y + 1, z, StoryInit.TREE.defaultBlockState().setValue(ru.slaviki.horror.story.yule.TreeBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
	}

	public static void hatch(Plan p, int x, int y, int z, Direction out, Wood wood) {
		p.set(x, y, z, HomeInit.HATCHES.get(wood).defaultBlockState().setValue(TrapDoorBlock.FACING, out).setValue(HatchBlock.HALF, Half.TOP));
		p.mark("hatch", x, y, z);
	}

	public static void door(Plan p, int x, int y, int z, Block block, Direction facing, boolean open) {
		BlockState state = block.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.OPEN, open).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
		p.set(x, y, z, state);
		p.set(x, y + 1, z, state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	/** head - где изголовье, dir - от ног к голове */
	public static void bed(Plan p, int x, int y, int z, Direction dir, Block bed) {
		BlockState state = bed.defaultBlockState().setValue(BedBlock.FACING, dir);
		p.set(x, y, z, state.setValue(BedBlock.PART, BedPart.HEAD));
		p.set(x - dir.getStepX(), y, z - dir.getStepZ(), state.setValue(BedBlock.PART, BedPart.FOOT));
		p.mark("bed", x, y, z);
	}

	/**
	 * Шкаф 2x1x2 на клетке (x, y, z), фасадом на dir, вторая колонка - где свободно. Решается последним: если всё вокруг занято,
	 * вместо него бочка с книжной полкой.
	 */
	public static void wardrobe(Plan p, int x, int y, int z, Direction dir, Wood wood) {
		p.later(() -> {
			Direction right = dir.getClockWise();
			WardrobeBlock block = (WardrobeBlock) HomeInit.WARDROBES.get(wood);
			for (int shift = 0; shift < 2; shift++) {
				// управляющий блок: левый
				BlockPos base = new BlockPos(x, y, z).relative(right, -shift);
				if (!room(p, base, dir)) {
					continue;
				}
				for (int i = 0; i < 2; i++) {
					for (int j = 0; j < 2; j++) {
						BlockPos at = WardrobeBlock.part(base, dir, i, j);
						p.set(at.getX(), at.getY(), at.getZ(), block.partState(dir, i, j));
					}
				}
				p.mark("wardrobe", x + dir.getStepX(), y, z + dir.getStepZ());
				return;
			}
			p.set(x, y, z, Blocks.BARREL);
			p.add(x, y + 1, z, Blocks.BOOKSHELF.defaultBlockState());
			p.mark("wardrobe", x, y, z);
		});
	}

	/** Свободны все четыре клетки, под ними пол, перед дверцами проход */
	private static boolean room(Plan p, BlockPos base, Direction dir) {
		for (int i = 0; i < 2; i++) {
			for (int front = 0; front < 2; front++) {
				BlockPos at = WardrobeBlock.part(base, dir, i, 0).relative(dir, front);
				if (p.empty(at.getX(), at.getY() - 1, at.getZ()) || !p.empty(at.getX(), at.getY(), at.getZ())
						|| !p.empty(at.getX(), at.getY() + 1, at.getZ())) {
					return false;
				}
			}
		}
		return true;
	}

	/** Окно за спиной ставни: out - наружу */
	public static void shutter(Plan p, int x, int y, int z, Direction out, Wood wood, boolean open) {
		p.set(x, y, z, HomeInit.SHUTTERS.get(wood).defaultBlockState().setValue(ShutterBlock.FACING, out).setValue(ShutterBlock.OPEN, open));
	}

	/** Косая опора: блоки каждого уровня касаются соседних гранями */
	public static void strut(Plan p, int x1, int y1, int z1, int x2, int y2, int z2, BlockState state) {
		int px = x1;
		int pz = z1;
		for (int y = y1; y <= y2; y++) {
			double t = y2 == y1 ? 1 : (y - y1) / (double) (y2 - y1);
			int x = (int) Math.round(x1 + (x2 - x1) * t);
			int z = (int) Math.round(z1 + (z2 - z1) * t);
			if (x != px || z != pz) {
				p.set(px, y, pz, state);
				p.set(x, y, pz, state);
			}
			p.set(x, y, z, state);
			px = x;
			pz = z;
		}
	}

	/** Кольцо шириной в блок */
	public static void ring(Plan p, int r, int y, BlockState alongX, BlockState alongZ) {
		for (int i = -r; i <= r; i++) {
			p.set(i, y, -r, alongX);
			p.set(i, y, r, alongX);
			if (Math.abs(i) < r) {
				p.set(-r, y, i, alongZ);
				p.set(r, y, i, alongZ);
			}
		}
	}

	/** Один ярус четырёхскатной крыши: ступени по кругу, угол сводит Plan.join */
	public static void eave(Plan p, int cx, int cz, int rx, int rz, int y, Block stairs) {
		for (int x = -rx; x <= rx; x++) {
			p.set(cx + x, y, cz - rz, stair(stairs, Direction.SOUTH));
			p.set(cx + x, y, cz + rz, stair(stairs, Direction.NORTH));
		}
		for (int z = -rz + 1; z < rz; z++) {
			p.set(cx - rx, y, cz + z, stair(stairs, Direction.EAST));
			p.set(cx + rx, y, cz + z, stair(stairs, Direction.WEST));
		}
	}

	/**
	 * Ступени от входа вниз до земли. (x, z) - первая клетка снаружи порога, dir - наружу, порог на высоте y.
	 * Работает вровень с землёй, на спуске и на подъёме: в холм врезается лестница вверх.
	 */
	public static void steps(Plan p, Plan.Ground ground, int x, int y, int z, Direction dir, int half, Block stairs, Block under) {
		Direction side = dir.getClockWise();
		if (ground.at(x, z) > y + 1) {
			climb(p, ground, x, y, z, dir, half, stairs, under);
			return;
		}
		for (int i = 0; i < 24; i++) {
			int sx = x + dir.getStepX() * i;
			int sz = z + dir.getStepZ() * i;
			int step = y - 1 - i;
			boolean landed = ground.at(sx, sz) > step;
			for (int w = -half; w <= half; w++) {
				int wx = sx + side.getStepX() * w;
				int wz = sz + side.getStepZ() * w;
				for (int up = 1; up <= 3; up++) {
					p.set(wx, (landed ? y - 1 : step) + up, wz, AIR);
				}
				if (!landed) {
					p.set(wx, step, wz, stair(stairs, dir.getOpposite()));
					p.drop(wx, step - 1, wz, under.defaultBlockState());
				}
			}
			if (landed) {
				p.mark("start", sx, Math.max(y - i, ground.at(sx, sz)), sz);
				return;
			}
		}
		// обрыв глубже любой лестницы: от последней ступени вниз идут скобы
		int ex = x + dir.getStepX() * 24;
		int ez = z + dir.getStepZ() * 24;
		int bottom = Math.min(ground.at(ex, ez), y - 25);
		p.fill(ex - dir.getStepX(), bottom, ez - dir.getStepZ(), ex - dir.getStepX(), y - 25, ez - dir.getStepZ(), under.defaultBlockState());
		ladder(p, ex, bottom, y - 24, ez, dir);
		p.mark("start", ex, bottom, ez);
	}

	/** Поворот, при котором вход (без поворота он смотрит в door) выходит на самую ровную сторону */
	public static Rotation door(java.util.function.IntBinaryOperator height, BlockPos base, Direction door, int far, RandomSource random) {
		Rotation best = Rotation.NONE;
		double score = Double.MAX_VALUE;
		for (Rotation turn : Rotation.getShuffled(random)) {
			Direction side = turn.rotate(door);
			double now = 0;
			for (int step = 6; step <= far; step += 4) {
				int rise = height.applyAsInt(base.getX() + side.getStepX() * step, base.getZ() + side.getStepZ() * step) - base.getY();
				now = Math.max(now, rise > 0 ? rise * 2 : -rise);
			}
			if (now < score - 1) {
				score = now;
				best = turn;
			}
		}
		return best;
	}

	private static void climb(Plan p, Plan.Ground ground, int x, int y, int z, Direction dir, int half, Block stairs, Block under) {
		Direction side = dir.getClockWise();
		for (int i = 0; i < 24; i++) {
			int sx = x + dir.getStepX() * i;
			int sz = z + dir.getStepZ() * i;
			boolean out = ground.at(sx, sz) <= y + i;
			for (int w = -half; w <= half; w++) {
				int wx = sx + side.getStepX() * w;
				int wz = sz + side.getStepZ() * w;
				for (int up = 0; up <= 4; up++) {
					p.set(wx, y + i + up, wz, up == 0 && !out && i > 0 ? stair(stairs, dir) : AIR);
				}
				if (!out && i > 0) {
					p.drop(wx, y + i - 1, wz, under.defaultBlockState());
				}
			}
			if (out) {
				p.mark("start", sx, y + i, sz);
				return;
			}
		}
	}

	/** Генератор на своей земле рядом с вышкой, под навесом, и бочка с углём */
	public static void generator(Plan p, Plan.Ground ground, int x, int z, Direction dir, Block fence, Block slab, Block plinth) {
		int y = ground.at(x, z);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				p.set(x + dx, y, z + dz, AIR);
				p.set(x + dx, y + 1, z + dz, AIR);
				p.drop(x + dx, y - 1, z + dz, plinth.defaultBlockState());
				p.set(x + dx, y + 2, z + dz, slab(slab, false));
			}
		}
		Direction side = dir.getClockWise();
		for (int s = -1; s <= 1; s += 2) {
			int px = x + side.getStepX() * s - dir.getStepX();
			int pz = z + side.getStepZ() * s - dir.getStepZ();
			p.fill(px, y, pz, px, y + 1, pz, fence.defaultBlockState());
			px += dir.getStepX() * 2;
			pz += dir.getStepZ() * 2;
			p.fill(px, y, pz, px, y + 1, pz, fence.defaultBlockState());
		}
		p.set(x, y, z, device(StoryInit.GENERATOR, dir));
		p.mark("generator", x, y, z);
		p.chest(x + side.getStepX(), y, z + side.getStepZ(), barrel(dir), loot("fuel"));
		p.glade(x - 2, z - 2, x + 2, z + 2, y + 12);
	}
}
