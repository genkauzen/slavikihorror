package ru.slaviki.horror.voice;

import java.util.function.Consumer;

/**
 * Режет поток речи одного человека на фразы. Последние секунды лежат в кольце, поэтому начало слова не теряется.
 * Границы: 150 мс до первого звука и 300 мс после последнего, паузы короче 350 мс фразу не рвут.
 */
public final class Slicer {
	/** Шаг детектора, 10 мс */
	static final int HOP = Dsp.RATE / 100;
	static final int PRE = 15, POST = 30, JOIN = 35;
	private static final int MIN = 50, MAX = 600;
	private static final int RING = 2200, FLOOR_SPAN = 300;

	/** Кусок без обработки. floor - шум комнаты в дБ. */
	public record Cut(short[] pcm, double floor) {
	}

	private final Consumer<Cut> out;
	private final short[] ring = new short[RING * HOP];
	private final float[] energy = new float[RING];
	private final boolean[] alive = new boolean[RING];
	private final short[] hop = new short[HOP];
	private int filled;
	private int soft;
	/** Номера шагов от начала записи: сколько прошло и откуда звук непрерывен */
	private long now, origin;
	private long first = -1, last;
	private int run;
	private double floor = -60, smooth = -60;
	private Dsp.Biquad rumble, low, high;

	public Slicer(Consumer<Cut> out) {
		this.out = out;
		filters();
	}

	private void filters() {
		rumble = Dsp.Biquad.high(Dsp.RATE, 90, .7);
		low = Dsp.Biquad.high(Dsp.RATE, 180, .7);
		high = Dsp.Biquad.low(Dsp.RATE, 4000, .7);
	}

	public void push(short[] pcm) {
		for (short x : pcm) {
			hop[filled++] = soft > 0 ? (short) (x * (1 - soft-- / 240.0)) : x;
			if (filled == HOP) {
				filled = 0;
				step(false);
			}
		}
	}

	/** Микрофон ненадолго замолчал и заговорил снова: пауза настоящая, но пакетов не было */
	public void silence(int ms) {
		push(new short[(HOP - filled) % HOP]);
		if (now > 0) {      // стык с тишиной без щелчка
			int end = (int) ((now - 1) % RING + 1) * HOP;
			for (int i = 1; i <= 240; i++) {
				ring[end - i] = (short) (ring[end - i] * (i - 1) / 240);
			}
		}
		soft = 240;
		java.util.Arrays.fill(hop, (short) 0);
		for (int i = 0; i < ms / 10; i++) {
			step(true);
		}
	}

	/** Речь кончилась совсем: отдать, что есть */
	public void flush() {
		if (first >= 0) {
			finish(now - last <= 3);
		}
		filled = 0;
		origin = now;
		run = 0;
		filters();
	}

	/** Забыть всё, что ещё не отдано */
	public void reset() {
		first = -1;
		flush();
		java.util.Arrays.fill(ring, (short) 0);
	}

	private void step(boolean empty) {
		int slot = (int) (now % RING);
		System.arraycopy(hop, 0, ring, slot * HOP, HOP);
		double total = 0, speech = 0;
		for (short s : hop) {
			double x = rumble.run(s / 32768.0);
			double y = high.run(low.run(x));
			total += x * x;
			speech += y * y;
		}
		double e = Dsp.db(total / HOP);
		double ratio = speech / (total + 1e-12);
		if (empty) {
			e = Math.min(e, floor);
		} else {
			smooth += (e - smooth) * .35;
		}
		energy[slot] = (float) (empty ? floor : Math.max(-75, smooth));
		learnFloor();
		boolean loud = !empty && e > Math.max(floor + 10, -52) && ratio > .45;
		boolean holds = !empty && e > Math.max(floor + 5, -57) && (loud || ratio > .3);
		alive[slot] = holds;
		run = loud ? run + 1 : 0;
		if (first < 0) {
			if (run >= 3) {
				first = now - 2;
				last = now;
			}
		} else if (holds) {
			last = now;
		}
		now++;
		if (first >= 0 && (now - last > JOIN || now - first > RING - 100)) {
			finish(false);
		}
	}

	/** Шум комнаты - самое тихое за последние 3 секунды. Ровный гул сам станет полом, речь с её провалами - нет. */
	private void learnFloor() {
		int span = (int) Math.min(FLOOR_SPAN, now - origin + 1);
		double min = 0;
		for (int i = 0; i < span; i++) {
			min = Math.min(min, energy[(int) ((now - i) % RING)]);
		}
		// в начале разговора тишины ещё не слышали: не принимать голос за шум
		floor = Math.max(-75, Math.min(min, span < 100 ? -50 : -28));
	}

	private void finish(boolean torn) {
		long from = first, to = last + 1;
		first = -1;
		run = 0;
		double median = median(from, to);
		if (torn && energy(to - 1) > median - 12) {
			// кнопку отпустили посреди слова: отступаем к последней паузе
			long next = to - 1;
			for (int quiet = 0; next > from && quiet < 6; next--) {
				quiet = holds(next) ? 0 : quiet + 1;
			}
			long end = next;
			while (end > from && !holds(end)) {
				end--;
			}
			if (end > from) {
				split(from, end + 1, Math.max(origin, from - PRE), Math.min(next + 6, end + 1 + POST), median);
			}
			return;
		}
		split(from, to, Math.max(origin, from - PRE), Math.min(now, to + POST), median);
	}

	/** Длинную речь делим по самым глубоким паузам. Если пауз нет, она не годится. */
	private void split(long from, long to, long start, long end, double median) {
		if (end - start <= MAX) {
			if (end - start >= MIN && to - from >= 20) {
				short[] pcm = new short[(int) (end - start) * HOP];
				for (long i = start; i < end; i++) {
					System.arraycopy(ring, (int) (i % RING) * HOP, pcm, (int) (i - start) * HOP, HOP);
				}
				out.accept(new Cut(pcm, floor));
			}
			return;
		}
		long best = -1;
		double depth = median - 12;
		for (long i = from + 60; i < to - 60; i++) {
			double sum = 0;
			for (int k = -5; k < 5; k++) {
				sum += energy(i + k);
			}
			if (sum / 10 < depth) {
				depth = sum / 10;
				best = i;
			}
		}
		if (best < 0) {
			return;
		}
		long left = best, right = best;
		while (left > from && !holds(left)) {
			left--;
		}
		while (right < to - 1 && !holds(right)) {
			right++;
		}
		split(from, left + 1, start, best, median);
		split(right, to, Math.max(best, right - PRE), end, median);
	}

	private boolean holds(long i) {
		return alive[(int) (i % RING)];
	}

	private double energy(long i) {
		return energy[(int) (i % RING)];
	}

	private double median(long from, long to) {
		float[] all = new float[(int) (to - from)];
		for (int i = 0; i < all.length; i++) {
			all[i] = (float) energy(from + i);
		}
		java.util.Arrays.sort(all);
		return all.length == 0 ? -75 : all[all.length / 2];
	}
}
