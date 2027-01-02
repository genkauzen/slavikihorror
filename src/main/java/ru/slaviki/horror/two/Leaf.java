package ru.slaviki.horror.two;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import ru.slaviki.horror.park.Place;

/**
 * Лист второй главы: чей он, на какой бумаге и где лежит. place = null - его приносит дело.
 * Тексты leaf.slaviki_two.ИМЯ и то же с .text, бумага textures/gui/paper/ВИД.png.
 */
public record Leaf(String id, String paper, Place place, String kind, String mark, int x, int y, int z) {
	private static Leaf told(String id, String paper) {
		return new Leaf(id, paper, null, null, null, 0, 0, 0);
	}

	private static Leaf lies(String id, String paper, Place place, String kind, int x, int y, int z) {
		return new Leaf(id, paper, place, kind, null, x, y, z);
	}

	private static Leaf mark(String id, String paper, Place place, String kind, String mark) {
		return new Leaf(id, paper, place, kind, mark, 0, 0, 0);
	}

	/** По порядку, в котором они складываются в историю: так же стоят в журнале */
	public static final List<Leaf> ALL = List.of(
			lies("vera1", "diary", Place.LESOPILKA, "site_clerk", -4, 1, -3),
			mark("vera2", "diary", Place.KEDROVKA, "ked_shop", "start"),
			lies("vera3", "diary", Place.ZARYANSK, "city_post", 0, 1, -3),
			mark("vera4", "diary", Place.ZARYANSK, "city_school", "start"),
			mark("vera5", "diary", Place.NIZHNIE, "fir_graves", "grave2"),
			mark("vera6", "diary", Place.REZIDENCIYA, "frost_mail", "letter1"),
			told("vera7", "diary"),
			told("bort1", "waybill"),
			lies("bort2", "waybill", Place.AUTOBASE, "site_fuel", -3, 1, -7),
			told("bort3", "waybill"),
			told("bort4", "waybill"),
			mark("bort5", "waybill", Place.MOST, "city_bridge", "start"),
			told("kol1", "tape"),
			told("kol2", "tape"),
			lies("kol3", "tape", Place.RADAR, "site_radio", -6, 1, -4),
			mark("kol4", "tape", Place.YOLOCHKA, "camp_radio", "console"),
			mark("kol5", "tape", Place.VERSHINA, "site_peak", "barograph"),
			told("kol6", "tape"),
			mark("tih1", "ledger", Place.STANCIYA, "site_hall", "ticket"),
			mark("tih2", "ledger", Place.STANCIYA, "site_hall", "phone"),
			mark("tih3", "ledger", Place.STANCIYA, "site_depot", "gate"),
			mark("tih4", "ledger", Place.STANCIYA, "site_points", "signal2"),
			mark("tih5", "ledger", Place.STANCIYA, "site_train", "wagon"),
			told("list1", "list"),
			mark("list2", "list", Place.NIZHNIE, "fir_reader", "start"),
			mark("list3", "list", Place.ZARYANSK, "city_council", "start"),
			mark("ad1", "poster", Place.KEDROVKA, "ked_board", "board"),
			mark("ad2", "poster", Place.SNEZHINKA, "site_rental", "start"),
			mark("ad3", "poster", Place.ZAOZERYE, "lake_ice", "hole"),
			mark("ad4", "poster", Place.KARIER, "site_blast", "start"),
			told("heat1", "ledger"),
			told("heat2", "ledger"),
			told("roll1", "list"),
			told("roll2", "diary"),
			told("tih6", "ledger"),
			told("kol7", "tape"),
			told("vera8", "diary"),
			told("vera9", "diary"));

	public static Leaf get(String id) {
		return ALL.stream().filter(leaf -> leaf.id.equals(id)).findFirst().orElse(null);
	}

	private static final Map<String, BlockPos> PLACES = new ConcurrentHashMap<>();

	public BlockPos at() {
		return PLACES.computeIfAbsent(id, key -> find());
	}

	private BlockPos find() {
		return mark == null ? Spots.local(place, kind, x, y, z) : Spots.mark(place, kind, mark);
	}
}
