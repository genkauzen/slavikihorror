package ru.slaviki.horror.client.intruder;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

/**
 * Маска зайца на лице: три грани папье-маше, мордочка и два уха. Числа в осях головы модели (лицо смотрит в +z, глаза на y 3.26),
 * текстура hare_mask.png 64x64, 32 точки на блок. Вершины четвёрками, как в IntruderMesh: x y z u v nx ny nz.
 */
final class HareMask {
	static final float[] VERTICES = build();
	static final int COUNT = VERTICES.length / 8;

	private HareMask() {
	}

	private static float[] build() {
		List<float[]> out = new ArrayList<>();
		float top = 3.64f, low = 2.83f, front = .935f, back = .76f;
		// лицо: середина 12 точек, по бокам по 5, отогнуты назад
		quad(out, 5, 0, 17, 26, -.19f, top, front, .19f, top, front, .19f, low, front - .03f, -.19f, low, front - .03f);
		quad(out, 0, 0, 5, 26, -.37f, top - .03f, back, -.19f, top, front, -.19f, low, front - .03f, -.36f, low + .03f, back);
		quad(out, 17, 0, 22, 26, .19f, top, front, .37f, top - .03f, back, .36f, low + .03f, back, .19f, low, front - .03f);
		// мордочка: ящик 10x7, выступает на четыре точки
		float x = .155f, y1 = 3.1f, y0 = 2.89f, z0 = front - .02f, z1 = front + .12f;
		quad(out, 0, 30, 10, 37, -x, y1, z1, x, y1, z1, x, y0, z1, -x, y0, z1);
		quad(out, 12, 30, 16, 37, x, y1, z1, x, y1, z0, x, y0, z0, x, y0, z1);
		quad(out, 12, 30, 16, 37, -x, y1, z0, -x, y1, z1, -x, y0, z1, -x, y0, z0);
		quad(out, 12, 30, 16, 34, -x, y1, z0, x, y1, z0, x, y1, z1, -x, y1, z1);
		quad(out, 12, 33, 16, 37, -x, y0, z1, x, y0, z1, x, y0, z0, -x, y0, z0);
		quad(out, 4, 38, 6, 42, -.032f, y0 + .02f, z1 - .01f, .032f, y0 + .02f, z1 - .01f, .032f, y0 - .1f, z1 - .01f, -.032f, y0 - .1f, z1 - .01f);
		// уши: целое стоит, рваное завалено набок и назад
		quad(out, 24, 0, 32, 26, -.33f, 4.38f, .74f, -.08f, 4.42f, .74f, -.05f, 3.6f, .9f, -.3f, 3.56f, .87f);
		quad(out, 34, 0, 42, 26, .31f, 4.2f, .62f, .54f, 4.08f, .6f, .3f, 3.54f, .87f, .05f, 3.6f, .9f);
		float[] all = new float[out.size() * 8];
		for (int i = 0; i < out.size(); i++) {
			System.arraycopy(out.get(i), 0, all, i * 8, 8);
		}
		return all;
	}

	/** Углы: левый верхний, правый верхний, правый нижний, левый нижний, если смотреть снаружи. Лево - минус x */
	private static void quad(List<float[]> out, int u0, int v0, int u1, int v1, float... p) {
		Vector3f a = new Vector3f(p[0], p[1], p[2]), b = new Vector3f(p[3], p[4], p[5]), c = new Vector3f(p[6], p[7], p[8]);
		Vector3f normal = new Vector3f(c).sub(b).cross(new Vector3f(a).sub(b)).normalize().negate();
		float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
		for (int i = 0; i < 4; i++) {
			out.add(new float[]{p[i * 3], p[i * 3 + 1], p[i * 3 + 2], uv[i][0] / 64f, uv[i][1] / 64f, normal.x, normal.y, normal.z});
		}
	}
}
