package ru.slaviki.horror.gear;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Раскладывает камеры планшета по местам и ярусам. Без игры: одно и то же видят планшет, монитор и тесты. */
public final class CamPlan {
	public static final int UP = 1, GROUND = 0, DOWN = -1, ALL = 2;
	/** Ближе этого по горизонтали камеры считаются одним местом */
	private static final double NEAR = 18;
	/** С какого расстояния у места есть своя сторона света */
	private static final double ASIDE = 12;
	private static final int FLOOR = 8;

	private CamPlan() {
	}

	/**
	 * site - как CamSpot.site, пусто - место без имени; side - сторона света от середины участка, 0 - север и дальше по часовой, -1 - не нужна;
	 * repeat - который по счёту с таким же именем, 0 - такое одно; cams - номера камер сверху вниз.
	 */
	public record Place(String site, int side, int repeat, double x, double z, List<Integer> cams) {
	}

	public static int tier(int height) {
		return height >= CamSpot.STOREY ? UP : height <= -CamSpot.STOREY ? DOWN : GROUND;
	}

	/** Который ярус от земли: 1, 2... На земле 0 */
	public static int floor(int height) {
		return tier(height) == GROUND ? 0 : 1 + (Math.abs(height) - CamSpot.STOREY) / FLOOR;
	}

	public static List<Place> places(List<GearNet.CamInfo> cams) {
		int[] group = new int[cams.size()];
		for (int i = 0; i < group.length; i++) {
			group[i] = i;
		}
		for (int i = 0; i < group.length; i++) {
			for (int j = 0; j < i; j++) {
				if (together(cams.get(i), cams.get(j))) {
					int from = group[i], to = group[j];
					for (int k = 0; k < group.length; k++) {
						if (group[k] == from) {
							group[k] = to;
						}
					}
				}
			}
		}
		Map<Integer, List<Integer>> sets = new LinkedHashMap<>();
		for (int i = 0; i < group.length; i++) {
			sets.computeIfAbsent(group[i], key -> new ArrayList<>()).add(i);
		}
		List<Place> places = new ArrayList<>();
		for (List<Integer> set : sets.values()) {
			set.sort(Comparator.comparingInt((Integer i) -> -cams.get(i).spot().height()).thenComparingInt(i -> i));
			double x = 0, z = 0;
			for (int i : set) {
				x += cams.get(i).pos().getX() + .5;
				z += cams.get(i).pos().getZ() + .5;
			}
			String site = cams.get(set.getFirst()).here() ? site(cams, set) : "#away";
			places.add(new Place(site, -1, 0, x / set.size(), z / set.size(), List.copyOf(set)));
		}
		return named(places);
	}

	private static boolean together(GearNet.CamInfo a, GearNet.CamInfo b) {
		if (!a.here() || !b.here()) {
			return a.here() == b.here();
		}
		String one = a.spot().site(), two = b.spot().site();
		double far = Math.hypot(a.pos().getX() - b.pos().getX(), a.pos().getZ() - b.pos().getZ());
		// у подножия вышки может стоять дом: разные имена не сливаются, если камеры не вплотную
		return far <= (one.isEmpty() || two.isEmpty() || one.equals(two) ? NEAR : NEAR / 3);
	}

	/** Имя, которое даёт больше камер; своё имя метки важнее угаданного */
	private static String site(List<GearNet.CamInfo> cams, List<Integer> set) {
		Map<String, Integer> votes = new LinkedHashMap<>();
		for (int i : set) {
			String site = cams.get(i).spot().site();
			if (!site.isEmpty()) {
				votes.merge(site, site.startsWith("#") ? 1 : 100, Integer::sum);
			}
		}
		return votes.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
	}

	private static List<Place> named(List<Place> places) {
		List<Place> here = places.stream().filter(place -> !place.site.equals("#away")).toList();
		double x = here.stream().mapToDouble(Place::x).average().orElse(0), z = here.stream().mapToDouble(Place::z).average().orElse(0);
		for (Place place : here) {
			if (place.site.equals("#home")) {      // стороны света считаем от дома: так о них и говорят
				x = place.x;
				z = place.z;
				break;
			}
		}
		List<Place> out = new ArrayList<>();
		Map<String, Integer> seen = new LinkedHashMap<>();
		for (Place place : places) {
			double dx = place.x - x, dz = place.z - z;
			boolean own = !place.site.isEmpty() && !place.site.startsWith("#");
			int side = own || here.size() < 2 || place.site.equals("#away") || Math.hypot(dx, dz) < ASIDE ? -1
					: Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45), 8);
			int repeat = seen.merge(place.site + "/" + side, 1, Integer::sum);
			out.add(new Place(place.site, side, repeat > 1 ? repeat : 0, place.x, place.z, place.cams));
		}
		double fromX = x, fromZ = z;
		out.sort(Comparator.comparingDouble(place -> place.site.equals("#away") ? Double.MAX_VALUE : Math.hypot(place.x - fromX, place.z - fromZ)));
		return List.copyOf(out);
	}

	/** Место, где стоит эта камера, -1 - такой нет */
	public static int of(List<Place> places, int cam) {
		for (int i = 0; i < places.size(); i++) {
			if (places.get(i).cams.contains(cam)) {
				return i;
			}
		}
		return -1;
	}
}
