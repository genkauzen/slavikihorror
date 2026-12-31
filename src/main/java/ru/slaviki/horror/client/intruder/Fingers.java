package ru.slaviki.horror.client.intruder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;

/**
 * Пальцы одной кисти. В модели кисть - одна часть с застывшими пальцами: лежать на вещи она умела, а обхватить не могла.
 * Каждый палец находится по связным кускам сетки и гнётся в трёх суставах. Без классов игры, как Face.
 */
public final class Fingers {
	/** Костяшки: выше этого в покое - ладонь */
	private static final float KNUCKLES = 1.15f;
	/** Где на пальце два дальних сустава, доли длины */
	private static final float MIDDLE = .40f, LAST = .72f;

	private final float[] rest, shaped;
	/** Палец вершины: -1 ладонь, 0 большой, 1..4 от указательного к мизинцу. И как далеко она от костяшки, доля длины */
	private final int[] digit;
	private final float[] along;
	/** Костяшка каждого пальца и куда он от неё тянется */
	private final Vector3f[] root = new Vector3f[5], way = new Vector3f[5];
	private final Vector3f palm, across;
	private float curl, spread, thumb;

	/** vertices - вся модель, от from до to - вершины кисти на стороне i (-1 или 1) */
	public Fingers(float[] vertices, int from, int to, int i) {
		rest = Arrays.copyOfRange(vertices, from * 8, to * 8);
		shaped = rest.clone();
		int n = to - from;
		digit = new int[n];
		along = new float[n];
		Arrays.fill(digit, -1);
		palm = Skeleton.palm(i);
		across = Skeleton.along(i).cross(palm);
		List<List<Integer>> pieces = pieces(n), fingers = new ArrayList<>();
		List<Integer> big = null;
		for (List<Integer> piece : pieces) {
			float top = most(piece, 1), low = -most(piece, -1);
			if (top < KNUCKLES && top > KNUCKLES - .1f) {
				fingers.add(piece);
			} else if (top < 1.40f && low < 1 && top > KNUCKLES) {
				big = piece;
			}
		}
		if (fingers.size() != 4 || big == null) {
			return;       // другая модель: кисть останется цельной
		}
		// указательный - тот, что ближе к большому
		Vector3f near = tip(big, true);
		fingers.sort((a, b) -> Float.compare(tip(a, true).distance(near), tip(b, true).distance(near)));
		fingers.add(0, big);
		for (List<Integer> piece : pieces) {
			if (!fingers.contains(piece) && most(piece, 1) < 1) {
				// ноготь: к тому пальцу, чей конец ближе
				Vector3f base = tip(piece, true);
				int best = 1;
				for (int f = 2; f < 5; f++) {
					best = tip(fingers.get(f), false).distance(base) < tip(fingers.get(best), false).distance(base) ? f : best;
				}
				mark(piece, best);
			}
		}
		for (int f = 0; f < 5; f++) {
			root[f] = tip(fingers.get(f), true);
			mark(fingers.get(f), f);
		}
		for (int f = 0; f < 5; f++) {
			float far = 0;
			for (int v = 0; v < n; v++) {
				if (digit[v] == f && at(v).distance(root[f]) > far) {
					way[f] = at(v).sub(root[f]);
					far = way[f].length();
				}
			}
			way[f].div(far);
			for (int v = 0; v < n; v++) {
				along[v] = digit[v] == f ? at(v).distance(root[f]) / far : along[v];
			}
		}
	}

	private Vector3f at(int v) {
		return new Vector3f(rest[v * 8], rest[v * 8 + 1], rest[v * 8 + 2]);
	}

	private void mark(List<Integer> piece, int f) {
		piece.forEach(v -> digit[v] = f);
	}

	private float most(List<Integer> piece, int sign) {
		float most = -99;
		for (int v : piece) {
			most = Math.max(most, sign * rest[v * 8 + 1]);
		}
		return most;
	}

	/** Середина верхнего или нижнего края куска */
	private Vector3f tip(List<Integer> piece, boolean top) {
		float edge = top ? most(piece, 1) - .03f : .03f - most(piece, -1);
		Vector3f sum = new Vector3f();
		int n = 0;
		for (int v : piece) {
			if (top ? rest[v * 8 + 1] >= edge : rest[v * 8 + 1] <= edge) {
				sum.add(at(v));
				n++;
			}
		}
		return sum.div(n);
	}

	/** Связные куски сетки: вершины лежат четвёрками, одинаковые места - одна вершина */
	private List<List<Integer>> pieces(int n) {
		int[] up = new int[n];
		Map<Long, Integer> same = new HashMap<>();
		for (int v = 0; v < n; v++) {
			up[v] = v;
			long key = Math.round(rest[v * 8] * 1e4) * 73856093L ^ Math.round(rest[v * 8 + 1] * 1e4) * 19349663L ^ Math.round(rest[v * 8 + 2] * 1e4) * 83492791L;
			Integer twin = same.putIfAbsent(key, v);
			if (twin != null) {
				up[find(up, v)] = find(up, twin);
			}
			if (v % 4 != 0) {
				up[find(up, v)] = find(up, v - 1);
			}
		}
		Map<Integer, List<Integer>> pieces = new HashMap<>();
		for (int v = 0; v < n; v++) {
			pieces.computeIfAbsent(find(up, v), k -> new ArrayList<>()).add(v);
		}
		return new ArrayList<>(pieces.values());
	}

	private static int find(int[] up, int v) {
		while (up[v] != v) {
			v = up[v] = up[up[v]];
		}
		return v;
	}

	/**
	 * Согнуть пальцы. curl: 0 - как в модели, 1 - обхватил вещь толщиной с ладонь, минус - растопырил назад; spread разводит их веером;
	 * thumb: 1 - большой палец поперёк ладони, навстречу остальным. Раскладка ответа как у модели, 8 чисел на вершину.
	 */
	public float[] shape(float curl, float spread, float thumb) {
		if (root[4] == null || curl == 0 && spread == 0 && thumb == 0) {
			return rest;
		}
		if (this.curl == curl && this.spread == spread && this.thumb == thumb) {
			return shaped;
		}
		this.curl = curl;
		this.spread = spread;
		this.thumb = thumb;
		Vector3f p = new Vector3f(), nor = new Vector3f(), joint = new Vector3f();
		for (int v = 0; v < digit.length; v++) {
			int f = digit[v];
			if (f < 0) {
				continue;
			}
			p.set(rest[v * 8], rest[v * 8 + 1], rest[v * 8 + 2]);
			nor.set(rest[v * 8 + 5], rest[v * 8 + 6], rest[v * 8 + 7]);
			float far = along[v], size = f == 0 ? .42f : .58f;
			if (f == 0) {
				// большой отводится вбок и ложится поперёк
				bend(p, nor, joint.set(root[0]).fma(size * .5f, way[0]), across, thumb * 1.15f, share(far, .5f));
				bend(p, nor, root[0], palm, -thumb * .62f, share(far, 0));
				bend(p, nor, root[0], across, thumb * .30f, share(far, 0));
			} else {
				bend(p, nor, joint.set(root[f]).fma(size * LAST, way[f]), across, curl * (curl > 0 ? .75f : .30f), share(far, LAST));
				bend(p, nor, joint.set(root[f]).fma(size * MIDDLE, way[f]), across, curl * (curl > 0 ? 1.30f : .35f), share(far, MIDDLE));
				bend(p, nor, root[f], across, curl * (curl > 0 ? .22f : .55f), share(far, 0));
				bend(p, nor, root[f], palm, spread * (f - 2.5f) * .17f, share(far, 0));
			}
			shaped[v * 8] = p.x;
			shaped[v * 8 + 1] = p.y;
			shaped[v * 8 + 2] = p.z;
			shaped[v * 8 + 5] = nor.x;
			shaped[v * 8 + 6] = nor.y;
			shaped[v * 8 + 7] = nor.z;
		}
		return shaped;
	}

	/** Насколько вершина уже за суставом: кожа у него тянется, а не ломается */
	private static float share(float far, float joint) {
		float x = Math.max(0, Math.min(1, (far - joint) / .14f + .5f));
		return x * x * (3 - 2 * x);
	}

	private static void bend(Vector3f p, Vector3f normal, Vector3f joint, Vector3f axis, float angle, float share) {
		if (angle * share == 0) {
			return;
		}
		p.sub(joint).rotateAxis(angle * share, axis.x, axis.y, axis.z).add(joint);
		normal.rotateAxis(angle * share, axis.x, axis.y, axis.z);
	}
}
