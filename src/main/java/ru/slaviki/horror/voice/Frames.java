package ru.slaviki.horror.voice;

import java.util.ArrayDeque;

/**
 * Очередь одного голоса, только поток live. Пакеты приходят неровно: держим запас в четыре кадра, лишнее выбрасываем,
 * а короткую дыру посреди слова закрываем затухающим повтором. Раньше каждая дыра стоила трёх кадров тишины, и слова рвались.
 */
final class Frames {
	private static final int STOCK = 4, MOST = 10, HOLES = 4;
	private final ArrayDeque<short[]> queue = new ArrayDeque<>();
	private short[] last;
	private boolean flowing, hushed;
	private int holes;

	void add(short[] pcm) {
		hushed = false;
		queue.add(pcm);
	}

	/** Замолчал: ждать запас больше не нужно */
	void hush() {
		hushed = true;
	}

	boolean empty() {
		return queue.isEmpty();
	}

	/** null - тишина */
	short[] next() {
		if (!flowing && (queue.size() >= STOCK || hushed && !queue.isEmpty())) {
			flowing = true;
		}
		while (queue.size() > MOST) {
			queue.poll();
		}
		short[] pcm = flowing ? queue.poll() : null;
		if (pcm != null) {
			holes = 0;
			return last = pcm;
		}
		if (!flowing || hushed || last == null || ++holes > HOLES) {
			flowing = false;
			holes = 0;
			last = null;
			return null;
		}
		// задом наперёд: на стыке нет скачка, а значит и щелчка
		short[] again = new short[last.length];
		for (int i = 0; i < again.length; i++) {
			again[i] = (short) (last[again.length - 1 - i] * (1 - .4 * i / again.length));
		}
		return last = again;
	}
}
