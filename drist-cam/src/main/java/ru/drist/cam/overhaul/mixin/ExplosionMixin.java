package ru.drist.cam.overhaul.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.drist.cam.overhaul.DristCamMod;

@Mixin(ClientPacketListener.class)
public abstract class ExplosionMixin {
	@Inject(method = "handleExplosion", at = @At("TAIL"))
	private void dristcam$explosion(ClientboundExplodePacket packet, CallbackInfo ci) {
		DristCamMod.explosion(new Vec3(packet.getX(), packet.getY(), packet.getZ()), packet.getPower());
	}
}
