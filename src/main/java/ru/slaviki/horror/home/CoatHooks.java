package ru.slaviki.horror.home;

import java.util.HashMap;
import java.util.Map;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.park.build.Decor;
import ru.slaviki.horror.wear.WearInit;

public final class CoatHooks {
	private static final AttachmentType<Map<String, Long>> READY = AttachmentRegistry.<Map<String, Long>>builder()
			.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).buildAndRegister(HomeInit.id("hooks"));

	private CoatHooks() {}

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			var pos = hit.getBlockPos();
			if (player.isSpectator() || hand != InteractionHand.MAIN_HAND || !level.getBlockState(pos).is(Decor.COAT)) return InteractionResult.PASS;
			if (level instanceof ServerLevel server) {
				var item = take(server, pos);
				if (item.isEmpty()) return InteractionResult.PASS;
				player.getInventory().placeItemBackInInventory(item);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.SUCCESS;
		});
	}

	public static ItemStack take(ServerLevel level, BlockPos pos) {
		if (!level.getBlockState(pos).is(Decor.COAT)) return ItemStack.EMPTY;
		var levelChunk = level.getChunkAt(pos);
		var chunk = (AttachmentTarget) levelChunk;
		var times = chunk.getAttachedOrElse(READY, Map.of());
		String key = Long.toString(pos.asLong());
		long now = level.getDayTime();
		if (times.getOrDefault(key, Long.MIN_VALUE) > now) return ItemStack.EMPTY;
		var next = new HashMap<>(times);
		next.values().removeIf(time -> time <= now);
		next.put(key, now + 72000);
		chunk.setAttached(READY, Map.copyOf(next));
		levelChunk.setUnsaved(true);
		return old(level);
	}

	static ItemStack old(ServerLevel level) {
		return new ItemStack(switch (level.random.nextInt(3)) {
			case 0 -> WearInit.OLD_HAT;
			case 1 -> WearInit.OLD_BOOTS;
			default -> WearInit.OLD_JACKET;
		});
	}
}
