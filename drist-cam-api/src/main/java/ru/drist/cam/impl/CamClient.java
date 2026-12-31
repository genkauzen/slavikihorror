package ru.drist.cam.impl;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import ru.drist.cam.api.DristCam;

public class CamClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(ShakePayload.TYPE, (shake, context) ->
				DristCam.shakeAt(shake.pos(), shake.strength(), shake.radius(), shake.seconds()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(CameraMixer::reset));
	}
}
