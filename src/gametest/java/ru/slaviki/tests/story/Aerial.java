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

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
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
 * Съёмка всего парка сверху: -Ppark=aerial:полусторона. Пишет на каждую колонку высоту, верхний блок и блок под ним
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

	private Aerial(ServerLevel level, int half) {
		this.level = level;
		first = -(half >> 7) * SIDE;
		count = (half >> 7) * 2;
		size = count * SIDE * 16;
		high = new short[size * size];
		top = new short[size * size];
		side = new short[size * size];
		for (int z = 0; z < count; z++) {
			for (int x = 0; x < count; x++) {
				todo.add(new int[]{first + x * SIDE, first + z * SIDE});
			}
		}
		level.noSave = true;
	}

	static void start(ServerLevel level, int half) {
		Aerial one = new Aerial(level, half);
		System.out.println("[Survey] съёмка " + one.size + " на " + one.size + " блоков, участков " + one.todo.size());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			try {
				one.tick();
			} catch (Throwable e) {
				e.printStackTrace(System.out);
				System.out.flush();
				Runtime.getRuntime().halt(1);
			}
		});
	}

	private void tick() throws Exception {
		while (running.size() < AHEAD && !todo.isEmpty()) {
			int[] at = todo.poll();
			ChunkPos middle = new ChunkPos(at[0] + SIDE / 2, at[1] + SIDE / 2);
			level.getChunkSource().addRegionTicket(TICKET, middle, SIDE / 2 + 1, middle);
			List<CompletableFuture<?>> parts = new ArrayList<>();
			for (int x = 0; x < SIDE; x++) {
				for (int z = 0; z < SIDE; z++) {
					parts.add(level.getChunkSource().getChunkFuture(at[0] + x, at[1] + z, ChunkStatus.FEATURES, true));
				}
			}
			running.add(new Plot(at[0], at[1], parts));
		}
		for (var it = running.iterator(); it.hasNext(); ) {
			Plot plot = it.next();
			if (!plot.parts.stream().allMatch(CompletableFuture::isDone)) {
				continue;
			}
			for (int x = 0; x < SIDE; x++) {
				for (int z = 0; z < SIDE; z++) {
					read(level.getChunk(plot.x + x, plot.z + z, ChunkStatus.FEATURES, true));
				}
			}
			ChunkPos middle = new ChunkPos(plot.x + SIDE / 2, plot.z + SIDE / 2);
			level.getChunkSource().removeRegionTicket(TICKET, middle, SIDE / 2 + 1, middle);
			it.remove();
			if (++done % 50 == 0) {
				System.out.printf("[Survey] участков %d из %d, %.0f с%n", done, count * count, (System.nanoTime() - begin) / 1e9);
			}
		}
		if (running.isEmpty() && todo.isEmpty()) {
			write();
		}
	}

	private void read(ChunkAccess chunk) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), low = first * 16;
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
				int i = (z0 + dz - low) * size + x0 + dx - low;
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
		try (var data = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(out.toPath().resolve("aerial.bin")), 1 << 20))) {
			data.writeInt(size);
			data.writeInt(first * 16);
			for (short[] layer : new short[][]{high, top, side}) {
				for (short v : layer) {
					data.writeShort(v);
				}
			}
		}
		try (var text = new PrintWriter(new File(out, "aerial.txt"), "UTF-8")) {
			palette.forEach((name, i) -> text.println(name + " " + Integer.toHexString(colors.get(i))));
		}
		System.out.printf("[Survey] снято за %.0f с, разных блоков %d%n", (System.nanoTime() - begin) / 1e9, palette.size());
		System.out.flush();
		Runtime.getRuntime().halt(0);
	}
}
