package ru.slaviki.horror.gear.client;

/**
 * VHS-камера: мягкий широкий объектив, автоэкспозиция с инерцией, реалистичное размытие цветности при сохранении резкой яркости.
 * Буферы переиспользуются на потоке кодировщика (ноль аллокаций ~305 КБ на каждый кадр).
 */
final class Film {
	private static final float WANTED = 78;
	private static final float MAX_GAIN = 3.2f;
	private static final float BARREL = .065f;

	private final int width;
	private final int height;
	private final int[] from;
	private final short[] partX;
	private final short[] partY;
	private final short[] shade;
	private final byte[] last;
	private final byte[] out;
	private boolean started;
	private float gain = 1;
	private int seed = 1;

	Film(int width, int height) {
		this.width = width;
		this.height = height;
		int size = width * height;
		from = new int[size];
		partX = new short[size];
		partY = new short[size];
		shade = new short[size];
		last = new byte[size * 3];
		out = new byte[size * 3];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				float dx = (x + .5f) / width * 2 - 1, dy = (y + .5f) / height * 2 - 1;
				float r = (dx * dx + dy * dy) / 2;
				float bend = 1 - BARREL * (1 - r);
				float sx = Math.clamp((dx * bend + 1) / 2 * width - .5f, 0, width - 1.01f);
				float sy = Math.clamp((dy * bend + 1) / 2 * height - .5f, 0, height - 1.01f);
				int i = y * width + x;
				from[i] = (int) sy * width + (int) sx;
				partX[i] = (short) ((sx - (int) sx) * 256);
				partY[i] = (short) ((sy - (int) sy) * 256);
				shade[i] = (short) (256 * (1 - .26f * r * r));
			}
		}
	}

	void cut() {
		started = false;
	}

	float gain() {
		return gain;
	}

	/** Кадр в порядке BGR (шаг 3 байта) */
	byte[] develop(byte[] in) {
		return developStride(in, 3);
	}

	/** Кадр в родном формате PBO BGRA (шаг 4 байта, без промежуточной копии) */
	byte[] developBgra(byte[] in) {
		return developStride(in, 4);
	}

	private byte[] developStride(byte[] in, int stride) {
		float light = light(in, stride);
		float want = Math.clamp(WANTED / Math.max(light, 1), .82f, MAX_GAIN);
		if (!started) {
			gain = want;
		} else {
			gain += (want - gain) * (want < gain ? .28f : .08f);
		}
		float dark = Math.clamp((gain - 1.2f) / (MAX_GAIN - 1.2f), 0, 1);
		int trail = started ? Math.round(256 * (.08f + .22f * dark)) : 0;
		int grey = Math.round(256 * (.12f + .38f * dark));
		int grain = Math.round(4 + 14 * dark);
		int[] curve = new int[256];
		for (int i = 0; i < 256; i++) {
			float v = i / 255f * gain;
			curve[i] = Math.round(255 * (v < .72f ? v : .72f + .28f * (1 - (float) Math.exp(-(v - .72f) / .28f))));
		}
		int rowStride = width * stride;
		int random = seed;
		for (int y = 0; y < height; y++) {
			int prevCr = 0, prevCb = 0;
			int rowStart = y * width;
			for (int x = 0; x < width; x++) {
				int i = rowStart + x;
				int o = i * 3;
				int a = from[i] * stride, fx = partX[i], fy = partY[i];
				int b = curve[mix(in, a, fx, fy, stride, rowStride)];
				int g = curve[mix(in, a + 1, fx, fy, stride, rowStride)];
				int r = curve[mix(in, a + 2, fx, fy, stride, rowStride)];
				int l = r * 77 + g * 150 + b * 29 >> 8;

				int cr = r - l, cb = b - l;
				if (x > 0) {
					cr = (cr * 3 + prevCr * 5) >> 3;
					cb = (cb * 3 + prevCb * 5) >> 3;
				}
				prevCr = cr;
				prevCb = cb;
				int vr = l + cr, vb = l + cb;
				int vg = l + ((g - l) * 5 >> 3);

				random ^= random << 13;
				random ^= random >>> 17;
				random ^= random << 5;
				int speck = ((random & 255) - 128) * grain >> 7;
				int s = shade[i];
				vb = put((vb + ((l - vb) * grey >> 8)) * s >> 8, last[o] & 255, trail, speck);
				vg = put((vg + ((l - vg) * grey >> 8)) * s >> 8, last[o + 1] & 255, trail, speck);
				vr = put((vr + ((l - vr) * grey >> 8)) * s >> 8, last[o + 2] & 255, trail, speck);
				out[o] = (byte) vb;
				out[o + 1] = (byte) vg;
				out[o + 2] = (byte) vr;
			}
		}
		seed = random;
		System.arraycopy(out, 0, last, 0, out.length);
		started = true;
		return out;
	}

	private static int mix(byte[] in, int a, int fx, int fy, int stride, int row) {
		int top = (in[a] & 255) * (256 - fx) + (in[a + stride] & 255) * fx;
		int low = (in[a + row] & 255) * (256 - fx) + (in[a + row + stride] & 255) * fx;
		return top * (256 - fy) + low * fy >> 16;
	}

	private static int put(int now, int before, int trail, int speck) {
		return Math.clamp(now + ((before - now) * trail >> 8) + speck, 0, 255);
	}

	private float light(byte[] in, int stride) {
		int[] levels = new int[256];
		int count = 0;
		for (int y = height / 8; y < height * 7 / 8; y += 3) {
			for (int x = width / 8; x < width * 7 / 8; x += 3) {
				int i = (y * width + x) * stride;
				levels[(in[i + 2] & 255) * 77 + (in[i + 1] & 255) * 150 + (in[i] & 255) * 29 >> 8]++;
				count++;
			}
		}
		int skip = count / 10, left = count - skip * 2, taken = 0;
		long sum = 0;
		for (int v = 0; v < 256 && taken < left; v++) {
			int n = levels[v], drop = Math.min(skip, n);
			skip -= drop;
			n = Math.min(n - drop, left - taken);
			sum += (long) n * v;
			taken += n;
		}
		return taken == 0 ? 0 : (float) sum / taken;
	}
}
