package ru.slaviki.horror.story;

import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.stream.IntStream;

/** Какая записка где лежит. Номер записан в мирах и в руках у людей: старые не трогать, новые дописывать в конец PLACES. */
public final class Notes {
	/** Место записки по её номеру; тексты - note.slaviki_story.N.title и .text */
	private static final String[] PLACES = {
			Sites.TOWERS, Sites.CAMP, Sites.TOWERS, Sites.TOWERS, Sites.WELL, Sites.TOWERS, Sites.CAMP, Sites.HUT,
			Sites.TOWERS, Sites.TOWERS, Sites.CAMP, Sites.HUT, Sites.WELL, Sites.TOWERS, Sites.CRYPT, Sites.TOWERS,
			Sites.CAMP, Sites.HUT, Sites.CRYPT, Sites.CASTLE, Sites.CASTLE, Sites.CASTLE, Sites.CASTLE, Sites.CASTLE,
			Sites.VILLAGE, Sites.VILLAGE, Sites.VILLAGE,
			// 27-38: чужой опыт, по одной хитрости на лист
			Sites.TOWERS, Sites.TOWERS, Sites.TOWERS, Sites.TOWERS, Sites.CAMP, Sites.WELL, Sites.HUT, Sites.VILLAGE, Sites.VILLAGE,
			Sites.TOWERS, Sites.CRYPT, Sites.CAMP,
			// 39-43: кольцевой маршрут и его вышка
			Sites.PERCH, Sites.GATE, Sites.PIER, Sites.HALT, Sites.HIS,
			// 44-48: приметы, рассказанные случаем, а не правилом
			Sites.TOWERS, Sites.TOWERS, Sites.CAMP, Sites.VILLAGE, Sites.HUT,
			// 49-51: место за столом, см. Vigil
			"click", "fork", "seat",
			// 52: лесной отрог с канатным спуском
			Sites.RIDGE,
			// 53-68: раздаются за вылазки с доски и ключевые моменты (в сундуки не попадают)
			Sites.WELL, Sites.CAMP, Sites.RIDGE, Sites.CAMP, Sites.HUT, Sites.VILLAGE,
			Sites.TOWERS, Sites.TOWERS, Sites.TOWERS, Sites.TOWERS, Sites.CRYPT, Sites.VILLAGE,
			Sites.TOWERS, Sites.CASTLE, Sites.TOWERS, Sites.CASTLE,
			// 69-72: зимние места, по одной в сундуке
			Sites.RINK, Sites.BUS, Sites.RELAY, Sites.POST,
	};
	public static final int COUNT = PLACES.length;
	/** С этого номера записки выдаёт доска вылазок и сюжет, а не сундуки */
	public static final int DEALT = 53;
	/** С этого номера снова сундучные, но каждая лежит только в своём месте */
	static final int WINTER = 69;
	public static final int BUS_SHEET = 70, LETTER = 72;
	/** В каком порядке находят: подсказки вперемешку с историей, иначе полезное лежало бы в самом конце */
	private static final int[] STORY = {0, 1, 2, 27, 3, 4, 31, 5, 6, 7, 33, 48, 8, 29, 9, 45, 10, 32, 11, 46, 13, 44, 12, 28, 38, 14, 37, 15, 30, 16, 36, 17, 18, 19, 20, 21, 22, 23, 24, 35, 47, 25, 34, 26};
	/** Номера, которых нет в STORY, идут следом сами */
	private static final int[] ORDER = IntStream.concat(Arrays.stream(STORY), IntStream.range(0, PLACES.length).filter(id -> (id < DEALT || id >= WINTER) && Arrays.stream(STORY).noneMatch(each -> each == id))).toArray();

	private Notes() {
	}

	public static String place(int id) {
		return PLACES[id];
	}

	/** Листы одной истории (см. Vigil): в чужой сундук не попадают, пока она идёт */
	static final String CLICK = "click", FORK = "fork", SEAT = "seat";
	private static final Set<String> VIGIL = Set.of(CLICK, FORK, SEAT);

	/** Выпадет ли такая записка из любого сундука: у замка, его вышки, листов Vigil, зимних мест и раздаваемых 53+ место своё */
	private static boolean common(int id) {
		return id < DEALT && !PLACES[id].equals("castle") && !PLACES[id].equals("his") && !VIGIL.contains(PLACES[id]);
	}

	/** Номер единственной записки этого места */
	static int id(String place) {
		return Arrays.asList(PLACES).indexOf(place);
	}

	/** Осталась ли записка, которую можно найти где угодно, а не в одном особом месте */
	static boolean left(Collection<Integer> found) {
		return Arrays.stream(ORDER).anyMatch(id -> !found.contains(id) && common(id));
	}

	/** -1 - все найдены. told - история Vigil кончилась, и её пропущенные листы лежат вместе с остальными */
	static int next(Collection<Integer> found, String place, boolean told) {
		for (int id : ORDER) {
			if (!found.contains(id) && PLACES[id].equals(place)) {
				return id;
			}
		}
		// здешние кончились: любая следующая, но записки замка остаются в замке, а его вышки - на его вышке
		for (int id : ORDER) {
			if (!found.contains(id) && (common(id) || told && VIGIL.contains(PLACES[id]))) {
				return id;
			}
		}
		return -1;
	}
}
