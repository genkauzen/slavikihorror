package ru.slaviki.horror.ride.mixin;

import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.ride.Vehicle;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MovementMixin {
	@Shadow public ServerPlayer player;

	@Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getRootVehicle()Lnet/minecraft/world/entity/Entity;"), cancellable = true)
	private void ride$check(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
		if (player.getVehicle() instanceof Vehicle v && v.getControllingPassenger() == player
				&& !v.acceptMove(packet.getX(), packet.getY(), packet.getZ())) {
			player.connection.send(new ClientboundMoveVehiclePacket(v));
			ci.cancel();
		}
	}
}
