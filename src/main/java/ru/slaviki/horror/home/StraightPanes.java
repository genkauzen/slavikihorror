package ru.slaviki.horror.home;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * До 1.5 стекло тянулось к закрытой ставне, и такие окна уже лежат в старых мирах. Куски карты, где есть ставни,
 * при загрузке проверяются, и у стекла убирается только этот отросток. Второй раз чинить нечего.
 */
public final class StraightPanes {
	private static final int PER_TICK = 64;
	private static final Map<ResourceKey<Level>, Queue<BlockPos>> WAITING = new HashMap<>();

	private StraightPanes() {
	}

	static void init() {
		ServerChunkEvents.CHUNK_LOAD.register(StraightPanes::look);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WAITING.clear());
		ServerTickEvents.END_WORLD_TICK.register(level -> {
			Queue<BlockPos> waiting = WAITING.get(level.dimension());
			for (int i = waiting == null ? 0 : Math.min(PER_TICK, waiting.size()); i > 0; i--) {
				BlockPos shutter = waiting.poll();
				if (level.getChunk(shutter.getX() >> 4, shutter.getZ() >> 4, ChunkStatus.FULL, false) != null && !straighten(level, shutter)) {
					waiting.add(shutter);      // сосед через границу куска ещё не загружен
				}
			}
		});
	}

	private static void look(ServerLevel level, LevelChunk chunk) {
		LevelChunkSection[] sections = chunk.getSections();
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection section = sections[i];
			if (section.hasOnlyAir() || !section.maybeHas(state -> state.getBlock() instanceof ShutterBlock)) {
				continue;
			}
			int y = chunk.getSectionYFromSectionIndex(i) << 4;
			for (int at = 0; at < 4096; at++) {
				if (section.getBlockState(at & 15, at >> 8, at >> 4 & 15).getBlock() instanceof ShutterBlock) {
					WAITING.computeIfAbsent(level.dimension(), key -> new ArrayDeque<>())
							.add(new BlockPos(chunk.getPos().getMinBlockX() + (at & 15), y + (at >> 8), chunk.getPos().getMinBlockZ() + (at >> 4 & 15)));
				}
			}
		}
	}

	/** false - рядом незагруженный кусок карты, проверить позже */
	public static boolean straighten(ServerLevel level, BlockPos shutter) {
		if (!(level.getBlockState(shutter).getBlock() instanceof ShutterBlock)) {
			return true;
		}
		boolean all = true;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos pos = shutter.relative(side);
			if (level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false) == null) {
				all = false;
				continue;
			}
			BlockState state = level.getBlockState(pos);
			var arm = PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite());
			if (state.getBlock() instanceof IronBarsBlock && state.getValue(arm)) {
				level.setBlock(pos, state.setValue(arm, false), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		return all;
	}
}
