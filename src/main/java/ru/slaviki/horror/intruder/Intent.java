package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleSupplier;

/**
 * Чего он хочет сегодня вечером. Решает до первой сцены, и дальше сцены складываются в историю, которую можно пересказать.
 * Ночь короткая, поэтому недоделанное продолжает завтра, но не дольше трёх вечеров. Добился - затихает до следующего вечера. Без классов игры: тысячи вечеров прогоняет tools/mind.sh. Имена трюков - их ID.
 */
public enum Intent {
	/** Голос или приманка уводит одного, потом кто-то идёт следом, потом он приходит к отставшему */
	SPLIT("разделить их", List.of(Set.of("lure", "mimic", "dash", "flash", "speaker", "key", "blockade"), Set.of("follow", "behind", "trail", "between", "passenger", "track"), Set.of("hunt", "drop", "camp"))) {
		@Override
		double fit(View v) {
			return v.people < 2 || v.gentle ? 0 : .5 + v.apart;
		}
	},
	/** Обошёл дом, проверил окна и свет, вошёл */
	ENTER("попасть в дом", List.of(Set.of("prowl", "roof", "camera", "windows", "chalk"), Set.of("knock", "stare", "power", "rime", "garland", "mirror", "closet", "carol", "warm"), Set.of("door", "burst", "stairs", "gallery"))) {
		@Override
		double fit(View v) {
			return !v.house || v.gentle ? 0 : .6 + (v.lit ? .5 : 0);
		}
	},
	/** Сначала голос, потом он сам на чужом месте, потом спор, кто настоящий */
	SEAT("занять чьё-то место", List.of(Set.of("mimic", "behind"), Set.of("double", "camp"), Set.of("trial", "double"))) {
		@Override
		double fit(View v) {
			return v.people < 2 || !v.mannered || v.gentle ? 0 : v.people > 2 ? 1.1 : .7;
		}
	},
	/** Мелькнул, пошёл следом, довёл до двери и постучал */
	ESCORT("проводить до двери", List.of(Set.of("dash", "peek", "scarecrow", "snow", "inspect", "chore", "hitch", "drift"), Set.of("follow", "trail", "track", "passenger"), Set.of("knock", "door", "stare", "guest", "rime", "carol", "chalk"))) {
		@Override
		double fit(View v) {
			return v.house ? .45 + (v.outside ? .7 : 0) : 0;
		}
	},
	/** Обошёл всех, заглянул, ушёл. Ничего не сделал */
	COUNT("просто посчитать", List.of(Set.of("prowl", "peek", "inspect", "chore", "hitch", "windows"), Set.of("roof", "stare", "camp", "mine", "tally", "echo", "chalk", "speaker", "warm"))) {
		@Override
		double fit(View v) {
			return v.gentle ? 1.2 : .25;
		}
	};

	/** Обстановка в начале вечера. gentle - тихая ночь: не нападает; apart - 0..1, как часто они расходятся; known - какие трюки уже открыты */
	public record View(int people, boolean house, boolean lit, boolean mannered, boolean outside, boolean gentle, double apart, Set<String> known) {
	}

	private static final Set<String> CRUEL = Set.of("hunt", "burst", "drop", "trial", "decoy");
	/** Насколько охотнее берётся за нынешнюю ступень, насколько рано лезть вперёд и что остаётся, когда дело сделано */
	private static final double NOW = 5.6, LATER = .25, PAST = .5, OTHER = .55, DONE = .12;
	private static final int PEEKS = 1;

	public final String wish;
	final List<Set<String>> beats;

	Intent(String wish, List<Set<String>> beats) {
		this.wish = wish;
		this.beats = beats;
	}

	abstract double fit(View v);

	/** На каждой ступени должно быть что сыграть */
	private boolean open(View v) {
		return beats.stream().allMatch(b -> b.stream().anyMatch(v.known::contains));
	}

	/** Один вечер: замысел, ступень и что уже было. Лежит в памяти мира */
	public static final class Story {
		public Intent intent;
		int beat, missed;
		public long day = -1;
		private Intent last;
		/** Что уже сыграно сегодня, по порядку */
		final List<String> played = new ArrayList<>();

		/** Вечер, когда задумал */
		private long since = -1;
		private static final int PATIENCE = 3;

		/** Новый вечер: продолжает начатое или хочет уже другого. Дважды подряд одного и того же не хочет. true - только что решил */
		public boolean begin(long today, View v, DoubleSupplier random) {
			if (day == today) {
				return false;
			}
			day = today;
			played.clear();
			// не добился вчера - продолжает; тихую ночь держит Evening
			if (intent != null && !done() && today - since < PATIENCE && intent.open(v)) {
				return false;
			}
			last = intent == null ? last : intent;
			since = today;
			beat = missed = 0;
			double sum = 0;
			double[] weights = new double[values().length];
			for (Intent one : values()) {
				weights[one.ordinal()] = one.open(v) ? one.fit(v) * (one == last ? .1 : 1) : 0;
				sum += weights[one.ordinal()];
			}
			intent = null;
			double roll = random.getAsDouble() * sum;
			for (Intent one : values()) {
				roll -= weights[one.ordinal()];
				if (weights[one.ordinal()] > 0 && roll < 0) {
					intent = one;
					break;
				}
			}
			return intent != null;
		}

		public boolean done() {
			return intent != null && beat >= intent.beats.size();
		}

		/** Во сколько раз охотнее он возьмётся за трюк. 0 - сегодня нельзя */
		public double pull(String trick) {
			int times = times(trick);
			if (trick.equals("peek") && times >= PEEKS) {
				return 0;      // третий раз за деревом уже смешно
			}
			double stale = times == 0 ? 1 : times == 1 ? .35 : .1;
			if (intent == null) {
				return stale;
			}
			if (intent == COUNT && CRUEL.contains(trick)) {
				return 0;
			}
			if (done()) {
				return DONE * stale;
			}
			if (intent.beats.get(beat).contains(trick)) {
				return NOW * stale;
			}
			for (int i = 0; i < intent.beats.size(); i++) {
				if (intent.beats.get(i).contains(trick)) {
					return (i > beat ? LATER : PAST) * stale;
				}
			}
			return OTHER * stale;
		}

		public int times(String trick) {
			return (int) played.stream().filter(trick::equals).count();
		}

		/** Сцена сыграна. worked - её заметили. Не заметили дважды - идёт дальше, а не долбит одно и то же */
		public void played(String trick, boolean worked) {
			played.add(trick);
			if (intent == null || done() || !intent.beats.get(beat).contains(trick)) {
				return;
			}
			if (worked || ++missed >= 2) {
				beat++;
				missed = 0;
			}
		}

		public String report() {
			return intent == null ? "ничего не задумал" : intent.wish + (done() ? ", добился" : ", ступень " + (beat + 1) + " из " + intent.beats.size()) + (played.isEmpty() ? "" : ", было: " + String.join(", ", played));
		}

		/** Строкой: в память мира пишется как есть */
		public String save() {
			return day + ";" + (intent == null ? "" : intent.name()) + ";" + beat + ";" + missed + ";" + String.join(",", played) + ";" + since;
		}

		public void load(String text) {
			String[] p = text.split(";", -1);
			if (p.length < 5) {
				return;
			}
			try {
				day = Long.parseLong(p[0]);
				intent = p[1].isEmpty() ? null : valueOf(p[1]);
				beat = Integer.parseInt(p[2]);
				missed = Integer.parseInt(p[3]);
				since = p.length > 5 ? Long.parseLong(p[5]) : day;
				played.clear();
				if (!p[4].isEmpty()) {
					played.addAll(List.of(p[4].split(",")));
				}
			} catch (IllegalArgumentException broken) {
				day = -1;      // чужая запись: просто решит заново
				intent = null;
			}
		}
	}

	/** Смелого он проверяет иначе, чем пугливого: к одному подходит, вокруг другого ходит */
	private static final Map<String, Double> TO_BOLD = Map.of("stare", 1.5, "behind", 1.4, "hunt", 1.3, "drop", 1.3, "prowl", .6, "dash", .6, "follow", .8, "roof", .8);
	private static final Map<String, Double> TO_SHY = Map.of("follow", 1.4, "prowl", 1.4, "knock", 1.3, "dash", 1.3, "roof", 1.3, "hunt", .7, "stare", .7, "burst", .7);

	/** boldness - 0..1 из памяти: идёт ли человек на него, когда видит */
	public static double suits(double boldness, String trick) {
		double strong = Math.min(1, Math.abs(boldness - .45) / .25);
		double k = (boldness > .45 ? TO_BOLD : TO_SHY).getOrDefault(trick, 1.);
		return 1 + (k - 1) * strong;
	}
}
