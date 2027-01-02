package ru.slaviki.tests.story;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Съёмка всего парка сверху: -Ppark=aerial:полусторона:квадрат 0-8. Пишет на каждую колонку высоту, верхний блок и блок под ним
 * (стена дома, хвоя под снегом), рисует tools/aerial. Куски строятся параллельно и сразу забываются.
 */
final class Aerial {
	/** Сторона участка в кусках и сколько участков строится сразу */
	private static final int SIDE = 8, AHEAD = 6;
	private static final TicketType<ChunkPos> TICKET = TicketType.create("slaviki_aerial", java.util.Comparator.comparingLong(ChunkPos::toLong));

	private record Plot(int x, int z, List<CompletableFuture<?>> parts) {
	}

	private final ServerLevel level;
	private final int first, count, size;
	private final short[] high;
	private final short[] top, side;
	private final Map<String, Integer> palette = new LinkedHashMap<>();
	private final List<Integer> colors = new ArrayList<>();
	private final ArrayDeque<int[]> todo = new ArrayDeque<>();
	private final ArrayDeque<Plot> running = new ArrayDeque<>();
	private final long begin = System.nanoTime();
	private int done;

	private final int firstZ, part;

	/** part - какой из девяти квадратов: за один запуск весь парк не помещается в память */
	private Aerial(ServerLevel level, int half, int part) {
		this.level = level;
		this.part = part;
		count = (half >> 7) * 2 / 3;
		first = -(half >> 7) * SIDE + part % 3 * count * SIDE;
		firstZ = -(half >> 7) * SIDE + part / 3 * count * SIDE;
		size = count * SIDE * 16;
		high = new short[size * size];
		top = new short[size * size];
		side = new short[size * size];
		for (int z = 0; z < count; z++) {
			for (int x = 0; x < count; x++) {
				todo.add(new int[]{first + x * SIDE, firstZ + z * SIDE});
			}
		}
		level.noSave = false;      // без сохранения игра куски не выгружает, и память кончается
	}

	static void start(ServerLevel level, int half, int part) {
		Aerial one = new Aerial(level, half, part);
		System.out.println("[Survey] съёмка " + one.size + " на " + one.size + " блоков, участков " + one.todo.size());
		// сервер тестов дальше начал бы сами тесты, поэтому крутим только куски и не возвращаемся
		while (true) {
			try {
				one.tick();
				level.getChunkSource().tick(() -> true, false);
				for (int i = 0; i < 2000 && level.getChunkSource().pollTask(); i++) {
				}
			} catch (Throwable e) {
				e.printStackTrace(System.out);
				System.out.flush();
				Runtime.getRuntime().halt(1);
			}
		}
	}

	private void tick() throws Exception {
		while (running.size() < AHEAD && !todo.isEmpty() ) {
			int[] at = todo.poll();
			hold(at[0], at[1], true);
			List<CompletableFuture<?>> parts = new ArrayList<>();
			for (int x = 0; x < SIDE; x++) {
				for (int z = 0; z < SIDE; z++) {
					// с главного потока этот вызов ждал бы каждый кусок по очереди
					int cx = at[0] + x, cz = at[1] + z;
					parts.add(CompletableFuture.supplyAsync(() -> level.getChunkSource().getChunkFuture(cx, cz, ChunkStatus.FEATURES, true)).thenCompose(f -> f));
				}
			}
			running.add(new Plot(at[0], at[1], parts));
		}
		// ждём самый старый участок, остальные тем временем строятся рядом
		Plot plot = running.poll();
		for (int x = 0; x < SIDE; x++) {
			for (int z = 0; z < SIDE; z++) {
				read(level.getChunk(plot.x + x, plot.z + z, ChunkStatus.FEATURES, true));
			}
		}
		hold(plot.x, plot.z, false);
		if (++done % 20 == 0) {
			System.out.printf("[Survey] участков %d из %d, %.0f с, кусков в памяти %d, занято %d МБ%n", done, count * count, (System.nanoTime() - begin) / 1e9,
					level.getChunkSource().getLoadedChunksCount(), Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() >> 20);
		}
		if (running.isEmpty() && todo.isEmpty()) {
			write();
		}
	}

	/** Держим куски на уровне «построено, но без света»: полная загрузка вдвое дольше и съедает память */
	private void hold(int x0, int z0, boolean on) {
		for (int x = 0; x < SIDE; x++) {
			for (int z = 0; z < SIDE; z++) {
				ChunkPos pos = new ChunkPos(x0 + x, z0 + z);
				if (on) {
					level.getChunkSource().addRegionTicket(TICKET, pos, -1, pos);
				} else {
					level.getChunkSource().removeRegionTicket(TICKET, pos, -1, pos);
				}
			}
		}
	}

	private void read(ChunkAccess chunk) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), low = first * 16, lowZ = firstZ * 16;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dx = 0; dx < 16; dx++) {
			for (int dz = 0; dz < 16; dz++) {
				int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, dx, dz);
				y = Math.max(y, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz));
				BlockState state = chunk.getBlockState(at.set(x0 + dx, y, z0 + dz));
				while (state.isAir() && y > -60) {
					state = chunk.getBlockState(at.setY(--y));
				}
				BlockState under = chunk.getBlockState(at.setY(y - 1));
				if (under.isAir()) {
					under = state;
				}
				int i = (z0 + dz - lowZ) * size + x0 + dx - low;
				high[i] = (short) y;
				top[i] = index(state, at);
				side[i] = index(under, at);
			}
		}
	}

	private short index(BlockState state, BlockPos at) {
		String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		Integer known = palette.get(name);
		if (known == null) {
			known = palette.size();
			palette.put(name, known);
			colors.add(state.getMapColor(level, at).col);
		}
		return known.shortValue();
	}

	private void write() throws Exception {
		File out = new File(System.getProperty("slaviki.park.out", "."));
		try (var data = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(out.toPath().resolve("aerial" + part + ".bin")), 1 << 20))) {
			data.writeInt(size);
			data.writeInt(first * 16);
			for (short[] layer : new short[][]{high, top, side}) {
				for (short v : layer) {
					data.writeShort(v);
				}
			}
		}
		try (var text = new PrintWriter(new File(out, "aerial" + part + ".txt"), "UTF-8")) {
			palette.forEach((name, i) -> text.println(name + " " + Integer.toHexString(colors.get(i))));
		}
		System.out.printf("[Survey] снято за %.0f с, разных блоков %d%n", (System.nanoTime() - begin) / 1e9, palette.size());
		System.out.flush();
		Runtime.getRuntime().halt(0);
	}
}
