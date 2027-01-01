package ru.slaviki.horror.gear.client;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

/** Рельеф там, где игрок уже ходил. Хранится у клиента, в папке slaviki_map, отдельно для каждого мира. */
final class MapStore implements MapPaint.Heights {
	private static final Logger LOG = LogUtils.getLogger();
	/** Сколько чанков вокруг себя человек «видел» */
	private static final int SEEN = 5;
	private static final int SIDE = 512;
	private static final int MAGIC = 0x534D4150;
	/** Перечитать местность вокруг и сохранить, тики */
	private static final int REFRESH = 6000, SAVE = 1200;

	/** Кусок 512 на 512 блоков. 0 - не были, иначе (высота + 512) * 2 + 1, +1 если вода, +BUILT если это построил человек */
	private static final class Region {
		/** null, пока здесь никто не был: пустые места памяти не занимают */
		volatile short[] cells;
		volatile boolean loaded;
		boolean dirty;
	}

	/** В картах до 1.5 этой отметки нет: она появится, когда рядом пройдут снова */
	private static final int BUILT = 1 << 13;

	private static MapStore current;
	private static UUID world;
	private static ExecutorService disk = newDisk();

	private final ClientLevel level;
	private final Path folder;
	private final Map<Long, Region> regions = new HashMap<>();
	private final LongOpenHashSet done = new LongOpenHashSet();
	private int age;
	/** Растёт, когда на карте появилось новое: экран перерисует картинку */
	private final AtomicInteger version = new AtomicInteger();
	private long lastKey = Long.MIN_VALUE;
	private short[] lastCells;

	private MapStore(ClientLevel level, Path folder) {
		this.level = level;
		this.folder = folder;
	}

	private static ExecutorService newDisk() {
		return Executors.newSingleThreadExecutor(task -> new Thread(task, "slaviki-map"));
	}

	static void enter(UUID id) {
		if (!id.equals(world)) {
			leave();
		}
		world = id;
	}

	/** Что игрок запомнил об этом мире, лежит в этой папке. null - мир ещё не представился */
	static Path home() {
		return world == null ? null : Minecraft.getInstance().gameDirectory.toPath().resolve("slaviki_map").resolve(world.toString());
	}

	/** null - в этом измерении навигатор не работает */
	static MapStore current() {
		return current;
	}

	/** Вокруг могли построить дом: перечитать местность сейчас, а не через пять минут */
	void refresh() {
		done.clear();
	}

	int version() {
		return version.get();
	}

	static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || world == null) {
			return;
		}
		if (current == null || current.level != mc.level) {
			if (current != null) {
				current.save();
				current = null;
			}
			if (!mc.level.dimensionType().hasSkyLight() || mc.level.dimensionType().hasCeiling()) {
				return;
			}
			var dimension = mc.level.dimension().location();
			current = new MapStore(mc.level, home().resolve(dimension.getNamespace() + "_" + dimension.getPath().replace('/', '_')));
		}
		current.scan(mc.player.chunkPosition());
	}

	/** Один чанк за тик, начиная с ближних */
	private void scan(ChunkPos here) {
		if (++age % REFRESH == 0) {
			done.clear();
		}
		if (age % SAVE == 0) {
			save();
		}
		for (int r = 0; r <= SEEN; r++) {
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					if (Math.max(Math.abs(x), Math.abs(z)) != r || x * x + z * z > SEEN * SEEN + 2) {
						continue;
					}
					long key = ChunkPos.asLong(here.x + x, here.z + z);
					if (done.contains(key)) {
						continue;
					}
					LevelChunk chunk = level.getChunkSource().getChunkNow(here.x + x, here.z + z);
					if (chunk != null && read(chunk)) {
						done.add(key);
						return;
					}
				}
			}
		}
	}

	private boolean read(LevelChunk chunk) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		Region region = region(x0 >> 9, z0 >> 9);
		if (!region.loaded) {
			return false;      // старый кусок ещё читается с диска, вернёмся позже
		}
		if (region.cells == null) {
			region.cells = new short[SIDE * SIDE];
			lastCells = null;
		}
		short[] cells = region.cells;
		boolean changed = false;
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				short cell = ground(chunk, x, z);
				int i = (z0 + z & SIDE - 1) * SIDE + (x0 + x & SIDE - 1);
				changed |= cells[i] != cell;
				cells[i] = cell;
			}
		}
		if (changed) {
			region.dirty = true;
			version.incrementAndGet();
		}
		return true;
	}

	/** Земля под деревьями и травой. Крыши остаются: дом тоже часть рельефа. */
	private static short ground(LevelChunk chunk, int x, int z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(chunk.getPos().getMinBlockX() + x, 0, chunk.getPos().getMinBlockZ() + z);
		int bottom = chunk.getMinBuildHeight();
		for (int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y >= bottom; y--) {
			BlockState state = chunk.getBlockState(pos.setY(y));
			boolean water = state.getFluidState().is(FluidTags.WATER);
			if (water || !state.isAir() && !(state.getBlock() instanceof LeavesBlock) && !state.is(BlockTags.LOGS)
					&& (state.blocksMotion() || !state.getFluidState().isEmpty())) {
				return (short) ((y + 512) * 2 + (water ? 1 : 0) + 1 + (!water && manmade(state) ? BUILT : 0));
			}
		}
		return (short) ((bottom + 512) * 2 + 1);
	}

	/** Доски, кирпич, стекло, двери: из этого складываются крыши и полы, а не склоны */
	private static boolean manmade(BlockState state) {
		return state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS) || state.is(BlockTags.STONE_BRICKS)
				|| state.is(BlockTags.WALLS) || state.is(BlockTags.WOOL) || state.is(BlockTags.IMPERMEABLE) || state.is(BlockTags.DOORS)
				|| state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCES) || state.is(Blocks.BRICKS) || state.is(Blocks.IRON_BLOCK) || state.is(Blocks.IRON_BARS);
	}

	private short cell(int x, int z) {
		long key = ChunkPos.asLong(x >> 9, z >> 9);
		if (key != lastKey || lastCells == null) {
			lastKey = key;
			lastCells = region(x >> 9, z >> 9).cells;
		}
		return lastCells == null ? 0 : lastCells[(z & SIDE - 1) * SIDE + (x & SIDE - 1)];
	}

	@Override
	public int height(int x, int z) {
		short cell = cell(x, z);
		return cell == 0 ? UNKNOWN : ((cell & BUILT - 1) - 1 >> 1) - 512;
	}

	@Override
	public boolean water(int x, int z) {
		short cell = cell(x, z);
		return cell != 0 && (cell - 1 & 1) == 1;
	}

	@Override
	public boolean built(int x, int z) {
		return (cell(x, z) & BUILT) != 0;
	}

	private Path file(int rx, int rz) {
		return folder.resolve("r." + rx + "." + rz + ".map");
	}

	private Region region(int rx, int rz) {
		return regions.computeIfAbsent(ChunkPos.asLong(rx, rz), key -> {
			Region region = new Region();
			Path file = file(rx, rz);
			disk.execute(() -> {
				region.cells = load(file);
				region.loaded = true;
				version.incrementAndGet();
			});
			return region;
		});
	}

	/** null - файла нет */
	static short[] load(Path file) {
		if (!Files.exists(file)) {
			return null;
		}
		short[] cells = new short[SIDE * SIDE];
		try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
			if (in.readInt() != MAGIC) {
				throw new IOException("это не карта");
			}
			for (int i = 0; i < cells.length; i++) {
				cells[i] = in.readShort();
			}
		} catch (IOException e) {
			LOG.warn("Кусок карты {} не читается, рисуем заново", file, e);
			Arrays.fill(cells, (short) 0);
		}
		return cells;
	}

	static void write(Path file, short[] cells) throws IOException {
		Files.createDirectories(file.getParent());
		Path part = file.resolveSibling(file.getFileName() + ".part");
		try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(part))))) {
			out.writeInt(MAGIC);
			for (short cell : cells) {
				out.writeShort(cell);
			}
		}
		Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
	}

	private void save() {
		regions.forEach((key, region) -> {
			if (region.dirty && region.cells != null) {
				region.dirty = false;
				short[] copy = region.cells.clone();
				Path file = file(ChunkPos.getX(key), ChunkPos.getZ(key));
				disk.execute(() -> {
					try {
						write(file, copy);
					} catch (IOException e) {
						LOG.error("Карта {} не сохранилась", file, e);
					}
				});
			}
		});
	}

	static void leave() {
		if (current != null) {
			current.save();
			current = null;
		}
		world = null;
	}

	/** Игра закрывается: дописать на диск */
	static void shutdown() {
		disk.shutdown();
		try {
			disk.awaitTermination(10, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
