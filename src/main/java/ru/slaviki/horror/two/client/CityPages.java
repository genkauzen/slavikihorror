package ru.slaviki.horror.two.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.client.Canvas;
import ru.slaviki.horror.gear.client.Paper;
import ru.slaviki.horror.gear.client.Paper.Icon;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.two.Leaf;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Missions;
import ru.slaviki.horror.two.TwoInit;
import ru.slaviki.horror.two.TwoNet;

import static ru.slaviki.horror.gear.client.Paper.*;

/** «Закрытый город» в журнале: дела, карта парка, люди с уликами, листы. Открывается красной закладкой внизу папки. */
public final class CityPages {
	public static final int PAGES = 4;
	private static final int MAP = 186, MAP_X = 12, MAP_Y = 27;
	private static final String[] PEOPLE = {"vera", "semyon", "kolya", "tikhon"};
	private static final String[] SHEETS = {"cases", "map", "people", "leaves"};

	private static CompoundTag view;
	/** Какое дело открыто справа; пусто - главное */
	private static String picked = "";
	private static long asked;

	private final Paper p;
	private final Canvas c;
	private final int mouseX, mouseY;
	private String hint;

	private CityPages(Canvas canvas, int mouseX, int mouseY) {
		p = new Paper(canvas, mouseX, mouseY);
		c = canvas;
		this.mouseX = mouseX;
		this.mouseY = mouseY;
	}

	static void take(CompoundTag next) {
		view = next;
	}

	/** Страница без игры, для проверки текстов: tools/papers */
	public static Paper sample(Canvas canvas, int page, CompoundTag data, String open) {
		view = data;
		picked = open;
		HudPlace.middle = true;      // строка подлиннее
		return draw(canvas, page, -1, -1);
	}

	/** Журнал открыли: попросить свежую картину */
	public static void ask() {
		asked = System.currentTimeMillis();
		TwoClient.act(TwoNet.VIEW, 0, "");
	}

	/** Глава идёт: закладку пора показать */
	public static boolean on() {
		return view != null && view.getBoolean("Begun");
	}

	/** Закладка торчит из-под нижнего края папки; открытая - длиннее */
	public static void ribbon(Paper p, boolean open) {
		Canvas c = p.canvas();
		String name = c.tr("two.journal.ribbon");
		int w = c.textWidth(name) + 22, x = W - w - 20, y = H - 14;
		boolean over = p.spot(x, y, w, 14, "city", 0);
		c.rect(x, y, w, open || over ? 14 : 12, 0xFF6E1F17);
		c.rect(x + 1, y, w - 2, open || over ? 13 : 11, open ? 0xFFA8382A : 0xFF8A2C20);
		p.icon(Icon.PIN, x + 3, y + 1, 11, 0xFFEBDDB4);
		c.text(name, x + 16, y + 3, 0xFFEBDDB4);
	}

	public static Paper draw(Canvas canvas, int page, int mouseX, int mouseY) {
		CityPages art = new CityPages(canvas, mouseX, mouseY);
		art.p.picture("folder", 0, TOP, W, H - TOP);
		int x = 8;
		for (int i = 0; i < PAGES; i++) {
			String name = canvas.tr("two.journal." + SHEETS[i]);
			int w = canvas.textWidth(name) + 12;
			boolean over = art.p.spot(x, 1, w, TOP, "sheet", i);
			canvas.rect(x, i == page ? 1 : 3, w, TOP + 2, i == page ? 0xFFE6D8AE : over ? 0xFFD9C696 : 0xFFC4AE7C);
			canvas.outline(x, i == page ? 1 : 3, w, TOP + 2, 0xFF8A6E48);
			canvas.text(name, x + 6, 6, i == page || over ? RED : INK);
			x += w + 3;
		}
		if (view == null) {
			return art.p;
		}
		switch (page) {
			case 1 -> art.map();
			case 2 -> art.people();
			case 3 -> art.leaves();
			default -> art.cases();
		}
		if (art.hint != null) {
			int w = canvas.textWidth(art.hint), hx = Math.min(mouseX + 8, W - w - 6);
			canvas.rect(hx - 3, mouseY - 13, w + 6, 13, 0xFF8A6E48);
			canvas.rect(hx - 2, mouseY - 12, w + 4, 11, 0xFFE6D8AE);
			canvas.text(art.hint, hx, mouseY - 10, INK);
		}
		return art.p;
	}

	private static ResourceLocation art(String path) {
		return ResourceLocation.fromNamespaceAndPath(TwoInit.ID, path);
	}

	private static List<String> strings(String key) {
		List<String> all = new ArrayList<>();
		for (Tag one : view.getList(key, Tag.TAG_STRING)) {
			all.add(one.getAsString());
		}
		return all;
	}

	private String tr(String key, Object... args) {
		return c.tr("two.journal." + key, args);
	}

	// ---------- дела ----------

	private void cases() {
		String main = view.getString("Main");
		List<String> closed = strings("Closed");
		String show = picked.isEmpty() ? main.isEmpty() ? closed.isEmpty() ? "" : closed.getLast() : main : picked;
		int y = p.head(tr("main"), LEFT + 14, HEAD, WIDE - 14, RED) + 1;
		CompoundTag goal = view.getCompound("Goal");
		if (!main.isEmpty()) {
			y = row(main, LEFT, y, Icon.AIM, main.equals(show));
			// шаги дела точками: сколько прошли и сколько ещё
			int steps = view.getInt("Steps");
			for (int i = 0; i < steps; i++) {
				c.rect(LEFT + 13 + i * 7, y, 5, 3, i < view.getInt("Step") ? GREEN : i == view.getInt("Step") ? RED : 0x556A5236);
			}
			y += 7;
		}
		String id = goal.getString("Kind") + ".slaviki_story." + goal.getString("Id");
		y = p.write(c.tr(id), LEFT + 2, y, WIDE - 4, INK);
		y = p.write(c.tr(id + ".step"), LEFT + 2, y + 1, WIDE - 4, FADED);
		if (goal.getInt("Goal") > 1) {
			y = p.write(c.tr("journal.slaviki_story.progress", goal.getInt("Have"), goal.getInt("Goal")), LEFT + 2, y, WIDE - 4, GREEN);
		}
		ListTag sides = view.getList("Side", Tag.TAG_COMPOUND);
		if (!sides.isEmpty()) {
			y = p.head(tr("side"), LEFT, y + 6, WIDE, RED) + 1;
			for (int i = 0; i < sides.size(); i++) {
				CompoundTag one = sides.getCompound(i);
				String name = one.getString("Case");
				boolean tracked = one.getBoolean("Tracked"), over = p.spot(LEFT + WIDE - 14, y - 2, 14, 13, "track:" + name, 0);
				p.icon(Icon.EYE, LEFT + WIDE - 13, y - 2, 12, tracked ? RED : over ? INK : PALE);
				if (over) {
					hint = tr(tracked ? "untrack" : "track");
				}
				y = row(name, LEFT, y, Icon.CASE, name.equals(show));
			}
		}
		if (!closed.isEmpty() && y < FOOT - 30) {
			y = p.head(tr("closed"), LEFT, y + 6, WIDE, GREEN) + 1;
			for (String one : closed) {
				if (y > FOOT - 20) {
					break;
				}
				y = row(one, LEFT, y, Icon.DONE, one.equals(show));
			}
		}
		String place = tr(HudPlace.middle() ? "hud.middle" : "hud.left");
		boolean over = p.spot(LEFT, FOOT - 9, c.textWidth(place) + 4, 11, "hud", 0);
		c.text(place, LEFT + 2, FOOT - 8, over ? RED : BLUE);

		if (show.isEmpty()) {
			p.write(tr("none"), RIGHT, HEAD, WIDE, FADED);
			return;
		}
		Mission mission = Missions.get(show);
		ResourceLocation drawing = art("textures/gui/case/" + (mission == null || mission.number == 0 ? "side_" + Math.floorMod(show.hashCode(), 3) : show) + ".png");
		String title = c.tr("two.case." + show), text = c.tr("two.case." + show + (closed.contains(show) ? ".after" : ".text"));
		// длинному рассказу рисунок уступает место: срезается поровну сверху и снизу
		int tall = Math.clamp(FOOT - HEAD - 10 - (p.lines(title, WIDE) + p.lines(text, WIDE)) * 9, 48, 96);
		c.rect(RIGHT - 1, HEAD - 3, 130, tall + 2, 0xFF8A6E48);
		c.picture(drawing, RIGHT, HEAD - 2, 128, tall, 0, (96 - tall) * 2, 512, tall * 4, 512, 384, -1);
		int ry = p.head(title, RIGHT, HEAD + tall + 4, WIDE, RED) + 1;
		ry = p.write(text, RIGHT, ry, WIDE, INK);
		p.over = Math.max(p.over, ry - FOOT);
	}

	private int row(String id, int x, int y, Icon icon, boolean open) {
		String name = c.tr("two.case." + id);
		boolean over = p.spot(x - 2, y - 2, WIDE - 14, 12, "pick:" + id, 0);
		p.icon(icon, x - 1, y - 2, 12, open || over ? RED : INK);
		c.text(name, x + 13, y, open || over ? RED : INK);
		return y + 12;
	}

	// ---------- карта ----------

	private int mapX(double x) {
		return MAP_X + (int) Math.round(ParkPaint.u(x) * MAP);
	}

	private int mapZ(double z) {
		return MAP_Y + (int) Math.round(ParkPaint.v(z) * MAP);
	}

	private void map() {
		if (System.currentTimeMillis() - asked > 2000) {
			ask();
		}
		c.rect(MAP_X - 2, MAP_Y - 2, MAP + 4, MAP + 4, 0xFF6A5236);
		c.picture(art("textures/gui/park.png"), MAP_X, MAP_Y, MAP, MAP, 0, 0, 744, 744, 744, 744, -1);
		c.rect(MAP_X, MAP_Y, MAP, MAP, 0x66E0CFA2);      // местность бледнее значков
		if (ParkPaint.ready(view.getLongArray("Seen"))) {
			c.picture(ParkPaint.ID, MAP_X, MAP_Y, MAP, MAP, 0, 0, ParkPaint.SIZE, ParkPaint.SIZE, ParkPaint.SIZE, ParkPaint.SIZE, -1);
		} else {
			c.rect(MAP_X, MAP_Y, MAP, MAP, 0xFFD6C49A);      // дороги ещё считаются: лист чистый
		}
		List<String> known = strings("Places");
		CompoundTag goal = view.getCompound("Goal");
		Place aim = goal.contains("X") ? near(goal.getInt("X"), goal.getInt("Z")) : null;
		int way = view.getInt("Way");
		Place over = null;
		for (Place place : Place.values()) {
			boolean seen = known.contains(place.id()), target = place == aim || place.ordinal() == way;
			if (!seen && !target) {
				continue;
			}
			int x = mapX(place.x), y = mapZ(place.z);
			boolean here = p.spot(x - 6, y - 6, 12, 12, "way", place.ordinal());
			c.rect(x - 5, y - 6, 11, 13, 0xA8E8DAB0);
			c.rect(x - 6, y - 5, 13, 11, 0xA8E8DAB0);
			if (target) {
				p.icon(Icon.AIM, x - 8, y - 8, 16, RED);
			}
			p.icon(seen ? icon(place) : Icon.WHAT, x - 5, y - 5, 11, here || target ? RED : INK);
			if (here) {
				over = place;
			}
		}
		ListTag lines = view.getList("Lines", Tag.TAG_COMPOUND);
		for (int i = 0; i < lines.size(); i++) {
			int[] at = lines.getCompound(i).getIntArray("At");
			if (at.length == 4) {
				line(at, lines.getCompound(i).getBoolean("His") ? RED : BLUE);
			}
		}
		// база: вышка и шахта
		p.icon(Icon.TOWERS, mapX(-63) - 5, mapZ(200) - 5, 11, GREEN);
		ListTag friends = view.getList("Friends", Tag.TAG_COMPOUND);
		for (int i = 0; i < friends.size(); i++) {
			CompoundTag friend = friends.getCompound(i);
			int x = mapX(friend.getInt("X")), y = mapZ(friend.getInt("Z"));
			c.rect(x - 1, y - 1, 3, 3, 0xFF6A1F17);
			c.rect(x, y, 1, 1, 0xFFEBDDB4);
			if (Math.abs(mouseX - x) < 4 && Math.abs(mouseY - y) < 4) {
				hint = friend.getString("Name");
			}
		}
		LocalPlayer me = Minecraft.getInstance() == null ? null : Minecraft.getInstance().player;
		if (me != null) {
			p.icon(Icon.YOU, mapX(me.getX()) - 4, mapZ(me.getZ()) - 4, 9, RED);
		}
		p.icon(Icon.N, MAP_X + MAP - 14, MAP_Y + 4, 10, FADED);

		int x = MAP_X + MAP + 10, wide = W - x - 14, y = HEAD;
		Place show = over != null ? over : way >= 0 ? Place.values()[way] : aim;
		if (show != null) {
			boolean seen = known.contains(show.id());
			y = p.write(c.tr("two.place." + show.id()), x, y, wide, RED);
			y = p.write(seen ? c.tr("two.place." + show.id() + ".line") : tr("unseen"), x, y + 2, wide, INK);
			if (me != null) {
				y = p.write(c.tr("journal.slaviki_story.far", (int) Math.round(Math.hypot(show.x - me.getX(), show.z - me.getZ()) / 10) * 10), x, y + 2, wide, BLUE);
			}
			y += 4;
		}
		if (way >= 0) {
			boolean off = p.spot(x - 2, y - 2, wide, 12, "way", -1);
			y = p.write(tr("way.off"), x, y, wide, off ? RED : BLUE) + 4;
		}
		int count = (int) known.stream().filter(one -> !one.isEmpty()).count();
		y = p.write(tr("found", count, Place.values().length), x, Math.max(y, 150), wide, GREEN);
		p.write(tr("map.help"), x, y + 3, wide, FADED);
	}

	/** Карандаш по линейке, обрезанный по листу */
	private void line(int[] at, int color) {
		double length = Math.hypot(at[2] - at[0], at[3] - at[1]);
		int steps = (int) (length / ParkPaint.SPAN * MAP);
		for (int i = 0; i <= steps; i++) {
			double k = i / (double) Math.max(1, steps);
			int x = mapX(at[0] + (at[2] - at[0]) * k), y = mapZ(at[1] + (at[3] - at[1]) * k);
			if (x >= MAP_X && y >= MAP_Y && x < MAP_X + MAP && y < MAP_Y + MAP) {
				c.rect(x, y, 1, 1, color);
			}
		}
	}

	private static Place near(int x, int z) {
		for (Place place : Place.values()) {
			if (Math.hypot(place.x - x, place.z - z) <= place.radius + 30) {
				return place;
			}
		}
		return null;
	}

	private static Icon icon(Place place) {
		return switch (place) {
			case KEDROVKA, NIZHNIE -> Icon.VILLAGE;
			case AUTOBASE -> Icon.KEY;
			case YOLOCHKA -> Icon.TENT;
			case SNEZHINKA -> Icon.SNOWSHOE;
			case VERSHINA -> Icon.TOWERS;
			case LESOPILKA -> Icon.THINGS;
			case ZAOZERYE -> Icon.PIER;
			case RADAR -> Icon.STATION;
			case STANCIYA -> Icon.CLOCK;
			case KARIER -> Icon.COAL;
			case ZARYANSK -> Icon.CASTLE;
			case REZIDENCIYA -> Icon.LAMP;
			case KONVOY -> Icon.COUNT;
			case MOST -> Icon.GATE;
			default -> Icon.HUT;
		};
	}

	// ---------- люди и улики ----------

	private void people() {
		int y = p.head(tr("people"), LEFT + 14, HEAD, WIDE - 14, RED) + 2;
		for (int i = 0; i < PEOPLE.length; i++) {
			c.picture(art("textures/gui/face/" + PEOPLE[i] + ".png"), LEFT - 4, y, 32, 40, 0, 0, 128, 160, 128, 160, -1);
			// «Женя Коль, кассета» - так его подписывает рация, здесь хватит имени
			int ty = p.write(c.tr("two.who." + PEOPLE[i]).split(",")[0], LEFT + 32, y + 1, WIDE - 32, INK);
			p.write(c.tr("two.who." + PEOPLE[i] + ".text"), LEFT + 32, ty, WIDE - 32, FADED);
			y += 45;
		}
		List<String> clues = strings("Clues");
		int ry = p.head(tr("clues"), RIGHT, HEAD, WIDE, RED) + 2;
		if (clues.isEmpty()) {
			p.write(tr("clues.none"), RIGHT, ry, WIDE, FADED);
		}
		// свежие сверху, сколько поместится
		for (String clue : clues.reversed()) {
			String text = c.tr(clue, "...");
			if (ry + p.lines(text, WIDE - 8) * 9 > FOOT - 4) {
				break;
			}
			c.rect(RIGHT, ry + 3, 3, 1, RED);
			ry = p.write(text, RIGHT + 7, ry, WIDE - 8, INK) + 3;
		}
	}

	// ---------- листы ----------

	private void leaves() {
		List<String> found = strings("Leaves");
		p.head(tr("leaves.count", found.size(), Leaf.ALL.size()), LEFT + 14, HEAD, WIDE - 14, RED);
		int n = 0, rows = (Leaf.ALL.size() + 1) / 2, step = Math.min(11, 180 / rows);
		for (Leaf leaf : Leaf.ALL) {
			int column = n / rows, x = column == 0 ? LEFT : RIGHT, y = HEAD + 16 + n % rows * step;
			n++;
			if (!found.contains(leaf.id())) {
				c.text("...", x + 13, y, PALE);
				continue;
			}
			boolean over = p.spot(x - 2, y - 2, WIDE, step, "leaf:" + leaf.id(), 0);
			p.icon(switch (leaf.paper()) {
				case "tape" -> Icon.TAPE;
				case "waybill" -> Icon.KEY;
				case "ledger" -> Icon.CLOCK;
				case "list" -> Icon.COUNT;
				case "poster" -> Icon.WARN;
				default -> Icon.PAPERS;
			}, x - 2, y - 2, step, over ? RED : FADED);
			String title = c.tr("leaf.slaviki_two." + leaf.id());
			String cut = title;
			for (int end = title.length() - 1; c.textWidth(cut) > WIDE - 14 && end > 0; end--) {
				cut = title.substring(0, end).stripTrailing().replaceAll("[,;:.«„\"-]+$", "") + "...";
			}
			c.text(cut, x + 13, y, over ? RED : INK);
			if (over && !cut.equals(title)) {
				hint = title;
			}
		}
	}

	/** Щелчок по странице; page - какую открыть дальше */
	public static int click(Paper.Spot spot, int page, net.minecraft.client.gui.screens.Screen from) {
		String act = spot.act(), rest = act.substring(act.indexOf(':') + 1);
		if (act.equals("sheet") && spot.arg() != page) {
			if (spot.arg() == 1) {
				asked = System.currentTimeMillis();
				TwoClient.act(TwoNet.MAP, 0, "");
			}
			TwoClient.paper();
			return spot.arg();
		} else if (act.startsWith("pick:")) {
			picked = rest;
			TwoClient.paper();
		} else if (act.startsWith("track:")) {
			TwoClient.act(TwoNet.TRACK, 0, rest);
		} else if (act.startsWith("leaf:")) {
			TwoClient.paper();
			Minecraft.getInstance().setScreen(new LeafScreen(rest, from));
		} else if (act.equals("way")) {
			TwoClient.act(TwoNet.WAY, spot.arg(), "");
		} else if (act.equals("hud")) {
			HudPlace.flip();
		}
		return page;
	}
}
