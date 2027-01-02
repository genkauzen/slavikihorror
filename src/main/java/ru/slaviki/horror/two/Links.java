package ru.slaviki.horror.two;

import java.util.Comparator;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import ru.slaviki.horror.ride.Pumps;
import ru.slaviki.horror.ride.RideInit;
import ru.slaviki.horror.ride.Unlocks;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.ride.Vehicles;

/** Единственная дверь сюжета к технике (пакет ride) */
public final class Links {
	private Links() {
	}

	/** Машины есть в сборке */
	public static boolean ready() {
		return true;
	}

	/** kind: buran, taiga, plow, rover, sled */
	public static Entity spawn(ServerLevel level, String kind, BlockPos pos, float yaw, boolean broken, double fuel, boolean withKey) {
		return Vehicles.spawn(level, kind, pos, yaw, broken, fuel, withKey);
	}

	/** Машина, которую дело поставило само; null - её сейчас нет в загруженной земле */
	public static Entity find(ServerLevel level, UUID id) {
		return level.getEntity(id) instanceof Vehicle car ? car : null;
	}

	/** Ближайшая машина этого вида */
	public static Entity nearest(Level level, BlockPos pos, double radius, String kind) {
		return level.getEntitiesOfClass(Vehicle.class, new AABB(pos).inflate(radius), car -> car.kind.id.equals(kind)).stream()
				.min(Comparator.comparingDouble(car -> car.distanceToSqr(pos.getCenter()))).orElse(null);
	}

	public static boolean car(Entity entity) {
		return entity instanceof Vehicle;
	}

	public static boolean engine(Entity car) {
		return car instanceof Vehicle vehicle && vehicle.engine();
	}

	public static boolean lacks(Entity car, String part) {
		return car instanceof Vehicle vehicle && vehicle.lacks(part);
	}

	public static boolean inserted(Entity car) {
		return car instanceof Vehicle vehicle && vehicle.inserted();
	}

	public static boolean broken(Entity car) {
		return car instanceof Vehicle vehicle && vehicle.broken();
	}

	public static float fuel(Entity car) {
		return car instanceof Vehicle vehicle ? vehicle.fuel() : 0;
	}

	public static void stall(Entity car) {
		if (car instanceof Vehicle vehicle) {
			vehicle.stall();
		}
	}

	/** Ключ именно от этой машины */
	public static ItemStack key(Entity car) {
		return car instanceof Vehicle vehicle ? vehicle.key() : ItemStack.EMPTY;
	}

	/** plug, hose, belt, canister */
	public static ItemStack item(String name) {
		return new ItemStack(RideInit.ITEMS.get(name));
	}

	/** Поставить рабочую колонку с запасом бензина */
	public static boolean pump(ServerLevel level, BlockPos pos, double litres) {
		if (!level.getBlockState(pos).is(Pumps.BLOCK)) {
			level.setBlockAndUpdate(pos, Pumps.BLOCK.defaultBlockState());
		}
		Pumps.fill(level, pos, litres);
		return true;
	}

	/** Открыть чертёж */
	public static void unlock(MinecraftServer server, String name) {
		Unlocks.open(server, name);
	}
}
