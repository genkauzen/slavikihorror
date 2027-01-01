import org.joml.Matrix4f;
import org.joml.Vector3f;
import ru.slaviki.horror.client.intruder.PoseContacts;

/** Те же два прохода, что у рендера: границы части, затем проверка её кожи. */
public final class ContactCheck {
	private static final PoseContacts scene = new PoseContacts();

	private static Vector3f skin(float x, float y, float z) {
		Vector3f v = new Vector3f(x, y, z);
		scene.startPart();
		scene.include(v);
		if (scene.touches()) scene.guard(v);
		if (!v.isFinite()) throw new AssertionError("координаты кожи");
		return v;
	}

	private static void near(float value, float expected) {
		if (Math.abs(value - expected) > .004f) throw new AssertionError(value + " вместо " + expected);
	}

	public static void main(String[] args) {
		// Голова и кисть под перевёрнутым телом. Плита тоньше длины пальца.
		for (int angle = 0; angle < 360; angle += 15) {
			scene.begin((float)Math.toRadians(angle), 1, 1);
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
				scene.add(x - .5, -.1875, z - .5, x + .5, 0, z + .5);
			}
			scene.bind(new Matrix4f().translation(0, 3.7f, 0).rotateZ((float)Math.PI));
			Vector3f hand = new Vector3f(.2f, 4.3f, .15f);
			scene.fit(hand, new Vector3f(0, .3f, 0), .08f);
			near(hand.y, 3.7f - .3f - .08f);
			near(skin(.7f, -1.23f, .3f).y, .003f);
			near(skin(.7f, .24f, .3f).y, .24f);
		}
		// Стекло с проёмом, рост и поворот при выходе из маскировки.
		scene.begin((float)Math.PI / 2, .8f, .7f);
		scene.add(-.61, 0, -1, -.50, 1, 1);
		scene.add(-.61, 2, -1, -.50, 4, 1);
		near(skin(0, 1, 1.4f).z, .497f / .8f);
		near(skin(0, 2, 1.4f).z, 1.4f);
		near(skin(0, 3, 1.4f).z, .497f / .8f);
		scene.begin(0, 1, 1);
		scene.add(-1, 2, -1, 1, 2.5, 1);
		near(scene.bend(), 1);
		near(skin(0, 3.6f, 0).y, 1.997f);
		scene.begin(0, 1, 1);
		near(scene.bend(), 0);
		near(skin(0, -1, 0).y, -1);
		scene.add(.32, 0, -1, 1.32, 4, 1);
		if (!scene.blocked(new Vector3f(.65f, 2, 0), .39f)) throw new AssertionError("стена у плеча");
		System.out.println("Контакты с блоками в норме");
	}
}
