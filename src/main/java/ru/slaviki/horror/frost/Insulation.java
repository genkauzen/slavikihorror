package ru.slaviki.horror.frost;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

import net.minecraft.server.level.ServerPlayer;

public final class Insulation {
	private static final List<ToDoubleFunction<ServerPlayer>> LAYERS = new ArrayList<>();

	/** 1 без костюма, 2 в полном комплекте. */
	public static void register(ToDoubleFunction<ServerPlayer> layer) {
		LAYERS.add(layer);
	}

	static float of(ServerPlayer player) {
		double factor = 1 + .02 * player.getArmorValue();
		for (var layer : LAYERS) {
			double value = layer.applyAsDouble(player);
			if (Double.isFinite(value)) factor *= Math.max(1, value);
		}
		return (float) factor;
	}
}
