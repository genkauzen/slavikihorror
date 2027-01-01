package ru.slaviki.horror.story;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/** Что уже известно о нём. Факт попадает в журнал вместе с запиской, из которой он следует: журнал ничего не знает раньше людей. */
public final class Facts {
	/** Как его узнать, чего от него ждать, чем его держать */
	public static final int TELL = 0, DOES = 1, STOPS = 2;

	/** Тексты - fact.slaviki_story.id и id.text; notes - любой из этих записок достаточно */
	public record Fact(String id, int group, int... notes) {
		public boolean known(int[] found) {
			return source(found) >= 0;
		}

		/** Записка, из которой это узнали; -1 - ещё не узнали */
		public int source(int[] found) {
			return Arrays.stream(notes).filter(note -> IntStream.of(found).anyMatch(each -> each == note)).findFirst().orElse(-1);
		}
	}

	public static final List<Fact> ALL = List.of(
			new Fact("door", TELL, 2, 9), new Fact("tea", TELL, 2), new Fact("words", TELL, 5), new Fact("sensor", TELL, 29), new Fact("dog", TELL, 33), new Fact("count", TELL, 9, 10, 24, 26),
			new Fact("mirror", TELL, 44), new Fact("ladder", TELL, 45), new Fact("claws", TELL, 46), new Fact("flashes", TELL, 48), new Fact("click", TELL, 49), new Fact("dry", TELL, 50),
			new Fact("face", DOES, 8, 9, 11), new Fact("fire", DOES, 31), new Fact("call", DOES, 32), new Fact("between", DOES, 28), new Fact("window", DOES, 35), new Fact("closet", DOES, 36), new Fact("power", DOES, 3, 30),
			new Fact("hole", DOES, 41), new Fact("his_tower", DOES, 40, 43), new Fact("yule", DOES, 47),
			new Fact("hatch", STOPS, 27), new Fact("coat", STOPS, 34), new Fact("iron", STOPS, 38), new Fact("rules", STOPS, 15), new Fact("things", STOPS, 18), new Fact("tomb", STOPS, 13, 37),
			new Fact("zip", STOPS, 39, 43), new Fact("watch", STOPS, 42), new Fact("seat", STOPS, 51), new Fact("ridge", STOPS, 52),
			new Fact("breakfast", TELL, 56), new Fact("lastword", TELL, 61),
			new Fact("learns", DOES, 60), new Fact("scratch", DOES, 62), new Fact("lamp", DOES, 64), new Fact("newcrew", DOES, 67, 68),
			new Fact("halves", STOPS, 59), new Fact("apart", STOPS, 65),
			new Fact("skates", TELL, 69), new Fact("fifth", TELL, 70), new Fact("goodnight", DOES, 71), new Fact("boots", TELL, 72));

	private Facts() {
	}

	public static List<Fact> known(int[] found) {
		return ALL.stream().filter(fact -> fact.known(found)).toList();
	}
}
