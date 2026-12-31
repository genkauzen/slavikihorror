package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.home.client.HomeClient;
import ru.slaviki.horror.home.client.WardrobeClient;

@Mixin(Entity.class)
public abstract class EntityHomeMixin {
	/** В сцене мышь не слушается */
	@Inject(method = "turn", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$frozen(double yaw, double pitch, CallbackInfo ci) {
		if ((Object) this instanceof LocalPlayer && HomeClient.scene()) {
			ci.cancel();
		}
	}

	/** Держишь дверцу - мышь тянет её, камера поворачивается слабее */
	@ModifyVariable(method = "turn", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double slavikiHome$dragYaw(double yaw) {
		return (Object) this instanceof LocalPlayer ? WardrobeClient.turn(yaw, false) : yaw;
	}

	@ModifyVariable(method = "turn", at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private double slavikiHome$dragPitch(double pitch) {
		return (Object) this instanceof LocalPlayer ? WardrobeClient.turn(pitch, true) : pitch;
	}
}
