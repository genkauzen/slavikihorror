import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import org.joml.Matrix4f;
import ru.slaviki.horror.client.intruder.*;
import ru.slaviki.horror.intruder.*;

/** FeastFilm модель.obj camera_head.json папка тик тик ...: кадры сцены для film.py */
public class FeastFilm {
	public static void main(String[] a) throws Exception {
		Table.load(a[0]);
		Path to = Path.of(a[2]);
		Files.createDirectories(to);
		Remains remains = new Remains(new FileReader(a[1]), 12.5f);
		TreeSet<Integer> wanted = new TreeSet<>();
		for (int i = 3; i < a.length; i++) {
			String[] p = a[i].split(":");       // 0:128:4 - от, до, шаг
			for (int t = Integer.parseInt(p[0]); t <= Integer.parseInt(p[p.length > 1 ? 1 : 0]); t += p.length > 2 ? Integer.parseInt(p[2]) : 1) wanted.add(t);
		}
		int n = Table.start[Table.start.length - 1];
		ByteBuffer head = ByteBuffer.allocate(8 + n * 8 + 4 * Table.start.length).order(ByteOrder.LITTLE_ENDIAN).putInt(n).putInt(Table.start.length);
		for (int s : Table.start) head.putInt(s);
		for (int i = 0; i < n; i++) head.putFloat(Table.mesh[i * 8 + 3]).putFloat(Table.mesh[i * 8 + 4]);
		Files.write(to.resolve("mesh.bin"), head.array());
		for (int b = 0; b < Feast.BITES; b++) {
			Remains.Shape shape = remains.after(b);
			ByteBuffer out = ByteBuffer.allocate(shape.vertices().length * 4 + shape.colors().length * 4).order(ByteOrder.LITTLE_ENDIAN);
			for (float v : shape.vertices()) out.putFloat(v);
			for (int c : shape.colors()) out.putInt(c);
			Files.write(to.resolve("camera" + b + ".bin"), out.array());
		}
		Table table = new Table();
		Face face = new Face();
		StringBuilder list = new StringBuilder();
		for (int tick = -20; tick <= Feast.END; tick++) {
			table.tick(tick);
			for (int f = 0; f < 3; f++) table.frame(f / 3f, tick + f / 3f);
			face.tick(Meal.mood(Math.max(0, tick)), 0, 0, .05f);
			if (!wanted.contains(tick)) continue;
			table.frame(0, tick);
			float[] v = table.shape(face.weights);
			ByteBuffer out = ByteBuffer.allocate(v.length * 4).order(ByteOrder.LITTLE_ENDIAN);
			for (float x : v) out.putFloat(x);
			Files.write(to.resolve("f" + tick + ".bin"), out.array());
			list.append(tick).append(' ').append(Feast.bites(tick));
			for (float x : table.camera().get(new float[16])) list.append(' ').append(x);
			list.append('\n');
		}
		Files.writeString(to.resolve("frames.txt"), list);
	}
}
