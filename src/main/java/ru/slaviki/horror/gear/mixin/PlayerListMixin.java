package ru.slaviki.horror.gear.mixin;

import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.gear.Watch;

/** Звуки у камеры слышит и тот, кто в неё смотрит */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	@Inject(method = "broadcast", at = @At("TAIL"))
	private void slaviki$camera(Player except, double x, double y, double z, double radius, ResourceKey<Level> dimension, Packet<?> packet, CallbackInfo ci) {
		Watch.relay(except, x, y, z, radius, dimension, packet);
	}
}
