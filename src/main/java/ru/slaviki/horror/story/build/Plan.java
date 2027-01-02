package ru.slaviki.horror.story.build;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootTable;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.story.CableBlock;

/** Чертёж в своих координатах: y = 0 - первый свободный блок над землёй. Один и тот же ложится в мир, в тест и в картинку. */
public final class Plan {
	/** Глубже опоры не тянем: там уже пропасть */
	private static final int DEEP = 48;

	/** Высота земли: сколько блоков от y = 0 до первого свободного в этой колонке */
	public interface Ground {
		int at(int x, int z);
	}

	public final Long2ObjectMap<BlockState> blocks = new Long2ObjectLinkedOpenHashMap<>();
	/** Низ опоры: отсюда блок повторяется вниз до настоящей земли */
	public final Long2ObjectMap<BlockState> drops = new Long2ObjectLinkedOpenHashMap<>();
	public final Long2ObjectMap<ResourceKey<LootTable>> chests = new Long2ObjectLinkedOpenHashMap<>();
	/** Канатный спуск: верхняя половина верхней опоры и верхняя половина нижней */
	public final Map<BlockPos, BlockPos> links = new LinkedHashMap<>();
	/** Важные места: "bed", "hatch", "terminal", "start" */
	public final Map<String, BlockPos> marks = new LinkedHashMap<>();
	/** Выемки: всё внутри станет воздухом до того, как лягут блоки (врезать замок в холм) */
	private final java.util.List<BoundingBox> cuts = new java.util.ArrayList<>();
	/** Столбы пространства, из которых надо убрать деревья: иначе крона осталась бы висеть над крышей */
	private final java.util.List<BoundingBox> glades = new java.util.ArrayList<>();
	/** Решается, когда всё остальное уже расставлено (влезет ли большая мебель) */
	private final java.util.List<Runnable> last = new java.util.ArrayList<>();
	public final RandomSource random;

	public Plan(RandomSource random) {
		this.random = random;
	}

	public BlockState get(int x, int y, int z) {
		return blocks.get(BlockPos.asLong(x, y, z));
	}

	public boolean empty(int x, int y, int z) {
		BlockState state = get(x, y, z);
		return state == null || state.isAir();
	}

	public void later(Runnable run) {
		last.add(run);
	}

	public void set(int x, int y, int z, BlockState state) {
		blocks.put(BlockPos.asLong(x, y, z), state);
	}

	public void set(int x, int y, int z, Block block) {
		set(x, y, z, block.defaultBlockState());
	}

	/** Только если здесь ещё ничего нет */
	public void add(int x, int y, int z, BlockState state) {
		if (empty(x, y, z)) {
			set(x, y, z, state);
		}
	}

	public void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState state) {
		for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
			for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
				for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
					set(x, y, z, state);
				}
			}
		}
	}

	public void fill(int x1, int y1, int z1, int x2, int y2, int z2, Mix mix) {
		for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
			for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
				for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
					set(x, y, z, mix.pick(random));
				}
			}
		}
	}

	public void air(int x1, int y1, int z1, int x2, int y2, int z2) {
		fill(x1, y1, z1, x2, y2, z2, Blocks.AIR.defaultBlockState());
	}

	/** Блок и всё под ним до земли */
	public void drop(int x, int y, int z, BlockState state) {
		set(x, y, z, state);
		drops.put(BlockPos.asLong(x, y, z), state);
	}

	public void chest(int x, int y, int z, BlockState state, ResourceKey<LootTable> loot) {
		set(x, y, z, state);
		chests.put(BlockPos.asLong(x, y, z), loot);
	}

	/** Вырубить деревья над этим местом, до height блоков вверх */
	public void glade(int x1, int z1, int x2, int z2, int height) {
		glades.add(new BoundingBox(x1, -DEEP, z1, x2, height, z2));
	}

	public void cut(int x1, int y1, int z1, int x2, int y2, int z2) {
		cuts.add(new BoundingBox(x1, y1, z1, x2, y2, z2));
	}

	public void mark(String name, int x, int y, int z) {
		marks.put(name, new BlockPos(x, y, z));
	}

	/** Смесь блоков с весами: старая кладка не бывает одинаковой */
	public static final class Mix {
		private final BlockState[] states;
		private final int[] weights;
		private int total;

		private Mix(Object[] pairs) {
			states = new BlockState[pairs.length / 2];
			weights = new int[pairs.length / 2];
			for (int i = 0; i < states.length; i++) {
				states[i] = pairs[i * 2] instanceof BlockState state ? state : ((Block) pairs[i * 2]).defaultBlockState();
				weights[i] = (Integer) pairs[i * 2 + 1];
				total += weights[i];
			}
		}

		public static Mix of(Object... pairs) {
			return new Mix(pairs);
		}

		public BlockState pick(RandomSource random) {
			int roll = random.nextInt(total);
			int i = 0;
			while (roll >= weights[i]) {
				roll -= weights[i++];
			}
			return states[i];
		}
	}

	public Plan turn(Rotation rotation) {
		if (rotation == Rotation.NONE) {
			return this;
		}
		if (!last.isEmpty()) {
			throw new IllegalStateException("сначала join, потом turn");
		}
		Plan out = new Plan(random);
		blocks.forEach((at, state) -> out.blocks.put(turn(at, rotation), state.rotate(rotation)));
		drops.forEach((at, state) -> out.drops.put(turn(at, rotation), state.rotate(rotation)));
		chests.forEach((at, loot) -> out.chests.put(turn(at, rotation), loot));
		marks.forEach((name, pos) -> out.marks.put(name, pos.rotate(rotation)));
		links.forEach((from, to) -> out.links.put(from.rotate(rotation), to.rotate(rotation)));
		glades.forEach(box -> out.glades.add(turn(box, rotation)));
		cuts.forEach(box -> out.cuts.add(turn(box, rotation)));
		return out;
	}

	/** Вложить готовый чертёж со сдвигом. Метки общие: остаётся последняя */
	public void merge(Plan part, int dx, int dy, int dz) {
		part.blocks.forEach((at, state) -> blocks.put(BlockPos.offset(at, dx, dy, dz), state));
		part.drops.forEach((at, state) -> drops.put(BlockPos.offset(at, dx, dy, dz), state));
		part.chests.forEach((at, loot) -> chests.put(BlockPos.offset(at, dx, dy, dz), loot));
		part.marks.forEach((name, pos) -> marks.put(name, pos.offset(dx, dy, dz)));
		part.links.forEach((from, to) -> links.put(from.offset(dx, dy, dz), to.offset(dx, dy, dz)));
		part.glades.forEach(box -> glades.add(box.moved(dx, dy, dz)));
		part.cuts.forEach(box -> cuts.add(box.moved(dx, dy, dz)));
	}

	private static BoundingBox turn(BoundingBox box, Rotation rotation) {
		return BoundingBox.fromCorners(new BlockPos(box.minX(), box.minY(), box.minZ()).rotate(rotation), new BlockPos(box.maxX(), box.maxY(), box.maxZ()).rotate(rotation));
	}

	private static long turn(long at, Rotation rotation) {
		return BlockPos.of(at).rotate(rotation).asLong();
	}

	/** Свести заборы, стёкла, стены и углы ступеней. Звать последним. */
	public Plan join() {
		last.forEach(Runnable::run);
		last.clear();
		Map<Long, BlockState> fixed = new HashMap<>();
		blocks.forEach((at, state) -> {
			BlockPos pos = BlockPos.of(at);
			if (state.getBlock() instanceof StairBlock) {
				fixed.put(at, state.setValue(StairBlock.SHAPE, shape(state, pos)));
			} else if (state.getBlock() instanceof CrossCollisionBlock) {
				for (Direction dir : Direction.Plane.HORIZONTAL) {
					state = state.setValue(side(dir), links(state, pos, dir));
				}
				fixed.put(at, state);
			} else if (state.getBlock() instanceof CableBlock) {
				fixed.put(at, CableBlock.shape(state, pos, this::at));
			} else if (state.getBlock() instanceof ShutterBlock) {
				Direction facing = state.getValue(ShutterBlock.FACING);
				fixed.put(at, state.setValue(ShutterBlock.LEAF, ShutterBlock.Leaf.of(shutter(pos.relative(facing.getCounterClockWise()), facing),
						shutter(pos.relative(facing.getClockWise()), facing))));
			} else if (state.getBlock() instanceof WallBlock) {
				fixed.put(at, wall(state, pos));
			}
		});
		blocks.putAll(fixed);
		return this;
	}

	/** Есть ли к чему крепиться снизу этой клетки */
	public boolean ceiling(int x, int y, int z) {
		return at(new BlockPos(x, y, z)).isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.DOWN);
	}

	private boolean shutter(BlockPos pos, Direction facing) {
		BlockState state = at(pos);
		return state.getBlock() instanceof ShutterBlock && state.getValue(ShutterBlock.FACING) == facing;
	}

	private static BooleanProperty side(Direction dir) {
		return PipeBlock.PROPERTY_BY_DIRECTION.get(dir);
	}

	private BlockState at(BlockPos pos) {
		BlockState state = blocks.get(pos.asLong());
		return state == null ? Blocks.AIR.defaultBlockState() : state;
	}

	private boolean links(BlockState state, BlockPos pos, Direction dir) {
		BlockState other = at(pos.relative(dir));
		boolean sturdy = other.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, dir.getOpposite());
		if (state.getBlock() instanceof FenceBlock fence) {
			return fence.connectsTo(other, sturdy, dir.getOpposite());
		}
		return state.getBlock() instanceof IronBarsBlock bars && bars.attachsTo(other, sturdy);
	}

	private BlockState wall(BlockState state, BlockPos pos) {
		BlockState above = at(pos.above());
		boolean covered = above.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.DOWN) || above.getBlock() instanceof WallBlock;
		int mask = 0;
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			BlockState other = at(pos.relative(dir));
			boolean link = other.getBlock() instanceof WallBlock || other.getBlock() instanceof IronBarsBlock
					|| !Block.isExceptionForConnection(other) && other.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, dir.getOpposite());
			mask |= link ? 1 << dir.get2DDataValue() : 0;
			state = state.setValue(switch (dir) {
				case NORTH -> WallBlock.NORTH_WALL;
				case SOUTH -> WallBlock.SOUTH_WALL;
				case WEST -> WallBlock.WEST_WALL;
				default -> WallBlock.EAST_WALL;
			}, link ? covered && !(above.getBlock() instanceof WallBlock) ? WallSide.TALL : WallSide.LOW : WallSide.NONE);
		}
		boolean straight = mask == 5 || mask == 10;
		return state.setValue(WallBlock.UP, !straight || !above.isAir());
	}

	/** Правило ванили: StairBlock.getStairsShape */
	private StairsShape shape(BlockState state, BlockPos pos) {
		Direction facing = state.getValue(StairBlock.FACING);
		BlockState front = at(pos.relative(facing));
		if (StairBlock.isStairs(front) && state.getValue(StairBlock.HALF) == front.getValue(StairBlock.HALF)) {
			Direction other = front.getValue(StairBlock.FACING);
			if (other.getAxis() != facing.getAxis() && alone(state, pos, other.getOpposite())) {
				return other == facing.getCounterClockWise() ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT;
			}
		}
		BlockState back = at(pos.relative(facing.getOpposite()));
		if (StairBlock.isStairs(back) && state.getValue(StairBlock.HALF) == back.getValue(StairBlock.HALF)) {
			Direction other = back.getValue(StairBlock.FACING);
			if (other.getAxis() != facing.getAxis() && alone(state, pos, other)) {
				return other == facing.getCounterClockWise() ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
			}
		}
		return StairsShape.STRAIGHT;
	}

	private boolean alone(BlockState state, BlockPos pos, Direction dir) {
		BlockState other = at(pos.relative(dir));
		return !StairBlock.isStairs(other) || other.getValue(StairBlock.FACING) != state.getValue(StairBlock.FACING)
				|| other.getValue(StairBlock.HALF) != state.getValue(StairBlock.HALF);
	}

	/** Коробка вместе с опорами, в координатах мира */
	public BoundingBox box(BlockPos origin) {
		int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
		int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		for (long at : blocks.keySet()) {
			int[] p = {BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at)};
			for (int i = 0; i < 3; i++) {
				min[i] = Math.min(min[i], p[i]);
				max[i] = Math.max(max[i], p[i]);
			}
		}
		return new BoundingBox(origin.getX() + min[0], origin.getY() + min[1] - DEEP, origin.getZ() + min[2],
				origin.getX() + max[0], origin.getY() + max[1], origin.getZ() + max[2]);
	}

	/** Поставить то, что попало в clip (null - всё) */
	public void place(WorldGenLevel level, BlockPos origin, BoundingBox clip, RandomSource loot) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		glades.forEach(box -> clear(level, origin, box, clip));
		for (BoundingBox cut : cuts) {
			BoundingBox box = clip(cut, origin, clip);
			for (BlockPos each : box == null ? java.util.List.<BlockPos>of() : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
				if (!level.isEmptyBlock(each)) {
					level.setBlock(each, Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
		drops.forEach((at, state) -> {
			pos.setWithOffset(origin, BlockPos.getX(at), BlockPos.getY(at) - 1, BlockPos.getZ(at));
			// первый блок кладём всегда: на оставшейся под полом земле чужие моды выращивают цветы прямо сквозь пол
			for (int i = 0; i < DEEP && pos.getY() > level.getMinBuildHeight() && (clip == null || clip.isInside(pos)) && (i == 0 || soft(level, pos)); i++) {
				if (!blocks.containsKey(BlockPos.asLong(pos.getX() - origin.getX(), pos.getY() - origin.getY(), pos.getZ() - origin.getZ()))) {
					level.setBlock(pos, state, 2);
				}
				pos.move(Direction.DOWN);
			}
		});
		// сначала опорное, потом то, что на нём висит: лестницы, фонари, факелы
		for (int pass = 0; pass < 2; pass++) {
			for (Long2ObjectMap.Entry<BlockState> entry : blocks.long2ObjectEntrySet()) {
				long at = entry.getLongKey();
				BlockState state = entry.getValue();
				if (state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) || state.isAir() ? pass == 1 : pass == 0) {
					continue;
				}
				pos.setWithOffset(origin, BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at));
				if (clip != null && !clip.isInside(pos)) {
					continue;
				}
				if (state.isAir() && level.isEmptyBlock(pos)) {
					continue;
				}
				level.setBlock(pos, state, 2);
				ResourceKey<LootTable> table = chests.get(at);
				if (table != null) {
					RandomizableContainer.setBlockEntityLootTable(level, loot, pos, table);
				}
			}
		}
		links.forEach((from, to) -> {
			if ((clip == null || clip.isInside(from.offset(origin))) && level.getBlockEntity(from.offset(origin)) instanceof ru.slaviki.horror.story.zip.ZipPost post) {
				post.set(to.offset(origin));
			}
		});
		if (clip != null) {
			mend(level, origin, clip);
		}
	}

	/** Лестница висит на стене из соседнего куска мира, у шкафа там вторая половина. Пока соседа не было, их могло сорвать дерево рядом: ставим снова. */
	private void mend(WorldGenLevel level, BlockPos origin, BoundingBox clip) {
		BoundingBox near = clip.inflatedBy(1);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		blocks.forEach((at, state) -> {
			pos.setWithOffset(origin, BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at));
			if (!state.isAir() && !state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) && !chests.containsKey((long) at) && !links.containsKey(BlockPos.of(at)) && near.isInside(pos) && !clip.isInside(pos) && level.isEmptyBlock(pos) && state.canSurvive(level, pos)) {
				level.setBlock(pos, state, 2);
			}
		});
	}

	/** null - не пересекаются */
	private static BoundingBox clip(BoundingBox local, BlockPos origin, BoundingBox clip) {
		BoundingBox box = local.moved(origin.getX(), origin.getY(), origin.getZ());
		if (clip == null) {
			return box;
		}
		return !box.intersects(clip) ? null : new BoundingBox(Math.max(box.minX(), clip.minX()), box.minY(), Math.max(box.minZ(), clip.minZ()),
				Math.min(box.maxX(), clip.maxX()), box.maxY(), Math.min(box.maxZ(), clip.maxZ()));
	}

	private static void clear(WorldGenLevel level, BlockPos origin, BoundingBox glade, BoundingBox clip) {
		BoundingBox box = clip(glade, origin, clip);
		if (box == null) {
			return;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				// сверху вниз до земли: пни и корни под землёй не трогаем
				for (int y = Math.min(box.maxY(), level.getMaxBuildHeight() - 1); y > box.minY() && y > level.getMinBuildHeight(); y--) {
					BlockState state = level.getBlockState(pos.set(x, y, z));
					if (tree(state)) {
						level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
					} else if (!state.isAir() && state.blocksMotion()) {
						break;
					}
				}
			}
		}
	}

	private static boolean tree(BlockState state) {
		return state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.is(Blocks.VINE) || state.is(Blocks.MANGROVE_ROOTS);
	}

	/** Убрать листву, которую соседний кусок мира вырастил внутрь уже готовой постройки, и вернуть занятые ею блоки */
	public void prune(net.minecraft.world.level.Level level, BlockPos origin) {
		blocks.forEach((at, state) -> {
			BlockPos pos = origin.offset(BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at));
			if (!tree(state) && tree(level.getBlockState(pos))) {
				level.setBlock(pos, state, 2);
			}
		});
	}

	/** Сквозь это опора идёт дальше вниз */
	public static boolean soft(LevelReader level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isAir() || !state.getFluidState().isEmpty() || state.canBeReplaced() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
				|| state.getCollisionShape(level, pos).isEmpty();
	}
}
