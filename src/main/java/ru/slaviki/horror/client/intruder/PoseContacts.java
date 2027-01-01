package ru.slaviki.horror.client.intruder;

import java.util.ArrayList;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Формы блоков в осях мира относительно видимых ног. Мир опрашиваем один раз до расчёта позы. */
public final class PoseContacts implements Skeleton.Contacts {
	private static final float GAP = .003f;
	private final ArrayList<Box> blocks = new ArrayList<>();
	private final ArrayList<Box> near = new ArrayList<>();
	private final Matrix4f model = new Matrix4f(), back = new Matrix4f();
	private final Matrix4f joint = new Matrix4f(), inverse = new Matrix4f();
	private final Vector3f point = new Vector3f(), shift = new Vector3f();
	private final Vector3f min = new Vector3f(), max = new Vector3f();
	private float floor, roof;
	private int count;

	public void begin(float yaw, float width, float height) {
		model.rotationY(-yaw).scale(width, height, width).invert(back);
		count = 0;
		floor = -4;
		roof = 6;
	}

	public void add(double x, double y, double z, double endX, double endY, double endZ) {
		if (count == blocks.size()) blocks.add(new Box());
		Box b = blocks.get(count++);
		b.lo.set((float)x, (float)y, (float)z);
		b.hi.set((float)endX, (float)endY, (float)endZ);
		if (x < .31 && endX > -.31 && z < .31 && endZ > -.31) {
			if (endY <= 1) floor = Math.max(floor, (float)endY);
			if (y >= 1) roof = Math.min(roof, (float)y);
		}
	}

	/** Пока серверная поза ещё догоняет движение, под притолокой уже надо сложиться. */
	public float bend() {
		return Math.clamp((3.98f - roof) * .52f, 0, 1);
	}

	@Override
	public void bind(Matrix4f root) {
		model.mul(root, joint).invert(inverse);
	}

	@Override
	public void fit(Vector3f pivot, Vector3f offset, float radius) {
		point.set(pivot).add(offset);
		joint.transformPosition(point);
		shift.set(point);
		slide(point, radius, blocks, count);
		inverse.transformDirection(point.sub(shift));
		pivot.add(point);
	}

	/** Сначала кости и суставы. Остаток проверяем на настоящей коже после мимики и сгиба пальцев. */
	public void startPart() {
		min.set(Float.POSITIVE_INFINITY);
		max.set(Float.NEGATIVE_INFINITY);
	}

	public void include(Vector3f vertex) {
		model.transformPosition(vertex, point);
		min.min(point);
		max.max(point);
	}

	public boolean touches() {
		near.clear();
		for (int i = 0; i < count; i++) {
			Box b = blocks.get(i);
			if (b.hi.x < Math.min(min.x, 0) || b.lo.x > Math.max(max.x, 0)
					|| b.hi.z < Math.min(min.z, 0) || b.lo.z > Math.max(max.z, 0)
					|| b.hi.y < Math.min(min.y, roof - .02f) || b.lo.y > Math.max(max.y, floor + .02f)) continue;
			near.add(b);
		}
		return !near.isEmpty();
	}

	public boolean blocked(Vector3f vertex, float radius) {
		model.transformPosition(vertex, point);
		return slide(point, radius, blocks, count);
	}

	public void guard(Vector3f vertex) {
		model.transformPosition(vertex, point);
		if (slide(point, 0, near, near.size())) back.transformPosition(point, vertex);
	}

	/** Луч от свободной вертикали тела ловит и тонкую панель, даже если кончик уже с другой стороны.
	 * Убираем только движение по нормали. Кисть может скользить вдоль стекла и огибать угол. */
	private boolean slide(Vector3f p, float radius, ArrayList<Box> boxes, int size) {
		boolean moved = false;
		for (int pass = 0; pass < 3; pass++) {
			float bottom = floor + radius + .02f, top = roof - radius - .02f;
			float y = bottom < top ? Math.clamp(p.y, bottom, top) : (roof + floor) * .5f;
			float dy = p.y - y, first = 1, stop = 0;
			int face = -1;
			for (int k = 0; k < size; k++) {
				Box box = boxes.get(k);
				Vector3f a = box.lo, b = box.hi;
				if (Math.min(p.x, 0) > b.x + radius || Math.max(p.x, 0) < a.x - radius
						|| Math.min(p.z, 0) > b.z + radius || Math.max(p.z, 0) < a.z - radius
						|| Math.min(p.y, y) > b.y + radius || Math.max(p.y, y) < a.y - radius) continue;
				// Вплотную к стене расширенная форма может накрыть начало луча.
				// Тогда уступаем только доступный зазор, иначе пропустим стену целиком.
				float pad = radius;
				if (radius > 0) {
					float gap = Math.max(Math.max(a.x, -b.x), Math.max(a.z, -b.z));
					gap = Math.max(gap, Math.max(a.y - y, y - b.y));
					pad = Math.clamp(gap - GAP, 0, radius);
				}
				float entry = -1, exit = first, plane = 0;
				int axis = -1;
				for (int i = 0; i < 3; i++) {
					float delta = i == 1 ? dy : p.get(i);
					if (Math.abs(delta) < 1e-6f) continue;
					float origin = i == 1 ? y : 0;
					float low = a.get(i) - pad, high = b.get(i) + pad;
					float edge = delta > 0 ? low : high;
					float t = (edge - origin) / delta;
					if (t > entry) {
						entry = t;
						axis = i;
						plane = edge - Math.copySign(GAP, delta);
					}
					exit = Math.min(exit, ((delta > 0 ? high : low) - origin) / delta);
				}
				if (entry >= 0 && entry < exit) {
					first = entry;
					face = axis;
					stop = plane;
				}
			}
			if (face < 0) break;
			p.setComponent(face, stop);
			moved = true;
		}
		return moved;
	}

	private static final class Box {
		final Vector3f lo = new Vector3f(), hi = new Vector3f();
	}
}
