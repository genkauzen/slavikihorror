package ru.slaviki.horror.world;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;

/**
 * Ада и Края нет: история идёт в одном лесу. Портал не зажигается, старые горящие никуда не ведут, команда телепорта тоже не пускает.
 * Обратно выйти можно всегда, а кто остался там до обновления, при входе в игру окажется у своей кровати.
 */
public final class Sealed {
	private static final Map<UUID, Long> TOLD = new ConcurrentHashMap<>();

	private Sealed() {
	}

	public static boolean closed(ResourceKey<Level> where) {
		return where == Level.NETHER || where == Level.END;
	}

	public static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!player.getItemInHand(hand).is(Items.ENDER_EYE) || !level.getBlockState(hit.getBlockPos()).is(Blocks.END_PORTAL_FRAME)) {
				return InteractionResult.PASS;
			}
			tell(player);
			return InteractionResult.FAIL;
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> home(handler.player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TOLD.remove(handler.player.getUUID()));
	}

	/** Вернуть того, кто застрял там до обновления */
	public static void home(ServerPlayer player) {
		if (closed(player.getRespawnDimension())) {
			player.setRespawnPosition(Level.OVERWORLD, null, 0, false, false);
		}
		if (closed(player.level().dimension())) {
			player.changeDimension(player.findRespawnPositionAndUseSpawnBlock(false, DimensionTransition.DO_NOTHING));
		}
	}

	/** Объяснить один раз, а не каждый тик внутри портала */
	public static void tell(Entity who) {
		if (!(who instanceof ServerPlayer player)) {
			return;
		}
		long now = player.serverLevel().getGameTime();
		Long last = TOLD.get(player.getUUID());
		if (last == null || now - last > 100 || now < last) {
			TOLD.put(player.getUUID(), now);
			player.displayClientMessage(Component.translatable("message.slavikihorror.sealed"), true);
		}
	}

	public static void tellNear(ServerLevel level, BlockPos pos) {
		level.players().stream().filter(p -> p.blockPosition().closerThan(pos, 10)).forEach(Sealed::tell);
	}
}
