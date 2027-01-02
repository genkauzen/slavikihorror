package ru.slaviki.horror.ride;

import java.util.EnumMap;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.ride.Vehicles.Kind;

final class Fleet extends SavedData {
	private record Entry(UUID id, long due, boolean key) {}
	private final EnumMap<Kind, Entry> cars = new EnumMap<>(Kind.class);

	static Fleet of(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(
				new Factory<>(Fleet::new, Fleet::load, null), "slaviki_fleet");
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Vehicle v && v.kind != Kind.SLED) of(level).register(v);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			var level = server.overworld();
			if (level.getGameTime() % 20 != 0) return;
			var fleet = of(level);
			for (var car : fleet.cars.values()) {
				if (car.due != 0 && level.getGameTime() >= car.due) {
					fleet.recover(level, level.getGameTime(), Atlas.at(level, Place.AUTOBASE));
					break;
				}
			}
		});
	}

	/** В автотестах площадок много, и машины у каждой свои */
	private static final boolean ONE = System.getProperty("fabric-api.gametest") == null;

	boolean taken(Kind kind) { return ONE && cars.containsKey(kind); }

	Vehicle find(ServerLevel level, Kind kind) {
		Entry entry = cars.get(kind);
		for (var world : level.getServer().getAllLevels()) {
			if (entry != null && world.getEntity(entry.id) instanceof Vehicle v && v.isAlive()) return world == level ? v : null;
		}
		return null;
	}

	void forget(Kind kind) {
		cars.remove(kind);
		setDirty();
	}

	void register(Vehicle v) {
		Entry old = cars.get(v.kind);
		if (old != null && !old.id.equals(v.getUUID())) {
			// Существовавшие до обновления машины оставляем в мире.
			if (!ONE) cars.put(v.kind, new Entry(v.getUUID(), 0, v.inserted()));
			else if (!v.fromSave) v.discard();
			return;
		}
		cars.put(v.kind, new Entry(v.getUUID(), 0, v.inserted()));
		setDirty();
	}

	void removed(Vehicle v, boolean killed, long now) {
		Entry old = cars.get(v.kind);
		if (old == null || !old.id.equals(v.getUUID())) return;
		if (killed) cars.remove(v.kind);
		else cars.put(v.kind, new Entry(old.id, now + 24000, v.inserted()));
		setDirty();
	}

	void recover(ServerLevel level, long now, BlockPos base) {
		for (var pair : cars.entrySet()) {
			Entry entry = pair.getValue();
			if (entry.due == 0 || now < entry.due) continue;
			Kind kind = pair.getKey();
			BlockPos pos = base.offset(kind.ordinal() * 5 - 8, 0, 0);
			level.getChunkAt(pos);
			Vehicle car = kind.type.create(level);
			car.setUUID(entry.id);
			car.setBroken(true);
			if (entry.key) car.insert();
			for (int dz : new int[]{0, 3, -3, 6, -6}) {
				BlockPos spot = pos.offset(0, 0, dz);
				while (spot.getY() < pos.getY() + 3 && !level.getBlockState(spot).getCollisionShape(level, spot).isEmpty())
					spot = spot.above();
				Vec3 at = Vec3.atBottomCenterOf(spot);
				car.moveTo(at.x, at.y, at.z, 0, 0);
				if (level.noCollision(car) && level.addFreshEntity(car)) {
					register(car);
					break;
				}
			}
		}
	}

	static Fleet load(CompoundTag tag, HolderLookup.Provider lookup) {
		Fleet data = new Fleet();
		for (Kind kind : Kind.values()) {
			var t = tag.getCompound(kind.id);
			if (t.hasUUID("Id")) data.cars.put(kind, new Entry(t.getUUID("Id"), t.getLong("Due"), t.getBoolean("Key")));
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
		cars.forEach((kind, entry) -> {
			var t = new CompoundTag();
			t.putUUID("Id", entry.id);
			t.putLong("Due", entry.due);
			t.putBoolean("Key", entry.key);
			tag.put(kind.id, t);
		});
		return tag;
	}
}
