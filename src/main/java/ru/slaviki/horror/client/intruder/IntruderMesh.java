package ru.slaviki.horror.client.intruder;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import ru.slaviki.horror.SlavikiHorror;

/**
 * Модель из Blender. vertices - вершины четвёрками, по 8 чисел: x y z u v nx ny nz.
 * Часть i (Skeleton.PARTS) занимает вершины с start[i] до start[i + 1].
 */
public record IntruderMesh(float[] vertices, int[] start) {
	private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "models/obj/intruder.obj");
	public static final IntruderMesh EMPTY = new IntruderMesh(new float[0], new int[Skeleton.PARTS.length + 1]);

	public static IntruderMesh load(ResourceManager manager) {
		return load(manager, MODEL, Skeleton.PARTS);
	}

	/** Другая модель тем же порядком: names - её части */
	static IntruderMesh load(ResourceManager manager, ResourceLocation model, String[] names) {
		List<float[]> v = new ArrayList<>();
		List<float[]> vt = new ArrayList<>();
		List<float[]> vn = new ArrayList<>();
		List<List<float[]>> parts = new ArrayList<>();
		for (int i = 0; i < names.length; i++) {
			parts.add(new ArrayList<>());
		}
		List<float[]> quads = null;
		try (BufferedReader reader = manager.openAsReader(model)) {
			for (String line; (line = reader.readLine()) != null; ) {
				String[] p = line.split(" ");
				switch (p[0]) {
					case "o" -> {
						int part = Arrays.asList(names).indexOf(p[1]);
						if (part < 0) {
							throw new IllegalStateException("В скелете нет части " + p[1]);
						}
						quads = parts.get(part);
					}
					case "v" -> v.add(floats(p));
					case "vt" -> vt.add(floats(p));
					case "vn" -> vn.add(floats(p));
					case "f" -> {
						// многоугольник веером из четырёхугольников; у треугольника последняя вершина повторяется
						for (int i = 2; i < p.length - 1; i += 2) {
							for (int k : new int[]{1, i, i + 1, Math.min(i + 2, p.length - 1)}) {
								String[] ref = p[k].split("/");
								float[] a = v.get(Integer.parseInt(ref[0]) - 1);
								float[] t = vt.get(Integer.parseInt(ref[1]) - 1);
								float[] n = vn.get(Integer.parseInt(ref[2]) - 1);
								quads.add(new float[]{a[0], a[1], a[2], t[0], 1 - t[1], n[0], n[1], n[2]});
							}
						}
					}
					default -> { }
				}
			}
		} catch (IOException e) {
			throw new IllegalStateException("Не читается модель " + model, e);
		}
		int[] start = new int[parts.size() + 1];
		for (int i = 0; i < parts.size(); i++) {
			start[i + 1] = start[i] + parts.get(i).size();
		}
		float[] result = new float[start[parts.size()] * 8];
		int at = 0;
		for (List<float[]> part : parts) {
			for (float[] vertex : part) {
				System.arraycopy(vertex, 0, result, at, 8);
				at += 8;
			}
		}
		return new IntruderMesh(result, start);
	}

	private static float[] floats(String[] parts) {
		float[] result = new float[parts.length - 1];
		for (int i = 0; i < result.length; i++) {
			result[i] = Float.parseFloat(parts[i + 1]);
		}
		return result;
	}
}
