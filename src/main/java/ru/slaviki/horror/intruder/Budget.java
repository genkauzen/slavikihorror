package ru.slaviki.horror.intruder;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Сколько времени сервера он съедает. Меряется всегда: два вызова часов на часть стоят меньше микросекунды. */
public final class Budget {
	/** WHOLE включает в себя PATH */
	public enum Part { WHOLE, PATH, DIRECTOR, SIGNS }

	/** Пределы из плана, мс на тик в среднем */
	public static final double WHOLE_LIMIT = 2, PATH_LIMIT = 1;
	/** Окно, за которое считается среднее */
	private static final int WINDOW = 200;

	private static final class Row {
		final long[] spent = new long[WINDOW];
		int tick = -1;
		long worst;
	}

	private static final Map<Part, Row> ROWS = new EnumMap<>(Part.class);

	static {
		for (Part part : Part.values()) {
			ROWS.put(part, new Row());
		}
	}

	private Budget() {
	}

	/** Прибавить потраченное с момента since (System.nanoTime) к этому тику. Только поток сервера. */
	public static void spent(Part part, int tick, long since) {
		Row row = ROWS.get(part);
		long nanos = System.nanoTime() - since;
		if (row.tick < 0 || tick < row.tick || tick - row.tick >= WINDOW) {
			java.util.Arrays.fill(row.spent, 0);
			row.worst = 0;
		} else {
			for (int i = row.tick + 1; i <= tick; i++) {
				row.spent[i % WINDOW] = 0;
			}
		}
		row.tick = tick;
		row.spent[tick % WINDOW] += nanos;
		row.worst = Math.max(row.worst, row.spent[tick % WINDOW]);
	}

	/** Среднее за последние 10 секунд, мс на тик */
	public static double average(Part part) {
		long sum = 0;
		for (long nanos : ROWS.get(part).spent) {
			sum += nanos;
		}
		return sum / 1e6 / WINDOW;
	}

	/** Самый дорогой тик с последнего сброса, мс */
	public static double worst(Part part) {
		return ROWS.get(part).worst / 1e6;
	}

	public static void reset() {
		ROWS.values().forEach(row -> {
			java.util.Arrays.fill(row.spent, 0);
			row.worst = 0;
			row.tick = -1;
		});
	}

	static String report() {
		StringBuilder text = new StringBuilder("цена, мс на тик (среднее за 10 с / худший тик):");
		String[] names = {"весь", "путь", "режиссёр", "знаки"};
		for (Part part : Part.values()) {
			text.append(String.format(Locale.ROOT, " %s %.2f / %.2f;", names[part.ordinal()], average(part), worst(part)));
		}
		Runtime java = Runtime.getRuntime();
		return text + " память игры " + (java.totalMemory() - java.freeMemory() >> 20) + " МБ";
	}
}
