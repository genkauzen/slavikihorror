package ru.slaviki.horror.gear;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.world.level.saveddata.SavedData.Factory;

/** Память мира о снаряжении: чьи планшеты, где камеры и метки, какие есть кассеты. Живёт и тогда, когда чанки выгружены. */
public final class GearState extends SavedData {
	/** Камера в списке планшета. Одна камера бывает сразу у нескольких: у каждого своя запись, заряд и поворот во всех общие. */
	public static final class Cam {
		public final GlobalPos pos;
		public float yaw;
		public boolean light;
		public float pitch;
		public long emptyAt;
		/** Когда последний раз подала сигнал, 0 - никогда */
		public long alarmAt;
		/** Добавлена вторым планшетом: номер на самой камере остаётся от первого */
		public boolean guest;
		/** Имя от игроков, пусто - не называли */
		public String name = "";
		public CamSpot spot = CamSpot.UNKNOWN;

		Cam(GlobalPos pos) {
			this.pos = pos;
		}

		public boolean works(long now) {
			return emptyAt > now;
		}

		public float part(long now) {
			return Math.clamp((float)(this.emptyAt - now) / 288000.0F, 0.0F, 1.0F);
		}
	}

	public static final class Tablet {
		public final UUID id;
		/** null - ещё ничей */
		public UUID owner;
		public String ownerName = "";
		/** Когда привязка снимется, 0 - хозяин жив */
		public long unlockAt;
		public final List<Cam> cams = new ArrayList<>();
		public long alarmAt;
		/** Когда и какая камера пискнет ни на что. Живёт до выхода из мира, 0 - не будет */
		long ghostAt;
		int ghostCam;

		Tablet(UUID id) {
			this.id = id;
		}

		/** Под каким номером с нуля здесь эта камера, -1 - её нет */
		public int index(GlobalPos pos) {
			for (int i = 0; i < cams.size(); i++) {
				if (cams.get(i).pos.equals(pos)) {
					return i;
				}
			}
			return -1;
		}
	}

	public record Marker(GlobalPos pos, String name, int color, long emptyAt) {
	}

	/** Метаданные записи в архиве мира (для вкладки «Записи» настенного монитора) */
	public record TapeEntry(UUID id, String who, long day, int clock, boolean death, boolean hasAudio, int seconds) {
	}

	private final Map<UUID, Tablet> tablets = new LinkedHashMap<>();
	private final Map<GlobalPos, Marker> markers = new LinkedHashMap<>();
	/** Кассеты от старой к новой */
	public final List<UUID> tapes = new ArrayList<>();
	public final Map<UUID, TapeEntry> tapeMeta = new LinkedHashMap<>();
	/** По нему клиент отличает карты разных миров */
	private UUID world = UUID.randomUUID();

	public static GearState of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(GearState::new, GearState::load, null), "slaviki_gear");
	}

	public UUID world() {
		return world;
	}

	public Collection<Tablet> tablets() {
		return tablets.values();
	}

	public Collection<Marker> markers() {
		return markers.values();
	}

	/** Планшет по номеру с предмета; привязка умершего хозяина снимается здесь же */
	public Tablet tablet(UUID id, long now) {
		Tablet tablet = tablets.computeIfAbsent(id, Tablet::new);
		if (tablet.unlockAt > 0 && now >= tablet.unlockAt) {
			tablet.owner = null;
			tablet.ownerName = "";
			tablet.unlockAt = 0;
			setDirty();
		}
		return tablet;
	}

	/** У кого эта камера в списке */
	public List<Tablet> holders(GlobalPos pos) {
		return tablets.values().stream().filter(tablet -> tablet.index(pos) >= 0).toList();
	}

	/** Чей номер камера носит на себе. Первый хозяин убрал её у себя - номер переходит к следующему. null - ничья */
	public Tablet home(GlobalPos pos) {
		List<Tablet> holders = holders(pos);
		for (Tablet tablet : holders) {
			if (!tablet.cams.get(tablet.index(pos)).guest) {
				return tablet;
			}
		}
		if (holders.isEmpty()) {
			return null;
		}
		Tablet next = holders.getFirst();
		next.cams.get(next.index(pos)).guest = false;
		setDirty();
		return next;
	}

	/** Камеру поставили, повернули или зарядили */
	public void update(TripodEntity camera) {
		for (Tablet tablet : holders(camera.where())) {
			Cam cam = tablet.cams.get(tablet.index(camera.where()));
			cam.yaw = camera.yaw();
			cam.light = camera.light();
			cam.pitch = camera.pitch();
			cam.emptyAt = camera.emptyAt();
			setDirty();
		}
	}

	/** Что вокруг камеры, знает только загруженный чанк; на планшетах это живёт и дальше */
	void spot(GlobalPos pos, CamSpot spot) {
		for (Tablet tablet : holders(pos)) {
			Cam cam = tablet.cams.get(tablet.index(pos));
			if (!spot.equals(cam.spot)) {
				cam.spot = spot;
				setDirty();
				MonitorEntity.LOADED.forEach(monitor -> monitor.rename(cam));
			}
		}
	}

	/** Имя у камеры одно на всех, кто ей пользуется */
	void name(GlobalPos pos, String name) {
		for (Tablet tablet : holders(pos)) {
			Cam cam = tablet.cams.get(tablet.index(pos));
			cam.name = name;
			setDirty();
			MonitorEntity.LOADED.forEach(monitor -> monitor.rename(cam));
		}
	}

	public int watching(GlobalPos sensor, long now) {
		return (int)this.tablets
			.values()
			.stream()
			.flatMap(tablet -> tablet.cams.stream())
			.filter(cam -> cam.works(now) && cam.pos.dimension() == sensor.dimension() && cam.pos.pos().closerThan(sensor.pos(), 96.0))
			.map(cam -> cam.pos)
			.distinct()
			.count();
	}

	/** Камеры больше нет: пропадает у всех */
	public void removeCamera(GlobalPos pos) {
		for (Tablet tablet : tablets.values()) {
			if (tablet.cams.removeIf(cam -> cam.pos.equals(pos))) {
				setDirty();
			}
		}
	}

	public void putMarker(MarkerEntity marker) {
		markers.put(marker.where(), new Marker(marker.where(), marker.name(), marker.color().rgb, marker.emptyAt()));
		setDirty();
	}

	public void removeMarker(GlobalPos pos) {
		if (markers.remove(pos) != null) {
			setDirty();
		}
	}

	public void recordTape(TapeEntry entry) {
		tapeMeta.put(entry.id, entry);
		setDirty();
	}

	public void pruneTapeMeta() {
		if (tapeMeta.keySet().retainAll(tapes)) {
			setDirty();
		}
	}

	/** Последние записи мира (новые сверху). Для старых UUID без метаданных подставляется заглушка. */
	public List<TapeEntry> recentTapes(int limit) {
		List<TapeEntry> out = new ArrayList<>(Math.min(limit, tapes.size()));
		for (int i = tapes.size() - 1; i >= 0 && out.size() < limit; i--) {
			UUID id = tapes.get(i);
			TapeEntry meta = tapeMeta.get(id);
			out.add(meta != null ? meta : new TapeEntry(id, "?", 1, 0, false, false, 15));
		}
		return out;
	}

	private static void write(CompoundTag tag, GlobalPos pos) {
		tag.putString("dim", pos.dimension().location().toString());
		tag.putLong("pos", pos.pos().asLong());
	}

	private static GlobalPos readPos(CompoundTag tag) {
		return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("dim"))), BlockPos.of(tag.getLong("pos")));
	}

	private static Cam readCam(CompoundTag from) {
		Cam cam = new Cam(readPos(from));
		cam.yaw = from.getFloat("yaw");
		cam.light = from.getBoolean("light");
		cam.pitch = from.getFloat("pitch");
		cam.emptyAt = from.getLong("empty");
		cam.alarmAt = from.getLong("alarm");
		cam.name = from.getString("name");
		cam.spot = new CamSpot(from.getString("kind"), from.getString("site"), from.getInt("height"));
		return cam;
	}

	@Override
	public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
		root.putUUID("world", world);
		ListTag list = new ListTag();
		for (Tablet tablet : tablets.values()) {
			CompoundTag tag = new CompoundTag();
			tag.putUUID("id", tablet.id);
			if (tablet.owner != null) {
				tag.putUUID("owner", tablet.owner);
				tag.putString("name", tablet.ownerName);
			}
			tag.putLong("unlock", tablet.unlockAt);
			tag.putLong("alarm", tablet.alarmAt);
			// общие лежат отдельно, со своим местом в списке: сборка 1.0 читает "cams" как раньше, а про общие просто не знает
			ListTag cams = new ListTag(), guests = new ListTag();
			for (int i = 0; i < tablet.cams.size(); i++) {
				Cam cam = tablet.cams.get(i);
				CompoundTag one = new CompoundTag();
				write(one, cam.pos);
				one.putFloat("yaw", cam.yaw);
				if (cam.light) {
					one.putBoolean("light", true);
				}
				one.putFloat("pitch", cam.pitch);
				one.putLong("empty", cam.emptyAt);
				one.putLong("alarm", cam.alarmAt);
				if (!cam.name.isEmpty()) {
					one.putString("name", cam.name);
				}
				if (!cam.spot.equals(CamSpot.UNKNOWN)) {
					one.putString("kind", cam.spot.kind());
					one.putString("site", cam.spot.site());
					one.putInt("height", cam.spot.height());
				}
				if (cam.guest) {
					one.putInt("slot", i);
					guests.add(one);
				} else {
					cams.add(one);
				}
			}
			tag.put("cams", cams);
			if (!guests.isEmpty()) {
				tag.put("guests", guests);
			}
			list.add(tag);
		}
		root.put("tablets", list);
		ListTag marks = new ListTag();
		for (Marker marker : markers.values()) {
			CompoundTag tag = new CompoundTag();
			write(tag, marker.pos);
			tag.putString("name", marker.name);
			tag.putInt("color", marker.color);
			tag.putLong("empty", marker.emptyAt);
			marks.add(tag);
		}
		root.put("markers", marks);
		ListTag reels = new ListTag();
		for (UUID tape : tapes) {
			CompoundTag tag = new CompoundTag();
			tag.putUUID("id", tape);
			reels.add(tag);
		}
		root.put("tapes", reels);
		ListTag metas = new ListTag();
		for (TapeEntry entry : tapeMeta.values()) {
			CompoundTag tag = new CompoundTag();
			tag.putUUID("id", entry.id);
			tag.putString("who", entry.who);
			tag.putLong("day", entry.day);
			tag.putInt("clock", entry.clock);
			tag.putBoolean("death", entry.death);
			tag.putBoolean("audio", entry.hasAudio);
			tag.putInt("sec", entry.seconds);
			metas.add(tag);
		}
		if (!metas.isEmpty()) {
			root.put("tape_meta", metas);
		}
		return root;
	}

	public static GearState load(CompoundTag root, HolderLookup.Provider registries) {
		GearState state = new GearState();
		state.world = root.hasUUID("world") ? root.getUUID("world") : state.world;
		for (Tag entry : root.getList("tablets", Tag.TAG_COMPOUND)) {
			CompoundTag tag = (CompoundTag) entry;
			Tablet tablet = new Tablet(tag.getUUID("id"));
			if (tag.hasUUID("owner")) {
				tablet.owner = tag.getUUID("owner");
				tablet.ownerName = tag.getString("name");
			}
			tablet.unlockAt = tag.getLong("unlock");
			tablet.alarmAt = tag.getLong("alarm");
			for (Tag one : tag.getList("cams", Tag.TAG_COMPOUND)) {
				tablet.cams.add(readCam((CompoundTag) one));
			}
			for (Tag one : tag.getList("guests", Tag.TAG_COMPOUND)) {      // записаны по возрастанию места, поэтому встают туда же
				Cam cam = readCam((CompoundTag) one);
				cam.guest = true;
				tablet.cams.add(Math.clamp(((CompoundTag) one).getInt("slot"), 0, tablet.cams.size()), cam);
			}
			state.tablets.put(tablet.id, tablet);
		}
		for (Tag entry : root.getList("markers", Tag.TAG_COMPOUND)) {
			CompoundTag tag = (CompoundTag) entry;
			GlobalPos pos = readPos(tag);
			state.markers.put(pos, new Marker(pos, tag.getString("name"), tag.getInt("color"), tag.getLong("empty")));
		}
		for (Tag entry : root.getList("tapes", Tag.TAG_COMPOUND)) {
			state.tapes.add(((CompoundTag) entry).getUUID("id"));
		}
		for (Tag entry : root.getList("tape_meta", Tag.TAG_COMPOUND)) {
			CompoundTag tag = (CompoundTag) entry;
			UUID id = tag.getUUID("id");
			state.tapeMeta.put(id, new TapeEntry(id, tag.getString("who"), tag.getLong("day"), tag.getInt("clock"),
					tag.getBoolean("death"), tag.getBoolean("audio"), tag.getInt("sec")));
		}
		return state;
	}
}
