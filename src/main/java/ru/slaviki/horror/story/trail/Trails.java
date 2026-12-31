package ru.slaviki.horror.story.trail;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Столбики, которые сейчас загружены. Тропа - это просто столбики один за другим, поставленные игроком тоже считаются. */
public final class Trails {
	/** Дальше этого соседний столбик уже не продолжение тропы */
	public static final double GAP = 21;
	private static final Map<ServerLevel, Set<BlockPos>> LOADED = new WeakHashMap<>();

	private Trails() {
	}

	public static void init() {
		ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof WaymarkBlock.Reflector) {
				LOADED.computeIfAbsent(level, l -> new HashSet<>()).add(entity.getBlockPos().immutable());
			}
		});
		ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof WaymarkBlock.Reflector) {
				LOADED.getOrDefault(level, Set.of()).remove(entity.getBlockPos());
			}
		});
	}

	public static List<BlockPos> near(ServerLevel level, Vec3 at, double radius) {
		return LOADED.getOrDefault(level, Set.of()).stream().filter(pos -> pos.getCenter().distanceToSqr(at) < radius * radius).toList();
	}

	/** Цепочка от ближнего к точке столбика в сторону way: первый рядом, каждый следующий дальше. Пусто - тропы рядом нет. */
	public static List<BlockPos> chain(ServerLevel level, Vec3 from, Vec3 way, double close, int most) {
		List<BlockPos> all = new ArrayList<>(near(level, from, GAP * (most + 1)));
		BlockPos first = all.stream().min(Comparator.comparingDouble(pos -> pos.getCenter().distanceToSqr(from))).orElse(null);
		if (first == null || !first.getCenter().closerThan(from, close)) {
			return List.of();
		}
		List<BlockPos> chain = new ArrayList<>(List.of(first));
		all.remove(first);
		Vec3 heading = way.multiply(1, 0, 1).normalize();
		while (chain.size() < most) {
			Vec3 last = chain.getLast().getCenter(), dir = heading;
			BlockPos next = all.stream().filter(pos -> pos.getCenter().closerThan(last, GAP) && turn(last, pos, dir) > .3)
					.min(Comparator.comparingDouble(pos -> pos.getCenter().distanceTo(last) * (1.6 - turn(last, pos, dir)))).orElse(null);
			if (next == null) {
				break;
			}
			all.remove(next);
			chain.add(next);
			heading = next.getCenter().subtract(last).multiply(1, 0, 1).normalize();
		}
		return chain;
	}

	private static double turn(Vec3 from, BlockPos to, Vec3 dir) {
		return to.getCenter().subtract(from).multiply(1, 0, 1).normalize().dot(dir);
	}

	/** Залепить отражатели */
	public static void cover(ServerLevel level, BlockPos pos) {
		var state = level.getBlockState(pos);
		if (state.getBlock() instanceof WaymarkBlock && !state.getValue(WaymarkBlock.DARK)) {
			level.setBlock(pos, state.setValue(WaymarkBlock.DARK, true), 3);
		}
	}

	/** Провод от этого столбика к следующему оборван или цел */
	public static void cut(ServerLevel level, BlockPos pos, boolean cut) {
		var state = level.getBlockState(pos);
		if (state.getBlock() instanceof WaymarkBlock && state.getValue(WaymarkBlock.CUT) != cut) {
			level.setBlock(pos, state.setValue(WaymarkBlock.CUT, cut), 3);
		}
	}

	/** К какому столбику тянется провод от этого: ближайший впереди по лицу. Одно правило на сервере и у клиента. */
	public static BlockPos next(java.util.Collection<BlockPos> all, BlockPos from, net.minecraft.core.Direction facing) {
		Vec3 at = from.getCenter(), dir = Vec3.atLowerCornerOf(facing.getNormal());
		return all.stream().filter(pos -> !pos.equals(from) && pos.getCenter().closerThan(at, GAP) && turn(at, pos, dir) > .5)
				.min(Comparator.comparingDouble(pos -> pos.distSqr(from))).orElse(null);
	}

	/** Чинить можно с любого конца пролёта: null - рядом обрыва нет */
	public static BlockPos broken(ServerLevel level, BlockPos post) {
		List<BlockPos> all = near(level, post.getCenter(), GAP * 2);
		for (BlockPos pos : all) {
			var state = level.getBlockState(pos);
			if (state.getBlock() instanceof WaymarkBlock && state.getValue(WaymarkBlock.CUT) && (pos.equals(post) || post.equals(next(all, pos, state.getValue(ru.slaviki.horror.story.PropBlock.FACING))))) {
				return pos;
			}
		}
		return null;
	}
}
