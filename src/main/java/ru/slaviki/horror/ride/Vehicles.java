package ru.slaviki.horror.ride;

import java.util.Comparator;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Vehicles {
	public enum Kind {
		BURAN(2, 11, 1.35f, 1.2f), TAIGA(1, 14, 1.25f, 1.2f),
		PLOW(2, 8, 2.5f, 2.65f), ROVER(4, 7, 2.4f, 2.5f), SLED(1, 0, 1.25f, .85f);

		public final int seats, speed;
		public final String id;
		public final EntityType<Vehicle> type;

		Kind(int seats, int speed, float width, float height) {
			this.seats = seats;
			this.speed = speed;
			id = name().toLowerCase(Locale.ROOT);
			type = Registry.register(BuiltInRegistries.ENTITY_TYPE, RideInit.id(id),
					EntityType.Builder.<Vehicle>of((t, l) -> new Vehicle(t, l, this), MobCategory.MISC)
							.sized(width, height).clientTrackingRange(10).updateInterval(1).build(RideInit.id(id).toString()));
		}

		public boolean cab() {
			return this == PLOW || this == ROVER;
		}

		public static Kind find(String name) {
			for (Kind k : values()) if (k.id.equals(name)) return k;
			return null;
		}
	}

	public static Vehicle nearest(Level level, BlockPos pos, double radius) {
		return nearest(level, pos.getCenter(), radius);
	}

	public static Vehicle nearest(Level level, Vec3 pos, double radius) {
		return level.getEntitiesOfClass(Vehicle.class, new AABB(pos, pos).inflate(radius),
				v -> v.distanceToSqr(pos) <= radius * radius).stream()
				.min(Comparator.comparingDouble(v -> v.distanceToSqr(pos))).orElse(null);
	}

	public static Vehicle spawn(ServerLevel level, String kind, BlockPos pos, float yaw, boolean broken, double fuel, boolean withKey) {
		return spawn(level, Kind.find(kind), Vec3.atBottomCenterOf(pos), yaw, broken, fuel, withKey);
	}

	public static Vehicle spawn(ServerLevel level, Kind kind, BlockPos pos, float yaw, boolean broken, double fuel, boolean withKey) {
		return spawn(level, kind, Vec3.atBottomCenterOf(pos), yaw, broken, fuel, withKey);
	}

	public static Vehicle spawn(ServerLevel level, Kind kind, Vec3 pos, float yaw, boolean broken, double fuel, boolean withKey) {
		if (kind == null) return null;
		if (kind != Kind.SLED && Fleet.of(level).taken(kind)) {
			// машина этого вида в мире одна: пустую пригоняем, занятую не отбираем, а пропавшую из виду заменяем новой
			Vehicle old = Fleet.of(level).find(level, kind);
			if (old != null && old.isVehicle()) return null;
			if (old != null) {
				old.teleportTo(pos.x, pos.y, pos.z);
				old.setYRot(yaw);
				if (broken) old.setBroken(true);
				old.setFuel(Math.max(old.fuel(), fuel));
				if (withKey) old.insert();
				return old;
			}
			Fleet.of(level).forget(kind);
		}
		Vehicle v = new Vehicle(kind.type, level, kind);
		v.moveTo(pos.x, pos.y, pos.z, yaw, 0);
		if (kind != Kind.SLED) {
			v.setBroken(broken);
			v.setFuel(fuel);
			if (withKey) v.insert();
		}
		if (!level.addFreshEntity(v) || v.isRemoved()) return null;
		if (kind != Kind.SLED) Fleet.of(level).register(v);
		return v;
	}

	static Item kit(Kind kind) {
		return new Item(new Item.Properties().stacksTo(1)) {
			@Override
			public InteractionResult useOn(UseOnContext ctx) {
				var player = ctx.getPlayer();
				if (player == null || !player.getAbilities().mayBuild) return InteractionResult.FAIL;
				Vec3 pos = ctx.getClickLocation();
				var level = ctx.getLevel();
				if (!level.noCollision(kind.type.getDimensions().makeBoundingBox(pos))) return InteractionResult.FAIL;
				if (level instanceof ServerLevel server) {
					Vehicle v = spawn(server, kind, pos, player.getYRot(), false, 0, false);
					if (v == null) return InteractionResult.FAIL;
					if (kind != Kind.SLED) player.getInventory().placeItemBackInInventory(v.key());
					ctx.getItemInHand().consume(1, player);
				}
				return InteractionResult.sidedSuccess(level.isClientSide);
			}
		};
	}
}
