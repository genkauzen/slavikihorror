package ru.slaviki.horror.gear.mixin.client;

import java.util.function.Consumer;

import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.gear.client.CameraChunks;

/**
 * Чанки у далёкой камеры живут во втором таком же хранилище с центром у неё. Это обычный ClientChunkCache,
 * поэтому хуки чужих модов (Sodium) на загрузку и выгрузку срабатывают и для него.
 */
@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin implements CameraChunks {
	@Shadow
	@Final
	ClientLevel level;

	@Shadow
	private static int calculateStorageRange(int viewDistance) {
		throw new AssertionError();
	}

	@Unique
	private volatile ClientChunkCache slaviki$camera;
	@Unique
	private ChunkPos slaviki$cameraCenter;
	@Unique
	private int slaviki$cameraRange;
	@Unique
	private int slaviki$x;
	@Unique
	private int slaviki$z;
	@Unique
	private int slaviki$range;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void slaviki$size(ClientLevel level, int viewDistance, CallbackInfo ci) {
		slaviki$range = calculateStorageRange(viewDistance);
	}

	@Inject(method = "updateViewRadius", at = @At("TAIL"))
	private void slaviki$resize(int viewDistance, CallbackInfo ci) {
		slaviki$range = calculateStorageRange(viewDistance);
	}

	@Inject(method = "updateViewCenter", at = @At("TAIL"))
	private void slaviki$move(int x, int z, CallbackInfo ci) {
		slaviki$x = x;
		slaviki$z = z;
	}

	@Override
	public void slaviki$openCamera(ChunkPos center, int radius) {
		slaviki$closeCamera();
		ClientChunkCache camera = new ClientChunkCache(level, radius);
		camera.updateViewCenter(center.x, center.z);
		slaviki$cameraCenter = center;
		slaviki$cameraRange = calculateStorageRange(radius);
		slaviki$camera = camera;
	}

	@Override
	public void slaviki$closeCamera() {
		ClientChunkCache old = slaviki$camera;
		if (old != null) {
			ChunkPos.rangeClosed(slaviki$cameraCenter, slaviki$cameraRange).forEach(old::drop);
			slaviki$camera = null;
		}
	}

	@Inject(method = "replaceWithPacketData", at = @At("HEAD"), cancellable = true)
	private void slaviki$receive(int x, int z, FriendlyByteBuf data, CompoundTag heightmaps, Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> blockEntities,
			CallbackInfoReturnable<LevelChunk> cir) {
		if (slaviki$camera != null && Math.max(Math.abs(x - slaviki$x), Math.abs(z - slaviki$z)) > slaviki$range
				&& slaviki$cameraCenter.getChessboardDistance(new ChunkPos(x, z)) <= slaviki$cameraRange) {
			cir.setReturnValue(slaviki$camera.replaceWithPacketData(x, z, data, heightmaps, blockEntities));
		}
	}

	@Inject(method = "drop", at = @At("HEAD"))
	private void slaviki$drop(ChunkPos pos, CallbackInfo ci) {
		if (slaviki$camera != null) {
			slaviki$camera.drop(pos);
		}
	}

	@Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/LevelChunk;", at = @At("RETURN"), cancellable = true)
	private void slaviki$find(int x, int z, ChunkStatus status, boolean orEmpty, CallbackInfoReturnable<LevelChunk> cir) {
		ClientChunkCache camera = slaviki$camera;
		if (camera != null && (cir.getReturnValue() == null || cir.getReturnValue() instanceof EmptyLevelChunk)) {
			LevelChunk chunk = camera.getChunk(x, z, status, false);
			if (chunk != null) {
				cir.setReturnValue(chunk);
			}
		}
	}
}
