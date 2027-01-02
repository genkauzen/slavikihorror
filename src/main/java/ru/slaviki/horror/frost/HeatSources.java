package ru.slaviki.horror.frost;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import ru.slaviki.horror.frost.mixin.TeaAccess;
import ru.slaviki.horror.gear.HeaterBlock;

public final class HeatSources {
	private static final List<ToDoubleFunction<ServerPlayer>> SOURCES = new ArrayList<>(), WINDS = new ArrayList<>();

	/** 0 на улице, 1 в прогретой кабине. */
	public static void register(ToDoubleFunction<ServerPlayer> source) {
		SOURCES.add(source);
	}

	/** Во сколько раз быстрее мёрзнет на ветру: 1 - ветра нет, 1.5 на открытом снегоходе на ходу. Берётся самый сильный */
	public static void wind(ToDoubleFunction<ServerPlayer> source) {
		WINDS.add(source);
	}

	public static float wind(ServerPlayer player) {
		double most = 1;
		for (var source : WINDS) most = Math.max(most, source.applyAsDouble(player));
		return (float) most;
	}

	public static float of(ServerPlayer player) {
		var level = player.serverLevel();
		if (TeaAccess.frost$tea().getOrDefault(player.getUUID(), 0L) > level.getGameTime()) return 1;
		for (var source : SOURCES) {
			double heat = source.applyAsDouble(player);
			if (heat > 0) return (float) Math.min(1.5, heat);
		}
		return warm(level, player.blockPosition(), player.getEyePosition()) ? 1 : 0;
	}

	static boolean warm(ServerLevel level, BlockPos feet, Vec3 eye) {
		BlockPos head = BlockPos.containing(eye);
		boolean inside = !level.canSeeSky(head);
		if (inside && (level.getBrightness(LightLayer.BLOCK, head) >= 11 || HeaterBlock.warms(level, head))) return true;
		int radius = inside ? 6 : 4;
		for (BlockPos at : BlockPos.withinManhattan(feet, radius, radius, radius)) {
			double distance = feet.distSqr(at);
			if (distance > radius * radius || !level.hasChunkAt(at)) continue;
			var state = level.getBlockState(at);
			boolean fire = CampfireBlock.isLitCampfire(state) || state.getBlock() instanceof BaseFireBlock;
			boolean stove = state.is(FrostInit.STOVE) || state.getBlock() instanceof AbstractFurnaceBlock;
			if (!(fire && (inside || distance <= 16) || inside && stove && state.getValue(Stove.LIT))) continue;
			var hit = level.clip(new ClipContext(eye, at.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
			if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(at)) return true;
		}
		return false;
	}
}
