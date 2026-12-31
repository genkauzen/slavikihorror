import java.nio.file.*;
import java.util.*;

import org.joml.Vector3f;
import ru.slaviki.horror.client.intruder.Skeleton;

/** Сколько вершин модели торчит из-за ствола в 1 блок для человека в 9-17 блоках. Запуск: tools/hide.sh */
public class HideCheck {
	static double off;
	static final Map<String, List<Vector3f>> MESH = new LinkedHashMap<>();

	public static void main(String[] args) throws Exception {
		List<Vector3f> part = null;
		for (String line : Files.readAllLines(Path.of(args[0]))) {
			String[] p = line.split(" ");
			if (p[0].equals("o")) {
				MESH.put(p[1], part = new ArrayList<>());
			} else if (p[0].equals("v")) {
				part.add(new Vector3f(Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])));
			}
		}
		for (float behind : new float[]{1.25f, 1.5f}) {
			// запас: на сколько можно ошибиться местом вбок, пока ничего не торчит
			for (float slip = -.4f; slip < .41f; slip += .1f) {
				off = slip;
				System.out.println(String.format("за стволом %.2f, сбился вбок на %.1f: [0°] %s  [45°] %s", behind, slip, seen(behind, 0, 0), seen(behind, 0, 45)));
			}
			off = 0;
			for (float peek : new float[]{0, .6f, 1}) {
				StringBuilder out = new StringBuilder(String.format("за стволом %.1f, выглянул %.1f:", behind, peek));
				for (int turn : new int[]{0, 20, 45}) {
					out.append(String.format("  [%d°] %s", turn, seen(behind, peek, turn)));
				}
				System.out.println(out);
			}
		}
	}

	/** Худший случай по расстоянию и времени */
	static String seen(float behind, float peek, int turn) {
		Map<String, Integer> worst = new TreeMap<>();
		for (float far : new float[]{9, 13, 17}) {
			for (float time : new float[]{0, 2, 4}) {
				Skeleton skeleton = new Skeleton();
				Skeleton.State s = new Skeleton.State();
				s.time = time;
				s.turn = 1;
				s.peek = peek;
				s.grip = peek > 0 ? 1 : 0;
				skeleton.pose(s);
				double a = Math.toRadians(turn), cos = Math.cos(a), sin = Math.sin(a);
				double shift = peek > 0 ? (Math.abs(cos) + Math.abs(sin) - 1) / 2 : off;
				double ex = 0, ey = 1.62, ez = behind + far;
				MESH.forEach((name, all) -> {
					int i = Arrays.asList(Skeleton.PARTS).indexOf(name), count = 0;
					for (Vector3f v : all) {
						Vector3f at = skeleton.parts[i].transformPosition(new Vector3f(v));
						if (name.equals("body")) {
							at.lerp(skeleton.chest.transformPosition(new Vector3f(v)), Skeleton.chestShare(v.y));
						}
						if (!blocked(at.x + shift, at.y, at.z - behind, ex, ey, ez - behind, cos, sin)) {
							count++;
						}
					}
					worst.merge(name, 100 * count / Math.max(1, all.size()), Math::max);
				});
			}
		}
		worst.values().removeIf(x -> x == 0);
		return worst.toString();
	}

	/** Отрезок задевает ствол, повёрнутый к человеку углом */
	static boolean blocked(double x, double y, double z, double ex, double ey, double ez, double cos, double sin) {
		for (int i = 0; i <= 60; i++) {
			double t = i / 60. * .35, px = x + (ex - x) * t, pz = z + (ez - z) * t;
			if (Math.abs(px * cos + pz * sin) < .5 && Math.abs(pz * cos - px * sin) < .5) {
				return true;
			}
		}
		return false;
	}
}
