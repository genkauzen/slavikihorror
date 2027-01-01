import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;
import ru.slaviki.horror.client.intruder.PoseContacts;
import ru.slaviki.horror.client.intruder.Skeleton;

/** Все вершины OBJ после смешения суставов и защиты кожи. Тонкое перекрытие можно пробить насквозь,
 * поэтому у пола, потолка и стекла проверяем и дальнюю сторону. Сцены PoseDump идут без поворота мира. */
final class SkinCheck {
	private final List<List<float[]>> parts = new ArrayList<>();
	private final Vector3f[] points;
	private final Vector3f normal = new Vector3f();
	private int frames, vertices;

	SkinCheck() throws IOException {
		for (String name : Skeleton.PARTS) parts.add(new ArrayList<>());
		int part = -1;
		try (var reader = Files.newBufferedReader(Path.of("src/main/resources/assets/slavikihorror/models/obj/intruder.obj"))) {
			for (String line; (line = reader.readLine()) != null; ) {
				if (line.startsWith("o ")) {
					part = List.of(Skeleton.PARTS).indexOf(line.substring(2).trim());
					if (part < 0) throw new AssertionError("Нет кости для " + line);
				} else if (line.startsWith("v ")) {
					String[] v = line.split(" ");
					// skin читает позицию и нормаль, для проверки координат направление нормали не важно.
					parts.get(part).add(new float[]{Float.parseFloat(v[1]), Float.parseFloat(v[2]), Float.parseFloat(v[3]), 0, 0, 0, 1, 0});
					vertices++;
				}
			}
		}
		if (parts.stream().anyMatch(List::isEmpty)) throw new AssertionError("Пустая часть модели");
		points = new Vector3f[parts.stream().mapToInt(List::size).max().orElseThrow()];
		for (int i = 0; i < points.length; i++) points[i] = new Vector3f();
	}

	void check(String name, int frame, Skeleton skeleton, PoseContacts contacts) {
		frames++;
		boolean ceiling = name.equals("slab") || name.equals("fold") && frame > 60;
		for (int part = 0; part < parts.size(); part++) {
			contacts.startPart();
			int count = 0;
			for (float[] v : parts.get(part)) {
				Vector3f point = points[count++];
				skeleton.skin(part, v, 0, point, normal);
				contacts.include(point);
			}
			boolean guard = contacts.touches();
			for (int i = 0; i < count; i++) {
				Vector3f p = points[i];
				if (guard) contacts.guard(p);
				// Независимая сверка с формами сцены, без повторного вызова guard.
				boolean inside = switch (name) {
					case "window" -> p.z > 1.5f && (Math.abs(p.x) > .5f || p.y < 1 || p.y > 2);
					case "knock" -> p.z > 1.5f;
					case "climb" -> p.z > .95f;
					case "peek_player", "peek_side" -> Math.abs(p.x) < .5f && p.z > 1 && p.z < 2;
					case "door" -> frame > 15 && frame < 66 && Math.abs(p.x) > .5f && Math.abs(p.z) < 1;
					default -> false;
				};
				if (!p.isFinite() || p.y < 0 || ceiling && p.y > 2 || inside) {
					throw new AssertionError(name + ", кадр " + frame + ", " + Skeleton.PARTS[part] + " " + p);
				}
			}
		}
	}

	void report() {
		System.out.println("Проверено вершин модели · " + vertices + ", кадров · " + frames);
	}
}
