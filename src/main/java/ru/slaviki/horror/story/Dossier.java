package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import net.minecraft.server.level.ServerLevel;
import ru.slaviki.horror.story.build.PlacePiece;

/** Где группа уже была. Лежит внутри истории необязательным разделом: старые миры открываются без него. */
public final class Dossier {
	/** Больше на листе не поместится, дальние подождут */
	private static final int SHOWN = 24, KEPT = 200;
	/** Одно и то же место: карта и вышка указывают на него с точностью до двора */
	private static final int SAME = 48;

	/** Его вышки нет нарочно, как и на карте участка: по этому её и узнают */
	public static final List<String> KINDS = Stream.concat(Sites.ALL.stream(), Sites.NOOKS.stream()).filter(kind -> !kind.equals(Sites.HIS)).toList();
	/** Одна постройка маршрута отвечает за все четыре места */
	private static final List<String> SETS = KINDS.stream().map(Sites::set).distinct().toList();

	public record Place(String kind, int x, int z) {
		boolean same(Place other) {
			return kind.equals(other.kind) && Math.hypot(x - other.x, z - other.z) < SAME;
		}
	}

	private final Set<Place> been = new LinkedHashSet<>();
	/** Места, о которых узнали с настенных карт, терминала или вышек. Сохраняется в NBT "Heard". */
	private final Set<Place> heard = new LinkedHashSet<>();

	/** Раз в секунду на человека. true - место новое. */
	boolean look(ServerLevel level, BlockPos pos) {
		boolean fresh = false;
		if (ru.slaviki.horror.park.Atlas.live(level, pos)) {
			for (String set : SETS) {
				PlacePiece piece = Sites.piece(level, pos, set);
				fresh |= piece != null && KINDS.contains(piece.kind) && add(new Place(piece.kind, piece.origin.getX(), piece.origin.getZ()));
			}
		}
		return fresh;
	}

	public boolean add(Place place) {
		return been.size() < KEPT && been.stream().noneMatch(place::same) && been.add(place);
	}

	public boolean hear(Place place) {
		return KINDS.contains(place.kind) && heard.size() < KEPT && heard.stream().noneMatch(place::same) && heard.add(place);
	}

	public boolean hearAll(List<ParkMap.Mark> marks) {
		boolean changed = false;
		for (ParkMap.Mark mark : marks) {
			String kind = mark.name().substring(mark.name().lastIndexOf('.') + 1);
			changed |= hear(new Place(kind, mark.x(), mark.z()));
		}
		return changed;
	}

	public Set<Place> been() {
		return java.util.Collections.unmodifiableSet(been);
	}

	public Set<Place> heard() {
		return java.util.Collections.unmodifiableSet(heard);
	}

	public boolean knows(String kind) {
		return been.stream().anyMatch(p -> p.kind.equals(kind)) || heard.stream().anyMatch(p -> p.kind.equals(kind));
	}

	/** Для журнала: ближние сначала. Были - Seen, только слышали или видели на карте - без него. */
	ListTag view(ServerLevel level, Story story, BlockPos here) {
		List<Place> known = new ArrayList<>(heard);
		for (ParkMap.Mark mark : ParkMap.known(level)) {
			Place p = new Place(mark.name().substring(mark.name().lastIndexOf('.') + 1), mark.x(), mark.z());
			if (known.stream().noneMatch(p::same)) {
				known.add(p);
			}
		}
		// мир старше этого раздела: вышки с приборами известны
		Towers.of(level).all().forEach(tower -> {
			Place p = new Place(Sites.TOWERS, tower.at().getX(), tower.at().getZ());
			if (known.stream().noneMatch(p::same)) {
				known.add(p);
			}
		});
		List<Place> all = new ArrayList<>(been);
		for (Place place : known) {
			if (all.stream().noneMatch(place::same)) {
				all.add(place);
			}
		}
		all.sort(Comparator.comparingDouble(place -> far(place, here)));
		ListTag list = new ListTag();
		for (Place place : all.subList(0, Math.min(SHOWN, all.size()))) {
			CompoundTag tag = write(place);
			tag.putBoolean("Seen", been.contains(place));
			tag.putInt("Way", Sites.way(here, new BlockPos(place.x, 0, place.z)));
			tag.putInt("Far", (int) Math.round(far(place, here) / 25) * 25);
			list.add(tag);
		}
		return list;
	}

	private static double far(Place place, BlockPos from) {
		return Math.hypot(place.x - from.getX(), place.z - from.getZ());
	}

	private static CompoundTag write(Place place) {
		CompoundTag tag = new CompoundTag();
		tag.putString("Kind", place.kind);
		tag.putInt("X", place.x);
		tag.putInt("Z", place.z);
		return tag;
	}

	ListTag save() {
		ListTag list = new ListTag();
		been.forEach(place -> list.add(write(place)));
		return list;
	}

	ListTag saveHeard() {
		ListTag list = new ListTag();
		heard.forEach(place -> list.add(write(place)));
		return list;
	}

	void load(ListTag list) {
		for (int i = 0; i < list.size(); i++) {
			CompoundTag tag = list.getCompound(i);
			if (KINDS.contains(tag.getString("Kind"))) {
				add(new Place(tag.getString("Kind"), tag.getInt("X"), tag.getInt("Z")));
			}
		}
	}

	void loadHeard(ListTag list) {
		for (int i = 0; i < list.size(); i++) {
			CompoundTag tag = list.getCompound(i);
			if (KINDS.contains(tag.getString("Kind"))) {
				hear(new Place(tag.getString("Kind"), tag.getInt("X"), tag.getInt("Z")));
			}
		}
	}

}
