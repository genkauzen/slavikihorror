package ru.slaviki.tests.story;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import ru.slaviki.horror.story.build.PlacePiece;

/** Постройка, поставленная на пробном участке: земля с уклоном, сверху чертёж */
final class Site {
	final ServerLevel level;
	final PlacePiece piece;
	final Set<BlockPos> built = new HashSet<>();

	/** Уклон: высота земли относительно середины */
	interface Slope {
		int at(int x, int z);
	}

	Site(ServerLevel level, String kind, int variant, int deck, BlockPos at, Rotation turn, long seed, int half, Slope slope) {
		this.level = level;
		for (int x = -half; x <= half; x++) {
			for (int z = -half; z <= half; z++) {
				int top = at.getY() + slope.at(x, z);
				// мир тестов остаётся от прошлого запуска, поэтому участок сначала очищается
				for (int y = at.getY() + 62; y >= at.getY() - 14; y--) {
					BlockPos pos = new BlockPos(at.getX() + x, y, at.getZ() + z);
					BlockState want = (y >= top ? Blocks.AIR : y == top - 1 ? Blocks.GRASS_BLOCK : y > top - 4 ? Blocks.DIRT : Blocks.STONE).defaultBlockState();
					if (level.getBlockState(pos) != want) {
						level.setBlock(pos, want, 2 | 16);
					}
				}
			}
		}
		BlockPos origin = at;
		if (!kind.equals("castle") && !kind.equals("camp")) {
			int top = Integer.MIN_VALUE;
			for (int x = -7; x <= 7; x += 7) {
				for (int z = -7; z <= 7; z += 7) {
					top = Math.max(top, slope.at(x, z));
				}
			}
			origin = at.above(top);
		}
		piece = new PlacePiece(kind, variant, deck, origin, turn, seed, (x, z) -> at.getY() + slope.at(x - at.getX(), z - at.getZ()));
		piece.plan().place(level, piece.origin, null, RandomSource.create(seed));
		collect();
	}

	/** Уже стоящая в мире постройка */
	Site(ServerLevel level, PlacePiece piece) {
		this.level = level;
		this.piece = piece;
		collect();
	}

	private void collect() {
		piece.plan().blocks.forEach((at, state) -> {
			if (!state.isAir() && state.getFluidState().isEmpty()) {
				built.add(BlockPos.of(at).offset(piece.origin));
			}
		});
	}

	BlockPos mark(String name) {
		return piece.mark(name);
	}

	Set<BlockPos> walk() {
		return Walk.from(level, mark("start"), piece.getBoundingBox().inflatedBy(3));
	}

	/** Что не удержалось: в чертеже есть, в мире нет или другое */
	List<String> lost() {
		List<String> lost = new ArrayList<>();
		piece.plan().blocks.forEach((at, state) -> {
			BlockPos pos = BlockPos.of(at).offset(piece.origin);
			BlockState now = level.getBlockState(pos);
			if (now.is(net.minecraft.world.level.block.Blocks.GRAVEL) && state.is(BlockTags.BASE_STONE_OVERWORLD)) {
				return;     // жила гравия легла в кладку: стена цела
			}
			if (!now.is(state.getBlock()) && !(state.isAir() && (!now.blocksMotion() || now.is(net.minecraft.tags.BlockTags.LEAVES)))) {
				lost.add(BlockPos.of(at).toShortString() + " " + state.getBlock() + " -> " + now.getBlock());
			}
		});
		return lost;
	}

	/** Блоки участка в файл для Blender: палитра и список координат */
	void dump(String name, int margin) {
		BoundingBox box = piece.getBoundingBox();
		BlockPos o = piece.origin;
		dump(level, name, new BoundingBox(box.minX() - margin, o.getY() - 13, box.minZ() - margin, box.maxX() + margin, box.maxY(), box.maxZ() + margin), o);
	}

	/** Только если просили (-Pstory): картинки нужны не каждой проверке */
	static void dump(ServerLevel level, String name, BoundingBox box, BlockPos o) {
		if (System.getProperty("slaviki.story.out") == null) {
			return;
		}
		Map<String, Integer> palette = new LinkedHashMap<>();
		StringBuilder cells = new StringBuilder();
		for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir()) {
				int id = palette.computeIfAbsent(BlockStateParser.serialize(state), key -> palette.size());
				cells.append(cells.isEmpty() ? "" : ",").append(pos.getX() - o.getX()).append(',').append(pos.getY() - o.getY()).append(',').append(pos.getZ() - o.getZ()).append(',').append(id);
			}
		}
		StringBuilder out = new StringBuilder("{\"palette\":[");
		palette.keySet().forEach(key -> out.append(out.charAt(out.length() - 1) == '[' ? "" : ",").append('"').append(key.replace("\"", "")).append('"'));
		out.append("],\"cells\":[").append(cells).append("]}");
		try {
			Path dir = Path.of(System.getProperty("slaviki.story.out"));
			Files.createDirectories(dir);
			Files.writeString(dir.resolve(name + ".json"), out);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
