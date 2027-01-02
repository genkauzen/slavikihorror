package ru.slaviki.horror;

import net.fabricmc.api.ModInitializer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.frost.Frosts;
import ru.slaviki.horror.frost.HeatSources;
import ru.slaviki.horror.frost.Insulation;
import ru.slaviki.horror.intruder.Wheels;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.ride.Vehicles;
import ru.slaviki.horror.wear.Wear;

/** Швы между частями второй главы: сами части друг о друге не знают */
public final class Seams implements ModInitializer {
	@Override
	public void onInitialize() {
		HeatSources.register(player -> player.getRootVehicle() instanceof Vehicle vehicle && vehicle.warm() ? 1 : 0);
		Insulation.register(Wear::insulation);
		Wheels.set(new Wheels.Source() {
			@Override
			public Wheels.Car read(Entity entity) {
				return entity instanceof Vehicle v && v.kind != Vehicles.Kind.SLED ? new Wheels.Car(v, v.kind.id, v.kind.seats, v.kind.cab(), v.inserted(), v.engine(), v.lights(), v.fuel()) : null;
			}

			@Override
			public ItemStack takeKey(Entity entity) {
				return ((Vehicle) entity).takeKey();
			}

			@Override
			public void fuel(Entity entity, double litres) {
				((Vehicle) entity).setFuel(litres);
			}

			@Override
			public boolean deadly(ServerLevel level) {
				return Frosts.deadly(level);
			}
		});
	}
}
