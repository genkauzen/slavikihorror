package ru.slaviki.horror.gear.client;

import java.util.List;

import net.minecraft.resources.ResourceLocation;

/** На чём рисуются экраны приборов: игра или картинка в файле (tools/gear). Поэтому макет и игра выглядят одинаково. */
public interface Canvas {
	int width();

	int height();

	void rect(int x, int y, int w, int h, int argb);

	/** Текст без тени. scale - во сколько раз крупнее обычного */
	void text(String text, float x, float y, int argb, float scale);

	int textWidth(String text);

	List<String> wrap(String text, int width);

	/** Кусок картинки uvwh (в пикселях картинки tw на th) в прямоугольник xywh, умноженный на argb. За краем картинка повторяется. */
	void picture(ResourceLocation id, int x, int y, int w, int h, float u, float v, int uw, int vh, int tw, int th, int argb);

	String tr(String key, Object... args);

	default void text(String text, float x, float y, int argb) {
		text(text, x, y, argb, 1);
	}

	default void centered(String text, float x, float y, int argb, float scale) {
		text(text, x - textWidth(text) * scale / 2, y, argb, scale);
	}

	default void outline(int x, int y, int w, int h, int argb) {
		rect(x, y, w, 1, argb);
		rect(x, y + h - 1, w, 1, argb);
		rect(x, y + 1, 1, h - 2, argb);
		rect(x + w - 1, y + 1, 1, h - 2, argb);
	}

	/** Рамка из картинки: углы целые, стороны и середина повторяются */
	default void frame(ResourceLocation id, int w, int h, int size, int b) {
		int mid = size - 2 * b;
		int[] xs = {0, b, w - b}, ys = {0, b, h - b}, ws = {b, w - 2 * b, b}, hs = {b, h - 2 * b, b}, uv = {0, b, size - b};
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				if (i == 1 && j == 1) {
					continue;     // там экран
				}
				for (int x = 0; x < ws[i]; x += mid) {
					for (int y = 0; y < hs[j]; y += mid) {
						int pw = Math.min(i == 1 ? mid : b, ws[i] - x), ph = Math.min(j == 1 ? mid : b, hs[j] - y);
						picture(id, xs[i] + x, ys[j] + y, pw, ph, uv[i], uv[j], pw, ph, size, size, -1);
					}
				}
			}
		}
	}

	/** Телевизионный снег. seed меняется каждый кадр */
	default void snow(int x, int y, int w, int h, float alpha, int seed) {
		if (alpha > .01f) {
			picture(NOISE, x, y, w, h, seed * 37 % 128, seed * 71 % 128, w, h, 128, 128, (int) (Math.min(1, alpha) * 255) << 24 | 0xFFFFFF);
		}
	}

	ResourceLocation NOISE = ResourceLocation.fromNamespaceAndPath("slaviki_gear", "textures/gui/noise.png");
}
