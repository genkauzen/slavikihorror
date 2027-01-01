import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;

import ru.slaviki.horror.client.intruder.Muscles;
import ru.slaviki.horror.client.intruder.PoseContacts;
import ru.slaviki.horror.client.intruder.Skeleton;

/** Проигрывает цепочки действий на месте тем же кодом, что игра, и пишет позы кадров для render.py и clip.py. Ходьбу с настоящей землёй пишет tools/gait */
public class PoseDump {
	private static final int FPS = 30;

	private interface Script {
		/** t - секунды; возвращает скорость ходьбы в блоках в секунду */
		float at(float t, Muscles.Orders o, Skeleton.State s);
	}

	private record Clip(float seconds, Script script) {
	}

	public static void main(String[] args) throws Exception {
		SkinCheck skin = args.length > 1 && args[1].equals("check") ? new SkinCheck() : null;
		Map<String, Clip> clips = new LinkedHashMap<>();
		clips.put("walk", new Clip(4, (t, o, s) -> {
			o.head = (float) Math.toDegrees(t > 3 ? -.9f * Math.min(1, (t - 3) / .27f) : 0);
			return t < 2.4f ? 3.6f : 0;
		}));
		clips.put("run", new Clip(2, (t, o, s) -> {
			o.reach = t > .4f;
			return 8.5f;
		}));
		clips.put("door", new Clip(3, (t, o, s) -> {
			// проём в один блок: стенки в половине блока от середины
			o.bend = .69f;
			o.left = o.right = t > .5f && t < 2.2f ? .5f : 9;
			return 2;
		}));
		clips.put("breath", new Clip(4, (t, o, s) -> 0));
		// шея: набок в обе стороны, вниз, вверх, вбок
		clips.put("nod", new Clip(8, (t, o, s) -> {
			o.tilt = t > .5f && t < 2 ? .5f : t > 2 && t < 3.4f ? -.35f : 0;
			o.pitch = t > 4 && t < 5 ? .8f * Math.min(1, (t - 4) * 3) : t > 5 && t < 6 ? -.6f * Math.min(1, (t - 5) * 3) : 0;
			o.head = (float) Math.toDegrees(t > 6.2f ? 1.1f * Math.min(1, (t - 6.2f) * 3) : 0);
			o.tilt = t > 7 ? .4f : o.tilt;
			return 0;
		}));
		clips.put("fold", new Clip(4, (t, o, s) -> {
			o.bend = t > .6f ? 1 : 0;
			return 1.6f;
		}));
		clips.put("stoop", new Clip(3, (t, o, s) -> {
			o.bend = .5f;
			return t < 2 ? 2.2f : 0;
		}));
		clips.put("crawl", new Clip(3, (t, o, s) -> {
			o.bend = 1;
			o.crawl = true;
			return 2.6f;
		}));
		clips.put("mantle", new Clip(3.4f, (t, o, s) -> {
			// край на высоте 4: подошёл, ухватился, подтянулся, встал
			float up = t < .5f ? 0 : t > 2 ? 4 : 4 * (float) Math.pow((t - .5f) / 1.5f, 1.25);
			float in = Math.max(0, Math.min(1, (t - 1.7f) / .5f)) * 1.1f;
			o.climb = t > .1f && t < 2.2f;
			o.gripY = 4 - up;
			o.gripZ = .62f - in;
			o.bend = t < 1.9f ? 0 : t < 2.4f ? .6f : 0;
			return 0;
		}));
		Script peek = (t, o, s) -> {
			o.hide = true;
			o.peek = t < 1 ? .01f : t < 3.2f ? .6f : t < 4.2f ? .01f : t < 6 ? 1 : .01f;
			o.tilt = t > 4.2f && t < 6 ? -.22f : 0;
			o.jaw = t > 4.4f && t < 6 ? .4f : 0;
			return 0;
		};
		clips.put("peek_player", new Clip(7, peek));
		clips.put("peek_side", new Clip(7, peek));
		clips.put("knock", new Clip(5, (t, o, s) -> {
			o.bend = .2f;
			o.wall = 1.5f;
			o.tilt = t < 1.2f || t > 3.4f ? .35f : 0;
			o.head = (float) Math.toDegrees(t < 1.2f || t > 3.4f ? .5f : 0);
			o.knockY = t > 1.2f && t < 3.2f ? 1.75f : 0;
			for (float at : new float[]{2.13f, 2.4f, 2.93f}) {
				s.tap = Math.max(s.tap, Skeleton.tap(t - at + .1f));
			}
			return 0;
		}));
		clips.put("hold", new Clip(2, (t, o, s) -> {
			o.hold = t > .4f;
			o.jaw = t > .4f ? 1 : 0;
			o.bend = t > .4f ? .42f : 0;
			return 0;
		}));
		clips.put("climb", new Clip(3, (t, o, s) -> {
			o.climb = true;
			s.phase += .23f;
			return 0;
		}));
		clips.put("hang", new Clip(4, (t, o, s) -> {
			o.hang = true;
			o.head = 40 * (float) Math.sin(t * 2);
			return 0;
		}));
		clips.put("cross", new Clip(2, (t, o, s) -> {
			o.cross = t < 1.4f;
			o.tilt = .22f;
			o.pitch = t < .9f ? 1.0f : .1f;
			return 0;
		}));
		clips.put("window", new Clip(4, (t, o, s) -> {
			o.bend = .9f;
			o.wall = 1.5f;
			o.sill = t > .5f && t < 3.4f ? 1.15f : 0;
			o.jaw = t > 1.2f ? .5f : 0;
			o.tilt = t > 2.1f && t < 3.2f ? .18f : 0;
			return 0;
		}));
		// 1.0: замах, испуг от света, осмотр, возня у щитка
		clips.put("rear", new Clip(2.4f, (t, o, s) -> {
			o.gesture = t > .3f && t < 1.3f ? ru.slaviki.horror.intruder.Gesture.REAR : ru.slaviki.horror.intruder.Gesture.NONE;
			o.jaw = t > .3f ? .8f : 0;
			o.tilt = t < 1.3f ? .3f : 0;
			o.reach = t > 1.3f;
			return t > 1.3f ? 8.5f : 0;
		}));
		clips.put("flinch", new Clip(2, (t, o, s) -> {
			o.gesture = t > .3f && t < 1.2f ? ru.slaviki.horror.intruder.Gesture.FLINCH : ru.slaviki.horror.intruder.Gesture.NONE;
			o.jaw = t > .3f && t < 1.2f ? .35f : 0;
			return 0;
		}));
		clips.put("study", new Clip(5, (t, o, s) -> {
			o.bend = .8f;
			o.gesture = t > .6f && t < 4.2f ? ru.slaviki.horror.intruder.Gesture.STUDY : ru.slaviki.horror.intruder.Gesture.NONE;
			o.gestureY = .9f;
			o.pitch = .5f;
			o.tilt = t > 2 ? .35f : -.15f;
			return 0;
		}));
		clips.put("work", new Clip(4, (t, o, s) -> {
			o.bend = .55f;
			o.gesture = t > .4f && t < 3.4f ? ru.slaviki.horror.intruder.Gesture.WORK : ru.slaviki.horror.intruder.Gesture.NONE;
			o.gestureY = 1.3f;
			o.pitch = .4f;
			return 0;
		}));
		clips.put("slab", new Clip(4, (t, o, s) -> {
			o.head = 55 * (float)Math.sin(2 * t);
			o.reach = t > 1 && t < 3;
			o.jaw = t > 2 ? .8f : 0;
			return 1.6f;
		}));
		StringJoiner out = new StringJoiner(",\n", "{\n", "\n}\n");
		Map<String, StringBuilder> text = new LinkedHashMap<>();
		clips.forEach((name, clip) -> {
			StringBuilder rows = text.computeIfAbsent(name, n -> new StringBuilder());
			Muscles muscles = new Muscles();
			Muscles.Orders orders = new Muscles.Orders();
			Skeleton skeleton = new Skeleton();
			PoseContacts contacts = new PoseContacts();
			Skeleton.State s = muscles.state;
			StringJoiner frames = new StringJoiner(",\n", "[", "]");
			for (int f = 0; f < clip.seconds * FPS; f++) {
				float t = f / (float) FPS, dt = f == 0 ? 10 : 1f / FPS;
				s.time = t;
				s.breath = (float) -Math.cos(t * (name.equals("run") ? 9 : 2.4)) * (name.equals("run") ? 1 : .55f);
				s.tap = 0;
				float speed = clip.script.at(t, orders, s);
				float moved = speed / 20;
				float gait = moved < .2f ? moved / .2f : 1 + (moved - .2f) / .25f;
				s.speed += (gait - s.speed) * (float) (1 - Math.exp(-Math.min(dt, 1) * 7));
				s.phase += (float) (speed / FPS * Math.PI / ru.slaviki.horror.intruder.Gait.stride(s.speed, s.bend));
				muscles.tick(orders, dt);
				contacts.begin(0, 1, 1);
				contacts.add(-4, -.1875, -4, 4, 0, 4);
				if (name.equals("slab") || name.equals("fold") && f > 60) contacts.add(-4, 2, -4, 4, 2.5, 4);
				if (name.equals("door") && t > .5f && t < 2.2f) {
					contacts.add(-1.5, 0, -1, -.5, 4, 1);
					contacts.add(.5, 0, -1, 1.5, 4, 1);
				}
				if (name.startsWith("peek")) contacts.add(-.5, 0, 1, .5, 6, 2);
				if (name.equals("knock")) contacts.add(-2, 0, 1.5, 2, 4, 1.625);
				if (name.equals("window")) {
					contacts.add(-2.5, 0, 1.5, 2.5, 1, 2.5);
					contacts.add(-2.5, 2, 1.5, 2.5, 4, 2.5);
					contacts.add(-2.5, 1, 1.5, -.5, 2, 2.5);
					contacts.add(.5, 1, 1.5, 2.5, 2, 2.5);
				}
				if (name.equals("climb")) contacts.add(-2, 0, .95, 2, 7, 1.95);
				if (!orders.hang && !orders.climb) s.bend = Math.max(s.bend, contacts.bend());
				skeleton.pose(s, contacts);
				if (skin != null) skin.check(name, f, skeleton, contacts);
				rows.append("0 0 0 0");
				for (int i = 0; i <= Skeleton.PARTS.length; i++) {
					for (float v : (i < Skeleton.PARTS.length ? skeleton.parts[i] : skeleton.chest).get(new float[16])) {
						rows.append(' ').append(v);
					}
				}
				rows.append('\n');
				StringJoiner parts = new StringJoiner(", ", "{", "}");
				for (int i = 0; i < Skeleton.PARTS.length; i++) {
					StringJoiner row = new StringJoiner(",", "[", "]");
					for (float v : skeleton.parts[i].get(new float[16])) {
						if (!Float.isFinite(v)) {
							throw new IllegalStateException(name + " " + t + " " + Skeleton.PARTS[i]);
						}
						row.add(Float.toString(v));
					}
					parts.add("\"" + Skeleton.PARTS[i] + "\": " + row);
				}
				for (Map.Entry<String, org.joml.Matrix4f> extra : Map.of("chest", skeleton.chest).entrySet()) {
					StringJoiner row = new StringJoiner(",", "[", "]");
					for (float v : extra.getValue().get(new float[16])) {
						row.add(Float.toString(v));
					}
					parts.add("\"" + extra.getKey() + "\": " + row);
				}
				frames.add(parts.toString());
			}
			out.add("\"" + name + "\": " + frames);
		});
		if (skin != null) skin.report();
		Files.writeString(Path.of(args[0]), out.toString());
		for (Map.Entry<String, StringBuilder> one : text.entrySet()) {
			Files.writeString(Path.of(args[0]).resolveSibling(one.getKey() + ".txt"), one.getValue().toString());
		}
	}
}
