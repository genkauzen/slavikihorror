package ru.slaviki.horror.hide.mixin.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.hide.HideInit;
import ru.slaviki.horror.ride.Vehicle;

@Mixin(KeyboardInput.class)
abstract class KeysMixin extends Input {
	@Unique private boolean hide$using;
	@Unique private int hide$sent, hide$held, hide$last;

	@Inject(method = "tick", at = @At("TAIL"))
	private void hide$keys(boolean slow, float factor, CallbackInfo ci) {
		var mc = Minecraft.getInstance();
		var p = mc.player;
		if (p == null) return;
		int kind = HideInit.pose(p);
		if (kind != hide$last) {
			hide$last = kind;
			p.refreshDimensions();
		}
		boolean use = mc.options.keyUse.isDown();
		boolean bed = ru.slaviki.horror.home.HomeHiding.kind(p) != ru.slaviki.horror.home.HomeNet.NONE;
		if (bed && use && !hide$using && HideInit.bare(p) && ClientPlayNetworking.canSend(HideInit.Keys.TYPE)) ClientPlayNetworking.send(new HideInit.Keys(4));
		if (kind > 0 && kind != HideInit.CAB) {
			if (use && !hide$using && HideInit.bare(p) && ClientPlayNetworking.canSend(HideInit.Keys.TYPE)) ClientPlayNetworking.send(new HideInit.Keys(4));
			forwardImpulse = leftImpulse = 0;
			up = down = left = right = jumping = false;
		}
		hide$using = use;
		// Короткое нажатие высаживает при отпускании, длинное оставляет в кабине.
		if (p.getVehicle() instanceof Vehicle car && car.kind.cab()) {
			if (shiftKeyDown) {
				hide$held++;
				shiftKeyDown = false;
			} else {
				shiftKeyDown = hide$held > 0 && hide$held < 5;
				hide$held = 0;
			}
		} else hide$held = 0;
		int bits = (mc.options.keySprint.isDown() ? 1 : 0) | (hide$held >= 5 ? 2 : 0);
		if (bits != hide$sent && ClientPlayNetworking.canSend(HideInit.Keys.TYPE)) {
			ClientPlayNetworking.send(new HideInit.Keys(bits));
			hide$sent = bits;
		}
	}
}
