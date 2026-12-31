package ru.slaviki.horror.client.intruder;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ru.slaviki.horror.intruder.Feast;

/**
 * Что осталось от камеры после каждого укуса. Модель головки режется на кубики в полпикселя, и зубы выгрызают их с той стороны, где объектив:
 * край рваный, а внутри видно начинку. Уменьшать целую камеру нельзя, это не еда, а фокус. Без классов игры, как Fingers.
 */
public final class Remains {
	/** Сторона кубика, пиксели модели */
	private static final float CELL = .5f;
	/** Начинка: тёмный пластик, плата, медь */
	private static final int[] INSIDE = {0xFF2B2B2D, 0xFF1D1E20, 0xFF35503A, 0xFF7A5230, 0xFF3A3A3E};
	/** Светлое место текстуры, которое красится под начинку, пиксели развёртки */
	private static final float BARE_U = 13.5f, BARE_V = 1.5f;

	/** Четырёхугольники, по 4 вершины: x y z u v nx ny nz, блоки от оси штатива, объектив в -Z. Краска - одна на четырёхугольник */
	public record Shape(float[] vertices, int[] colors) {
	}

	private record Box(float[] from, float[] to, float[][] uv) {
	}

	/** Север, восток, юг, запад, верх, низ: как грани в модели */
	private static final String[] SIDES = {"north", "east", "south", "west", "up", "down"};
	private static final int[][] OUT = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

	private final Shape[] shapes = new Shape[Feast.BITES];

	/** model - models/block/camera_head.json, pivot - высота оси штатива в пикселях */
	public Remains(Reader model, float pivot) {
		List<Box> boxes = new ArrayList<>();
		for (JsonElement one : JsonParser.parseReader(model).getAsJsonObject().getAsJsonArray("elements")) {
			JsonObject box = one.getAsJsonObject(), faces = box.getAsJsonObject("faces");
			float[][] uv = new float[6][];
			for (int i = 0; i < 6; i++) {
				uv[i] = floats(faces.getAsJsonObject(SIDES[i]).get("uv"));
			}
			boxes.add(new Box(floats(box.get("from")), floats(box.get("to")), uv));
		}
		for (int bites = 0; bites < shapes.length; bites++) {
			shapes[bites] = cut(boxes, bites, pivot);
		}
	}

	/** Остаток после стольких укусов, 0 - целая */
	public Shape after(int bites) {
		return shapes[bites];
	}

	private static float[] floats(JsonElement list) {
		float[] out = new float[list.getAsJsonArray().size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = list.getAsJsonArray().get(i).getAsFloat();
		}
		return out;
	}

	/** Съеден ли кубик с серединой здесь (пиксели) */
	private static boolean gone(float x, float y, float z, int bites) {
		if (bites == 0) {
			return false;
		}
		// след зубов: дуга, утопленная посередине, и по краю зубцы
		float dx = x - 8 + (bites % 2 == 0 ? .9f : -.7f), dy = y - 12.4f, hollow = 1.5f * (float) Math.exp(-(dx * dx + dy * dy) / 5), teeth = Math.abs(((x * .9f + bites * .37f) % 1.4f) - .7f);
		float ragged = ((Math.round(x * 2) * 7349 ^ Math.round(y * 2) * 9151 ^ bites * 3571) >>> 3 & 7) / 7f * .8f;
		return z < 2.6f + Feast.eaten(bites) * 16 + hollow - .75f + teeth - ragged * .6f;
	}

	private static Shape cut(List<Box> boxes, int bites, float pivot) {
		List<float[]> quads = new ArrayList<>();
		List<Integer> colors = new ArrayList<>();
		for (Box box : boxes) {
			int[] n = new int[3];
			float[] step = new float[3];
			for (int a = 0; a < 3; a++) {
				n[a] = bites == 0 ? 1 : Math.max(1, Math.round((box.to[a] - box.from[a]) / CELL));
				step[a] = (box.to[a] - box.from[a]) / n[a];
			}
			for (int i = 0; i < n[0]; i++) {
				for (int j = 0; j < n[1]; j++) {
					for (int k = 0; k < n[2]; k++) {
						float x = box.from[0] + i * step[0], y = box.from[1] + j * step[1], z = box.from[2] + k * step[2];
						if (gone(x + step[0] / 2, y + step[1] / 2, z + step[2] / 2, bites)) {
							continue;
						}
						for (int side = 0; side < 6; side++) {
							int[] out = OUT[side];
							int ni = i + out[0], nj = j + out[1], nk = k + out[2];
							boolean skin = ni < 0 || nj < 0 || nk < 0 || ni >= n[0] || nj >= n[1] || nk >= n[2];
							if (skin || gone(x + step[0] * (.5f + out[0]), y + step[1] * (.5f + out[1]), z + step[2] * (.5f + out[2]), bites)) {
								quads.add(face(box, side, x, y, z, step, skin, pivot));
								int hash = (i * 31 + j) * 31 + k;
								colors.add(skin ? -1 : INSIDE[(hash * 0x9E3779B9 >>> 28) % INSIDE.length]);
							}
						}
					}
				}
			}
		}
		float[] all = new float[quads.size() * 32];
		for (int i = 0; i < quads.size(); i++) {
			System.arraycopy(quads.get(i), 0, all, i * 32, 32);
		}
		return new Shape(all, colors.stream().mapToInt(Integer::intValue).toArray());
	}

	/** Углы грани против часовой стрелки, если смотреть снаружи */
	private static final int[][][] CORNERS = {
			{{1, 1, 0}, {1, 0, 0}, {0, 0, 0}, {0, 1, 0}}, {{1, 1, 1}, {1, 0, 1}, {1, 0, 0}, {1, 1, 0}}, {{0, 1, 1}, {0, 0, 1}, {1, 0, 1}, {1, 1, 1}},
			{{0, 1, 0}, {0, 0, 0}, {0, 0, 1}, {0, 1, 1}}, {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}}, {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}}};

	private static float[] face(Box box, int side, float x, float y, float z, float[] step, boolean skin, float pivot) {
		float[] out = new float[32];
		for (int c = 0; c < 4; c++) {
			int[] at = CORNERS[side][c];
			float px = x + at[0] * step[0], py = y + at[1] * step[1], pz = z + at[2] * step[2];
			// доля вдоль грани от её левого верхнего угла, как кладёт развёртку игра
			float right = (px - box.from[0]) / (box.to[0] - box.from[0]), up = (py - box.from[1]) / (box.to[1] - box.from[1]), deep = (pz - box.from[2]) / (box.to[2] - box.from[2]);
			float s = side == 0 ? 1 - right : side == 1 ? 1 - deep : side == 2 ? right : side == 3 ? deep : right, t = side < 4 ? 1 - up : side == 4 ? deep : 1 - deep;
			float[] uv = box.uv[side];
			float u = skin ? uv[0] + (uv[2] - uv[0]) * s : BARE_U, v = skin ? uv[1] + (uv[3] - uv[1]) * t : BARE_V;
			float[] vertex = {(px - 8) / 16, (py - pivot) / 16, (pz - 8) / 16, u / 16, v / 16, OUT[side][0], OUT[side][1], OUT[side][2]};
			System.arraycopy(vertex, 0, out, c * 8, 8);
		}
		return out;
	}
}
