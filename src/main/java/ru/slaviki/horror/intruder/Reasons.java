package ru.slaviki.horror.intruder;

/** Кого он выбрал и почему. Причина важнее расстояния, и она уходит в дневник. Без классов игры: проверяет tools/mind.sh */
public final class Reasons {
	/**
	 * Что известно о человеке сейчас. apart - блоков до ближайшего друга, минус - друзей в игре нет; idle - минут с последней сцены;
	 * company - доля времени рядом с друзьями; schemed - против него долгий замысел; wanted - сам себя выдал; crossed - вычеркнут
	 */
	public record Look(double apart, boolean underground, boolean dark, double idle, double tension, double boldness, double company, boolean schemed, boolean wanted, boolean crossed) {
	}

	/** value - насколько хочет к нему, why - главная причина словами */
	public record Choice(double value, String why) {
	}

	private Reasons() {
	}

	/** phase - насколько он уже осмелел, 0..4 */
	public static Choice weigh(Look p, int phase) {
		double[] parts = new double[7];
		String[] names = {"давно не трогал", "отстал от своих", "один под землёй", "без света", "смелый, а это надо проверить", "за всеми ходит", "просто рядом"};
		boolean alone = p.apart > 20;
		parts[0] = Math.min(1, p.idle / 30) * .9;
		parts[1] = p.apart < 0 ? 0 : clamp((p.apart - 12) / 30) * .8;
		parts[2] = p.underground && (alone || p.apart < 0) ? p.apart < 0 ? .25 : .85 : 0;
		parts[3] = p.dark ? .3 : 0;
		parts[4] = phase >= 2 ? clamp((p.boldness - .5) / .3) * .45 : 0;
		parts[5] = p.apart >= 0 ? clamp((p.company - .6) / .3) * .3 : 0;
		parts[6] = .2;
		int best = 6;
		double sum = 0;
		for (int i = 0; i < parts.length; i++) {
			sum += parts[i];
			if (parts[i] > parts[best]) {
				best = i;
			}
		}
		String why = names[best];
		// только что пугал: отдых важнее любых причин
		double value = sum * (1 - clamp(p.tension)) * (.15 + .85 * clamp(p.idle / 8));
		if (p.schemed) {
			value *= 1.6;
		}
		if (p.crossed) {
			value *= 1.6;
			why = "вычеркнут, ему не поверят";
		}
		if (p.wanted) {
			value *= 4;
			why = "сам себя выдал";
		}
		return new Choice(value, why);
	}

	private static double clamp(double v) {
		return Math.max(0, Math.min(1, v));
	}
}
