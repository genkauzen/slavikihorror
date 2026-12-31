package ru.slaviki.horror.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import ru.slaviki.horror.intruder.Flicker;

/** Мерцание фонариков на экране: см. Flicker */
public final class Flickers {
	private static long until;

	private Flickers() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Flicker.TYPE, (payload, context) -> {
			var level = context.client().level;
			until = level == null ? 0 : level.getGameTime() + payload.ticks();
		});
	}

	/** Во сколько раз слабее сейчас лампа */
	public static float power() {
		var level = Minecraft.getInstance().level;
		if (level == null || level.getGameTime() >= until || until - level.getGameTime() > 200) {
			return 1;
		}
		return Flicker.power(level.getGameTime());
	}
}
