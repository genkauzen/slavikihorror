package ru.slaviki.horror.two.client;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Roads;
import ru.slaviki.horror.two.Chapter;
import ru.slaviki.horror.two.TwoInit;

/**
 * Второй слой карты парка: дороги там, где были, и нетронутая бумага там, где не были. Ложится поверх нарисованной местности (textures/gui/park.png).
 * Дороги у всех одинаковые и считаются из кода, поэтому с сервера приходят только разведанные клетки.
 */
final class ParkPaint {
	/** Сторона листа в точках и в блоках, середина листа в мире */
	static final int SIZE = 372;
	static final double SPAN = 4600, X = 0, Z = 200;
	static final ResourceLocation ID = TwoInit.id("dynamic/park");

	private static CompletableFuture<List<Roads.Road>> roads;
	private static DynamicTexture texture;
	private static long[] drawn;

	private ParkPaint() {
	}

	/** Дороги считаются секунду: заранее и не в кадре */
	static void warm() {
		if (roads == null) {
			roads = CompletableFuture.supplyAsync(() -> Roads.get().all());
		}
	}

	/** Где точка мира на листе, 0..1 */
	static double u(double x) {
		return (x - X) / SPAN + .5;
	}

	static double v(double z) {
		return (z - Z) / SPAN + .5;
	}

	private static float known(BitSet seen, int x, int z) {
		return x >= 0 && z >= 0 && x < Chapter.CELLS && z < Chapter.CELLS && seen.get(z * Chapter.CELLS + x) ? 1 : 0;
	}

	/** Насколько место разведано: края клеток сглажены */
	private static float seen(BitSet seen, double x, double z) {
		double cx = x / Chapter.CELL + Chapter.CELLS / 2. - .5, cz = z / Chapter.CELL + Chapter.CELLS / 2. - .5;
		int ix = Mth.floor(cx), iz = Mth.floor(cz);
		float fx = (float) (cx - ix), fz = (float) (cz - iz);
		return Mth.lerp(fz, Mth.lerp(fx, known(seen, ix, iz), known(seen, ix + 1, iz)), Mth.lerp(fx, known(seen, ix, iz + 1), known(seen, ix + 1, iz + 1)));
	}

	static boolean ready(long[] cells) {
		warm();
		if (!roads.isDone()) {
			return false;
		}
		if (texture != null && Arrays.equals(cells, drawn)) {
			return true;
		}
		if (texture == null) {
			texture = new DynamicTexture(SIZE, SIZE, false);
			Minecraft.getInstance().getTextureManager().register(ID, texture);
		}
		drawn = cells.clone();
		paint(texture.getPixels(), BitSet.valueOf(cells));
		texture.upload();
		return true;
	}

	private static int abgr(int alpha, int rgb) {
		return alpha << 24 | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >> 16 & 255;
	}

	private static void paint(NativeImage image, BitSet seen) {
		for (int py = 0; py < SIZE; py++) {
			for (int px = 0; px < SIZE; px++) {
				double x = ((px + .5) / SIZE - .5) * SPAN + X, z = ((py + .5) / SIZE - .5) * SPAN + Z;
				float open = Mth.clamp(seen(seen, x, z) * 1.5f - .15f, 0, 1);
				// редкая карандашная штриховка вместо тумана
				boolean stroke = Math.floorMod(px + py, 9) == 0 && (px * 7 + py * 3 & 15) > 3;
				image.setPixelRGBA(px, py, abgr((int) ((1 - open) * 158), stroke ? 0xC2AF84 : 0xD6C49A));
			}
		}
		for (Roads.Road road : roads.join()) {
			List<Roads.Dot> dots = road.dots();
			double gone = 0;
			for (int i = 1; i < dots.size(); i++) {
				Roads.Dot a = dots.get(i - 1), b = dots.get(i);
				double length = Math.hypot(b.x() - a.x(), b.z() - a.z());
				int steps = Math.max(1, (int) (length / 5));
				for (int k = 0; k < steps; k++) {
					double x = Mth.lerp(k / (double) steps, a.x(), b.x()), z = Mth.lerp(k / (double) steps, a.z(), b.z());
					gone += length / steps;
					if (seen(seen, x, z) < .5f) {
						// куда ещё не дошли - бледный карандаш: видно, что дорога там есть, но не что на ней
						if (road.way() == Atlas.Way.HIGHWAY || road.way() == Atlas.Way.DIRT && gone % 40 < 24) {
							ink(image, (int) (u(x) * SIZE), (int) (v(z) * SIZE), 0x6B5A40, 110);
						}
						continue;
					}
					dot(image, road.way(), (int) (u(x) * SIZE), (int) (v(z) * SIZE), gone);
				}
			}
		}
	}

	private static void dot(NativeImage image, Atlas.Way way, int px, int py, double gone) {
		switch (way) {
			case HIGHWAY -> {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dy = -1; dy <= 1; dy++) {
						ink(image, px + dx, py + dy, 0x7A2A1C, dx == 0 && dy == 0 ? 255 : 190);
					}
				}
			}
			case DIRT -> {
				ink(image, px, py, 0x4A3620, 240);
				ink(image, px + 1, py, 0x4A3620, 170);
			}
			case FOREST -> {
				if (gone % 62 < 40) {
					ink(image, px, py, 0x4A3620, 220);
				}
			}
			case PATH -> {
				if (gone % 36 < 13) {
					ink(image, px, py, 0x4A3620, 220);
				}
			}
			case ICE -> {
				if (gone % 48 < 26) {
					ink(image, px, py, 0x2F4672, 220);
				}
			}
		}
	}

	private static void ink(NativeImage image, int x, int y, int rgb, int alpha) {
		if (x >= 0 && y >= 0 && x < SIZE && y < SIZE) {
			image.setPixelRGBA(x, y, abgr(Math.max(alpha, image.getPixelRGBA(x, y) >>> 24), rgb));
		}
	}
}
