package ru.slaviki.horror;

import net.fabricmc.api.ModInitializer;
import ru.slaviki.horror.frost.HeatSources;
import ru.slaviki.horror.frost.Insulation;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.wear.Wear;

/** Швы между частями второй главы: сами части друг о друге не знают */
public final class Seams implements ModInitializer {
	@Override
	public void onInitialize() {
		HeatSources.register(player -> player.getRootVehicle() instanceof Vehicle vehicle && vehicle.warm() ? 1 : 0);
		Insulation.register(Wear::insulation);
	}
}
