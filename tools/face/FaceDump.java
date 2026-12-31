import java.nio.file.*;
import java.util.*;

import ru.slaviki.horror.client.intruder.Face;
import ru.slaviki.horror.intruder.Mood;

/** Лицо в каждом состоянии и насколько плавно оно меняется. Запуск: tools/face.sh */
public class FaceDump {
	public static void main(String[] args) throws Exception {
		Map<String, List<float[]>> parts = new LinkedHashMap<>();
		List<float[]> part = null;
		for (String line : Files.readAllLines(Path.of(args[0]))) {
			String[] p = line.split(" ");
			if (p[0].equals("o")) parts.put(p[1], part = new ArrayList<>());
			else if (p[0].equals("v")) part.add(new float[]{Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])});
		}
		Face face = new Face();
		int bad = 0;
		for (String name : new String[]{"head", "jaw"}) {
			float[] v = flat(parts.get(name));
			Face.Rig rig = new Face.Rig(v, 0, v.length / 8, name.equals("jaw"));
			boolean same = Arrays.equals(v, rig.shape(new float[Face.SHAPES * 2]));
			System.out.println(name + ": спокойное лицо " + (same ? "совпало один в один, вершин " + v.length / 8 : "НЕ СОВПАЛО"));
			bad += same ? 0 : 1;
			for (Mood mood : Mood.values()) for (int k = 0; k < (mood == Mood.WEARS ? 3 : 1); k++) {
				Face one = new Face();
				float time = mood == Mood.WEARS ? 1 + 2.1f * (k * 2 + 1) - .1f : 6;
				for (int i = 0; i < time * 60; i++) one.tick(mood, 0, 0, 1 / 60f);
				StringBuilder out = new StringBuilder();
				float[] s = rig.shape(one.weights);
				for (int i = 0; i < s.length; i += 8) out.append(s[i]).append(' ').append(s[i + 1]).append(' ').append(s[i + 2]).append('\n');
				Files.writeString(Path.of(args[1], mood + (k > 0 ? "" + (k + 1) : "") + "_" + name + ".txt"), out.toString());
			}
		}
		// плавность: сколько секунд до половины гримасы, есть ли рывки
		System.out.println("состояние   появилось через  половина через  ушло через  рывок за кадр");
		for (Mood mood : Mood.values()) {
			if (mood == Mood.EMPTY) continue;
			face = new Face();
			float first = -1, half = -1, gone = -1, jerk = 0, top = 0;
			float[] was = new float[16], step = new float[16];
			List<Float> size = new ArrayList<>();
			for (int i = 0; i < 60 * 14; i++) {
				float t = i / 60f;
				face.tick(t < 6 ? mood : Mood.EMPTY, 0, 0, 1 / 60f);
				float sum = 0;
				for (int k = 0; k < 16; k++) {
					float d = face.weights[k] - was[k];
					jerk = Math.max(jerk, Math.abs(d - step[k]));
					step[k] = d; was[k] = face.weights[k]; sum += Math.abs(was[k]);
				}
				size.add(sum);
				if (t < 6) top = Math.max(top, sum);
				if (first < 0 && sum > .05f) first = t;
				if (t > 6 && gone < 0 && sum < .5f * size.get(359)) gone = t - 6;
			}
			for (int i = 0; i < size.size() && half < 0; i++) if (size.get(i) > top / 2) half = i / 60f;
			boolean ok = mood == Mood.SCREAM ? half < .25f : first >= 1 && half - first > .2f && gone > 1.5f && jerk < .02f;
			bad += ok ? 0 : 1;
			System.out.printf("%-10s %14.2f %15.2f %11.2f %14.3f  %s%n", mood, first, half, gone, jerk, ok ? "хорошо" : "ПЛОХО");
		}
		System.out.println(bad == 0 ? "лицо: всё в пределах" : "лицо: плохо " + bad);
		System.exit(bad == 0 ? 0 : 1);
	}

	static float[] flat(List<float[]> v) {
		float[] out = new float[v.size() * 8];
		for (int i = 0; i < v.size(); i++) System.arraycopy(v.get(i), 0, out, i * 8, 3);
		return out;
	}
}
