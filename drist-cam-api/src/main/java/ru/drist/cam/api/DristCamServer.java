package ru.drist.cam.api;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import ru.drist.cam.impl.ShakePayload;

/** Для серверной логики: одна тряска для всех, кто рядом. Игроков без мода пропускает. */
public final class DristCamServer {
	private DristCamServer() {
	}

	public static void shake(ServerLevel level, Vec3 pos, float strength, float radius, float seconds) {
		ShakePayload payload = new ShakePayload(pos, strength, radius, seconds);
		for (var player : PlayerLookup.around(level, pos, radius)) {
			if (ServerPlayNetworking.canSend(player, ShakePayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}
}
