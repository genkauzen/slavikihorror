package ru.slaviki.horror.gear.mixin;

import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.gear.Watch;

/** Зритель камеры получает чанки у неё вдобавок к своим. Свои чанки при этом не пересылаются заново. */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
	@Shadow
	@Final
	ServerLevel level;

	@Shadow
	abstract int getPlayerViewDistance(ServerPlayer player);

	@Shadow
	protected abstract void markChunkPendingToSend(ServerPlayer player, ChunkPos pos);

	@Shadow
	private static void dropChunk(ServerPlayer player, ChunkPos pos) {
		throw new AssertionError();
	}

	@Inject(method = "updateChunkTracking", at = @At("HEAD"), cancellable = true)
	private void slaviki$camera(ServerPlayer player, CallbackInfo ci) {
		ChunkPos camera = Watch.center(player);
		ChunkTrackingView old = player.getChunkTrackingView();
		if (camera == null && !(old instanceof Watch.CamView)) {
			return;
		}
		ci.cancel();
		if (player.level() != level) {
			return;
		}
		ChunkTrackingView oldOwn = old instanceof Watch.CamView both ? both.own() : old;
		ChunkTrackingView own = ChunkTrackingView.of(player.chunkPosition(), getPlayerViewDistance(player));
		ChunkTrackingView now = camera == null ? own : new Watch.CamView(own, ChunkTrackingView.of(camera, Watch.RADIUS));
		if (now.equals(old)) {
			return;
		}
		if (!(oldOwn instanceof ChunkTrackingView.Positioned before && before.center().equals(player.chunkPosition()))) {
			player.connection.send(new ClientboundSetChunkCacheCenterPacket(player.chunkPosition().x, player.chunkPosition().z));
		}
		old.forEach(pos -> {
			if (!now.contains(pos)) {
				dropChunk(player, pos);
			}
		});
		now.forEach(pos -> {
			if (!old.contains(pos)) {
				markChunkPendingToSend(player, pos);
			}
		});
		player.setChunkTrackingView(now);
	}
}
