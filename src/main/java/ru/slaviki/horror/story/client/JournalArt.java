package ru.slaviki.horror.story.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import ru.slaviki.horror.gear.client.Canvas;
import ru.slaviki.horror.gear.client.Paper;
import ru.slaviki.horror.gear.client.Paper.Icon;
import ru.slaviki.horror.story.Facts;
import ru.slaviki.horror.story.Notes;
import ru.slaviki.horror.story.Sites;

import static ru.slaviki.horror.gear.client.Paper.*;

/**
 * Папка следователя. Вкладка «Дело» имеет два разворота:
 * 1) «Сейчас» (главная цель Lead, дела, Хвосты) и «На сегодня» (2 вылазки с доски, поручение к ночи, эфир);
 * 2) «Сводка» (три вещи, сеть, зацепки, ящик смены, помощники, мини-карта).
 */
public final class JournalArt {
	public static final int TABS = 5;
	private static final Icon[] ICONS = {Icon.CASE, Icon.EYE, Icon.PEOPLE, Icon.PIN, Icon.PAPERS};
	private static final String[] NAMES = {"case", "him", "crew", "places", "papers"};
	private static final int[] TINTS = {0xFFD9C49A, 0xFFC99E86, 0xFFB9C0A0, 0xFFA9B8C0, 0xFFCDB487};
	private static final Map<String, Icon> KINDS = Map.ofEntries(Map.entry(Sites.TOWERS, Icon.TOWERS), Map.entry(Sites.CASTLE, Icon.CASTLE), Map.entry(Sites.CAMP, Icon.TENT), Map.entry(Sites.CRYPT, Icon.CRYPT), Map.entry(Sites.HUT, Icon.HUT),
			Map.entry(Sites.WELL, Icon.WELL), Map.entry(Sites.VILLAGE, Icon.VILLAGE), Map.entry(Sites.PERCH, Icon.PERCH), Map.entry(Sites.GATE, Icon.GATE), Map.entry(Sites.PIER, Icon.PIER), Map.entry(Sites.HALT, Icon.FIRE), Map.entry(Sites.RIDGE, Icon.ROPE),
			Map.entry(Sites.RINK, Icon.LAMP), Map.entry(Sites.BUS, Icon.BOX), Map.entry(Sites.RELAY, Icon.STATION), Map.entry(Sites.POST, Icon.PAPERS));
	private static final Map<String, Icon> FACTS = Map.ofEntries(Map.entry("door", Icon.DOOR), Map.entry("tea", Icon.CUP), Map.entry("words", Icon.WORDS), Map.entry("sensor", Icon.SENSOR), Map.entry("dog", Icon.DOG),
			Map.entry("count", Icon.COUNT), Map.entry("mirror", Icon.WINDOW), Map.entry("ladder", Icon.TOWERS), Map.entry("claws", Icon.WARN), Map.entry("flashes", Icon.LAMP), Map.entry("click", Icon.DOOR), Map.entry("dry", Icon.SNOWSHOE),
			Map.entry("face", Icon.FACE), Map.entry("fire", Icon.FIRE), Map.entry("call", Icon.CALL), Map.entry("between", Icon.BETWEEN), Map.entry("window", Icon.WINDOW), Map.entry("closet", Icon.CLOSET),
			Map.entry("power", Icon.POWER), Map.entry("hole", Icon.WELL), Map.entry("his_tower", Icon.WARN), Map.entry("yule", Icon.BETWEEN),
			Map.entry("hatch", Icon.HATCH), Map.entry("coat", Icon.COAT), Map.entry("iron", Icon.IRON), Map.entry("rules", Icon.RULES), Map.entry("things", Icon.THINGS), Map.entry("tomb", Icon.CASTLE),
			Map.entry("zip", Icon.ROPE), Map.entry("watch", Icon.FIRE), Map.entry("seat", Icon.COUNT), Map.entry("ridge", Icon.ROPE),
			Map.entry("skates", Icon.COUNT), Map.entry("fifth", Icon.PEOPLE), Map.entry("goodnight", Icon.RADIO), Map.entry("boots", Icon.SNOWSHOE),
			Map.entry("breakfast", Icon.CUP), Map.entry("lastword", Icon.WORDS), Map.entry("learns", Icon.RADIO), Map.entry("scratch", Icon.WARN),
			Map.entry("lamp", Icon.LAMP), Map.entry("newcrew", Icon.PEOPLE), Map.entry("halves", Icon.COUNT), Map.entry("apart", Icon.BETWEEN));
	private static final int[] GROUPS = {BLUE, RED, GREEN};
	private static final int ROWS = 17;

	/** page - разворот внутри вкладки; mouseX и mouseY - в единицах книги */
	public record State(CompoundTag view, int tab, int page, int mouseX, int mouseY) {
	}

	private final Paper p;
	private final Canvas c;
	private final CompoundTag view;
	private final int[] notes;
	private final int page;
	private int pages = 1;

	private JournalArt(Canvas canvas, State s) {
		p = new Paper(canvas, s.mouseX, s.mouseY);
		c = canvas;
		view = s.view;
		notes = view.getIntArray("Notes");
		page = s.page;
	}

	public static Paper draw(Canvas canvas, State s) {
		JournalArt art = new JournalArt(canvas, s);
		String[] names = new String[TABS];
		for (int i = 0; i < TABS; i++) {
			names[i] = canvas.tr("journal.slaviki_story.tab." + NAMES[i]);
		}
		art.p.tabs(ICONS, names, TINTS, s.tab);
		art.p.picture("folder", 0, TOP, W, H - TOP);
		switch (s.tab) {
			case 1 -> art.him();
			case 2 -> art.crew();
			case 3 -> art.places();
			case 4 -> art.papers();
			default -> {
				art.pages = 2;
				if (art.page == 1) {
					art.summary();
				} else {
					art.first();
				}
			}
		}
		art.p.turn(art.page, art.pages);
		return art.p;
	}

	private String tr(String key, Object... args) {
		return c.tr("journal.slaviki_story." + key, args);
	}

	private String way(String key) {
		return c.tr("way.slaviki_story." + view.getInt(key));
	}

	private static String xz(int x, int z) {
		return "X " + x + ", Z " + z;
	}

	private static String xzCompact(int x, int z) {
		return "X" + x + " Z" + z;
	}

	// ---------- вкладка «Дело», разворот 1: «Сейчас» / «На сегодня» ----------

	private void first() {
		int act = view.getInt("Act");
		boolean won = view.getBoolean("Won");
		long day = view.getLong("Day");
		long wonDay = view.contains("WonDay") ? view.getLong("WonDay") : -1;
		int jan = wonDay > 0 ? (int) Math.max(1, day - wonDay + 1) : (int) Math.max(1, day - 31);
		int y = p.write(won ? tr("january", jan) : day > 31 ? tr("again") : tr("december", day), LEFT + 14, HEAD, WIDE - 14, FADED);
		y = p.head(tr(won ? "after" : "act_" + act), LEFT + 14, y + 1, WIDE - 14, RED);

		// главная цель (Lead)
		CompoundTag lead = view.contains("Lead", Tag.TAG_COMPOUND) ? view.getCompound("Lead") : null;
		String leadId = lead == null ? "" : lead.getString("Id");
		if (lead != null && !leadId.isEmpty()) {
			String goal = lead.contains("Arg")
					? c.tr("lead.slaviki_story." + leadId, lead.getInt("Arg"))
					: c.tr("lead.slaviki_story." + leadId);
			String step = lead.contains("Arg")
					? c.tr("lead.slaviki_story." + leadId + ".step", lead.getInt("Arg"))
					: c.tr("lead.slaviki_story." + leadId + ".step");
			int boxTop = y + 1;
			int goalRows = p.lines(goal, WIDE - 6);
			int stepRows = p.lines(step, WIDE - 6);
			boolean hasArrow = lead.contains("Way") && lead.contains("Far");
			String leadCoord = hasArrow && lead.contains("X") && lead.contains("Z") ? xz(lead.getInt("X"), lead.getInt("Z")) : "";
			int coordRows = leadCoord.isEmpty() ? 0 : 9;
			int boxH = (goalRows + stepRows) * 9 + (hasArrow ? 10 + coordRows : 0) + 5;
			p.canvas().rect(LEFT - 2, boxTop, WIDE + 2, boxH, 0x246A5236);
			p.canvas().outline(LEFT - 2, boxTop, WIDE + 2, boxH, 0x778A6E48);
			int ry = p.write(goal, LEFT + 1, boxTop + 3, WIDE - 6, RED);
			ry = p.write(step, LEFT + 1, ry, WIDE - 6, INK);
			if (hasArrow) {
				p.icon(Icon.way(lead.getInt("Way")), LEFT, ry - 2, 10, RED);
				ry = p.write(tr("far", lead.getInt("Far")), LEFT + 12, ry, WIDE - 15, RED);
				if (!leadCoord.isEmpty()) {
					p.write(leadCoord, LEFT + 12, ry, WIDE - 15, BLUE);
				}
			}
			y = boxTop + boxH + 4;
		}

		// список дел + хвосты + сноска
		ListTag tasks = view.getList("Tasks", Tag.TAG_COMPOUND);
		ListTag tails = view.getList("Tails", Tag.TAG_COMPOUND);
		List<String> foot = new ArrayList<>();
		if (view.getBoolean("Extra")) {
			foot.add(tr("extra"));
		}
		if (view.getBoolean("Finale")) {
			foot.add(tr("finale"));
		} else if (view.contains("Retry")) {
			foot.add(tr("retry", view.getLong("Retry")));
		} else if (view.contains("Early")) {
			foot.add(tr("early", view.getInt("Early")));
		} else if (view.contains("AutoDay")) {
			foot.add(tr("auto", view.getInt("AutoDay")));
		} else if (view.contains("Castle")) {
			String cText = tr("castle", way("Castle"), view.getInt("Far"));
			if (view.contains("CastleX") && view.contains("CastleZ")) {
				cText += " (" + xz(view.getInt("CastleX"), view.getInt("CastleZ")) + ")";
			}
			foot.add(cText);
		}
		int footH = 0;
		for (String line : foot) {
			footH += p.lines(line, WIDE) * 9 + 1;
		}
		// невыполненные дела (показываем сначала их, выполненные только если хватает места)
		int taskH = 0;
		int maxBottom = FOOT - 4 - footH;
		String skipId = leadTaskSkip(leadId);
		List<CompoundTag> pendingTasks = new ArrayList<>();
		List<CompoundTag> doneTasks = new ArrayList<>();
		for (int i = 0; i < tasks.size(); i++) {
			CompoundTag t = tasks.getCompound(i);
			if (t.getString("Id").equals(skipId)) {
				continue;
			}
			if (done(t)) {
				doneTasks.add(t);
			} else {
				pendingTasks.add(t);
			}
		}
		for (CompoundTag t : pendingTasks) {
			int need = p.lines(task(t), WIDE - 14) * 9 + 2;
			if (y + taskH + need <= maxBottom) {
				p.icon(Icon.BOX, LEFT - 1, y + taskH - 2, 11, INK);
				p.write(task(t), LEFT + 13, y + taskH, WIDE - 14, INK);
				taskH += need;
			}
		}
		y += taskH;
		for (CompoundTag t : doneTasks) {
			int need = p.lines(task(t), WIDE - 14) * 9 + 1;
			if (y + need <= maxBottom) {
				p.icon(Icon.DONE, LEFT - 1, y - 2, 11, GREEN);
				p.write(task(t), LEFT + 13, y, WIDE - 14, PALE);
				y += need;
			}
		}
		if (!tails.isEmpty() && y + 19 <= maxBottom) {
			y = p.write(tr("tails"), LEFT, y + 1, WIDE, FADED);
			for (int i = 0; i < tails.size() && i < 2; i++) {
				CompoundTag t = tails.getCompound(i);
				int need = p.lines(task(t), WIDE - 14) * 9 + 1;
				if (y + need <= maxBottom) {
					p.icon(Icon.BOX, LEFT - 1, y - 2, 11, FADED);
					p.write(task(t), LEFT + 13, y, WIDE - 14, FADED);
					y += need;
				}
			}
		}
		for (String line : foot) {
			y = p.write(line, LEFT, y + 1, WIDE, RED);
		}
		p.over = Math.max(p.over, y - FOOT);

		// правая страница: «На сегодня» (доска 2 вылазок + поручение к ночи + эфир)
		rightBoard();
	}

	private static String leadTaskSkip(String leadId) {
		return switch (leadId) {
			case "start_tower" -> "find_tower";
			case "start_power" -> "start_generator";
			case "start_note" -> "read_note";
			case "start_map" -> "read_map";
			case "net_line" -> "leave_line";
			case "net_known", "net_find" -> "three_towers";
			case "net_camp" -> "search_camp";
			case "net_answer" -> "answer_shift";
			case "stuck_sector" -> "hear_sector";
			case "stuck_castle" -> "find_castle";
			case "thing_rules" -> "know_rules";
			case "last_lay" -> "lay_things";
			case "after_line" -> "last_line";
			case "after_echo" -> "hear_echo";
			case "after_post" -> "foreign_post";
			case "after_book" -> "own_names";
			default -> "";
		};
	}

	private void rightBoard() {
		int ry = p.head(tr("board"), RIGHT + 14, HEAD, WIDE - 14, RED) + 1;
		int slip = errand();
		int airH = view.getBoolean("Shift") ? 20 : 0;
		int limit = slip - airH - 2;
		CompoundTag board = view.contains("Board", Tag.TAG_COMPOUND) ? view.getCompound("Board") : null;
		int doneToday = board == null ? 0 : board.getInt("Done");
		int cap = board == null ? 4 : Math.max(1, board.getInt("Cap"));
		if (doneToday >= cap) {
			ry = p.write(tr("enough"), RIGHT, ry, WIDE, GREEN) + 3;
		} else if (board != null) {
			for (String slot : new String[]{"Far", "Near"}) {
				if (!board.contains(slot, Tag.TAG_COMPOUND)) {
					continue;
				}
				CompoundTag o = board.getCompound(slot);
				String id = o.getString("Id");
				int have = o.getInt("Have"), goal = o.getInt("Goal");
				String text = c.tr("outing.slaviki_story." + id) + (goal > 1 ? " " + have + "/" + goal : "");
				int textRows = p.lines(text, WIDE - 16);
				String sub = "";
				if (o.getBoolean("HalfBoth")) {
					sub = "X " + o.getInt("X") + ", Z " + o.getInt("Z");
				} else if (o.contains("Half")) {
					sub = tr("half." + o.getString("Half"), o.getInt("Val"));
				} else if (o.getBoolean("NearEar")) {
					sub = tr("near.ear");
				}
				boolean hasArrow = o.contains("Way") && !o.getBoolean("NearEar");
				String dir = hasArrow ? (o.contains("Far") ? tr("far", o.getInt("Far")) : wayFrom(o.getInt("Way"))) : "";
				String oCoord = hasArrow && o.contains("X") && o.contains("Z") ? xz(o.getInt("X"), o.getInt("Z")) : "";
				int subRows = sub.isEmpty() ? 0 : p.lines(sub, WIDE - 16);
				int need = textRows * 9 + (hasArrow ? 10 + (oCoord.isEmpty() ? 0 : 9) : 0) + subRows * 9 + 6;
				if (ry + need > limit) {
					continue;
				}
				String site = o.getString("Site");
				p.icon(KINDS.getOrDefault(site, Icon.PIN), RIGHT - 2, ry - 2, 13, INK);
				int ny = p.write(text, RIGHT + 14, ry, WIDE - 16, INK);
				if (!sub.isEmpty()) {
					ny = p.write(sub, RIGHT + 14, ny, WIDE - 16, BLUE);
				}
				if (hasArrow) {
					p.icon(Icon.way(o.getInt("Way")), RIGHT + 13, ny - 2, 10, RED);
					ny = p.write(dir, RIGHT + 25, ny, WIDE - 27, RED);
					if (!oCoord.isEmpty()) {
						ny = p.write(oCoord, RIGHT + 25, ny, WIDE - 27, BLUE);
					}
				}
				ry = ny + 3;
				p.canvas().rect(RIGHT, ry - 2, WIDE, 1, 0x336A5236);
			}
		}
		if (view.getBoolean("Shift")) {
			air(RIGHT + 2, Math.min(ry, slip - 18));
		}
		p.over = Math.max(p.over, ry - slip - 2);
	}

	private String wayFrom(int dir) {
		return c.tr("way.slaviki_story." + dir);
	}

	private static boolean done(CompoundTag task) {
		return task.getInt("Have") >= task.getInt("Goal");
	}

	private String task(CompoundTag task) {
		return c.tr("task.slaviki_story." + task.getString("Id")) + (task.getInt("Goal") > 1 ? " " + task.getInt("Have") + "/" + task.getInt("Goal") : "");
	}

	/** Поручение к ночи - листок на скотче внизу правой страницы. Возвращает, где он начинается. */
	private int errand() {
		if (!view.contains("Errand")) {
			return FOOT;
		}
		int have = view.getInt("ErrandHave"), goal = view.getInt("ErrandGoal");
		boolean done = have >= goal, way = view.contains("ErrandWay");
		String name = c.tr("errand.slaviki_story." + view.getString("Errand")) + (goal > 1 ? " " + have + "/" + goal : "");
		String eCoord = way && view.contains("ErrandX") && view.contains("ErrandZ") ? xz(view.getInt("ErrandX"), view.getInt("ErrandZ")) : "";
		int rows = p.lines(name, WIDE - 22) + (way ? 1 + (eCoord.isEmpty() ? 0 : 1) : 0);
		int h = Math.max(46, rows * 9 + 22), y = FOOT - 11 - h;
		p.picture(id("slip"), RIGHT - 5, y, 136, h, -1);
		String today = tr("night");
		c.text(today, RIGHT + (WIDE - c.textWidth(today)) / 2f, y + 7, RED);
		p.icon(done ? Icon.DONE : Icon.BOX, RIGHT + 3, y + 16, 11, done ? GREEN : INK);
		int row = p.write(name, RIGHT + 17, y + 18, WIDE - 22, done ? PALE : INK);
		if (way) {
			p.icon(Icon.way(view.getInt("ErrandWay")), RIGHT + 3, row - 2, 11, RED);
			row = p.write(tr("far", view.getInt("ErrandFar")), RIGHT + 17, row, WIDE - 22, RED);
			if (!eCoord.isEmpty()) {
				p.write(eCoord, RIGHT + 17, row, WIDE - 22, BLUE);
			}
		}
		return y;
	}

	// ---------- вкладка «Дело», разворот 2: «Сводка» ----------

	private void summary() {
		int y = p.head(tr("things"), LEFT + 14, HEAD, WIDE - 14, RED) + 2;
		ListTag relics = view.getList("Relics", Tag.TAG_COMPOUND);
		for (int i = 0; i < relics.size(); i++) {
			CompoundTag r = relics.getCompound(i);
			String id = r.getString("Id");
			int state = r.getInt("State");
			Icon ic = switch (id) {
				case "ledger" -> Icon.PAPERS;
				case "soil" -> Icon.CRYPT;
				default -> Icon.WARN;
			};
			String status = switch (state) {
				case 4 -> tr("relic.laid");
				case 3 -> tr("relic.lost");
				case 2 -> tr("relic.found");
				case 1 -> tr("relic." + id);
				default -> tr("relic.unknown");
			};
			int color = state == 4 || state == 2 ? GREEN : state == 3 ? RED : state == 1 ? INK : FADED;
			p.icon(ic, LEFT - 2, y - 1, 13, color);
			int ny = p.write(c.tr("item.slaviki_story." + id), LEFT + 14, y, WIDE - 14, INK);
			ny = p.write(status, LEFT + 14, ny, WIDE - 14, color);
			if (state == 1 && r.contains("Way") && r.contains("Far")) {
				p.icon(Icon.way(r.getInt("Way")), LEFT + 13, ny - 2, 10, RED);
				ny = p.write(tr("far", r.getInt("Far")), LEFT + 25, ny, WIDE - 25, RED);
				if (r.contains("X") && r.contains("Z")) {
					ny = p.write(xz(r.getInt("X"), r.getInt("Z")), LEFT + 25, ny, WIDE - 25, BLUE);
				}
			}
			y = ny + 4;
		}
		y = p.head(tr("net"), LEFT + 14, y + 2, WIDE - 14, RED) + 1;
		y = p.write(tr("net.live", view.getInt("LiveTowers")), LEFT, y, WIDE, view.getInt("LiveTowers") >= 3 ? GREEN : INK) + 2;
		if (view.contains("NetWay") && view.contains("NetFar")) {
			String label = tr(view.getBoolean("NetDark") ? "net.dark" : "net.next");
			p.icon(Icon.way(view.getInt("NetWay")), LEFT - 1, y - 2, 11, RED);
			y = p.write(label + " - " + tr("far", view.getInt("NetFar")), LEFT + 12, y, WIDE - 12, RED);
			if (view.contains("NetX") && view.contains("NetZ")) {
				y = p.write(xz(view.getInt("NetX"), view.getInt("NetZ")), LEFT + 12, y, WIDE - 12, BLUE);
			}
		}
		p.over = Math.max(p.over, y - FOOT);

		// правая страница: «Зацепки» + мини-карта
		int ry = p.head(tr("clues"), RIGHT + 14, HEAD, WIDE - 14, RED) + 2;
		boolean castleKnown = view.getBoolean("CastleKnown");
		ry = p.write(castleKnown ? tr("clues.done") : tr("clues.need", view.getInt("NotesCount")), RIGHT, ry, WIDE, castleKnown ? GREEN : INK) + 3;
		if (view.contains("Cache", Tag.TAG_COMPOUND)) {
			CompoundTag cache = view.getCompound("Cache");
			ry = p.write(tr("cache", cache.getInt("X"), cache.getInt("Z"), cache.getInt("DaysLeft")), RIGHT, ry, WIDE, BLUE) + 3;
		} else {
			ry = p.write(tr("cache.none"), RIGHT, ry, WIDE, FADED) + 3;
		}
		int helpers = view.getInt("Helpers");
		ry = p.write(helpers > 0 ? tr("helpers", helpers) : tr("helpers.none"), RIGHT, ry, WIDE, helpers > 0 ? GREEN : FADED) + 3;
		if (view.getBoolean("Shift")) {
			ry = air(RIGHT + 2, ry + 2);
		}
		p.over = Math.max(p.over, ry - 150);
		map(RIGHT - 3, 152, 134, 56, "mini");
	}

	/** Чем больше узнали и чем он ближе, тем яснее снимок */
	private String portrait() {
		return Facts.known(notes).isEmpty() ? "him_0" : view.getInt("Act") < 3 ? "him_1" : "him_2";
	}

	/** Вход в эфир прежней смены */
	private int air(int x, int y) {
		boolean fresh = view.getBoolean("ShiftNew");
		String text = tr(fresh ? "shift_new" : "shift");
		int h = p.lines(text, WIDE - 14) * 9;
		boolean hover = p.spot(x - 2, y - 2, WIDE, h + 3, "shift", 0);
		p.icon(Icon.RADIO, x - 2, y - 2, 11, fresh || hover ? RED : INK);
		return p.write(text, x + 10, y, WIDE - 14, fresh || hover ? RED : BLUE);
	}

	/** Лист карты: всё, что известно, вписано в него целиком, север сверху */
	private void map(int x, int y, int w, int h, String sheet) {
		boolean small = sheet.equals("mini"), hover = small && p.spot(x, y, w, h, "tab", 3);
		p.picture(id(sheet), x, y, w, h, -1);
		ListTag places = view.getList("Places", Tag.TAG_COMPOUND);
		int hx = view.getInt("HereX"), hz = view.getInt("HereZ"), x0 = hx - 60, x1 = hx + 60, z0 = hz - 60, z1 = hz + 60;
		int count = Math.min(places.size(), small ? 7 : places.size());
		for (int i = 0; i < count; i++) {
			CompoundTag place = places.getCompound(i);
			x0 = Math.min(x0, place.getInt("X"));
			x1 = Math.max(x1, place.getInt("X"));
			z0 = Math.min(z0, place.getInt("Z"));
			z1 = Math.max(z1, place.getInt("Z"));
		}
		int size = small ? 11 : 13, edge = size / 2 + (small ? 3 : 6), under = small ? 15 : 0;
		double scale = Math.min((w - 2.0 * edge) / (x1 - x0), (h - 2.0 * edge - under) / (z1 - z0));
		double cx = x + w / 2.0 - (x0 + x1) / 2.0 * scale, cy = y + h / 2.0 + under / 2.0 - (z0 + z1) / 2.0 * scale;
		for (int i = count - 1; i >= 0; i--) {
			CompoundTag place = places.getCompound(i);
			boolean seen = place.getBoolean("Seen");
			p.icon(KINDS.getOrDefault(place.getString("Kind"), Icon.WHAT), (int) Math.round(cx + place.getInt("X") * scale) - size / 2, (int) Math.round(cy + place.getInt("Z") * scale) - size / 2, size, seen ? INK : 0xA06A5236);
		}
		p.icon(Icon.YOU, (int) Math.round(cx + hx * scale) - 4, (int) Math.round(cy + hz * scale) - 4, 9, RED);
		p.icon(Icon.N, x + w - 17, y + 6, 9, FADED);
		c.text(c.tr("map.slaviki_story.side.0"), x + w - 15, y + 15, FADED);
		if (small) {
			c.text(tr("been"), x + 8, y + 7, hover ? RED : FADED);
		}
	}

	// ---------- о нём ----------

	private void him() {
		List<Facts.Fact> known = Facts.known(notes);
		p.picture(id(portrait()), LEFT - 6, 24, 58, 70, -1);
		int x = LEFT + 54, y = p.head(tr("him"), x, HEAD + 2, WIDE - 54, RED);
		y = p.write(tr("him.count", known.size(), Facts.ALL.size()), x, y, WIDE - 54, INK) + 2;
		if (known.size() < Facts.ALL.size()) {
			p.write(tr("him.more"), x, y, WIDE - 54, FADED);
		}
		if (known.isEmpty()) {
			p.write(tr("him.empty"), RIGHT, HEAD, WIDE, FADED);
			return;
		}
		int column = 0, at = 98, group = -1;
		for (Facts.Fact fact : known) {
			String name = c.tr("fact.slaviki_story." + fact.id()), text = c.tr("fact.slaviki_story." + fact.id() + ".text");
			int need = (p.lines(name, WIDE - 16) + p.lines(text, WIDE - 16)) * 9 + 4;
			boolean fresh = fact.group() != group;
			if (at + need + (fresh ? 15 : 0) > FOOT - (column % 2 == 1 ? 8 : 0)) {
				column++;
				at = HEAD;
			}
			boolean here = column / 2 == page;
			int left = column % 2 == 0 ? LEFT : RIGHT;
			if (fresh) {
				group = fact.group();
				if (here) {
					p.head(tr("group." + group), left, at, WIDE, GROUPS[group]);
				}
				at += 15;
			}
			if (here) {
				boolean hover = p.spot(left - 2, at - 2, WIDE + 2, need - 1, "note", fact.source(notes));
				p.icon(FACTS.getOrDefault(fact.id(), Icon.WHAT), left - 2, at - 1, 15, GROUPS[group]);
				int row = p.write(name, left + 16, at, WIDE - 16, hover ? RED : INK);
				p.write(text, left + 16, row, WIDE - 16, FADED);
			}
			at += need;
		}
		pages = column / 2 + 1;
	}

	// ---------- смена ----------

	private void crew() {
		int[] air = view.getIntArray("Air");
		int[] blamed = view.getIntArray("CrewBlamed");
		int[] right = view.getIntArray("CrewRight");
		boolean roster = view.getBoolean("Roster");
		p.head(tr("crew"), LEFT + 14, HEAD, WIDE - 14, RED);
		for (int who = 0; who < 5; who++) {
			int left = who < 3 ? LEFT : RIGHT, top = who < 3 ? 40 + who * 61 : 25 + (who - 3) * 61;
			p.picture("face_" + who, left - 6, top, 44, 54);
			int x = left + 40, row = p.write(tr("crew." + who), x, top + 6, WIDE - 40, INK);
			if (roster || who == 4) {
				row = p.write(tr("crew." + who + ".habit"), x, row, WIDE - 40, who == 4 ? RED : FADED);
			} else {
				row = p.write(tr("crew.unknown"), x, row, WIDE - 40, PALE);
			}
			if (who < 4) {
				boolean heard = air.length > who && air[who] >= 0;
				String status = heard ? tr("crew.air", air[who]) : tr("crew.quiet");
				if (blamed.length > who && blamed[who] >= 2) {
					status = tr("crew.blamed");
				} else if (right.length > who && right[who] > 0) {
					status = tr("crew.trusted");
				}
				int color = blamed.length > who && blamed[who] >= 2 ? RED : heard || (right.length > who && right[who] > 0) ? GREEN : PALE;
				p.write(status, x, row, WIDE - 40, color);
			}
		}
		String hint = tr(roster ? "crew.check" : "crew.memo");
		int boxTop = 148, boxH = p.lines(hint, WIDE - 6) * 9 + 6;
		p.canvas().rect(RIGHT - 2, boxTop, WIDE + 2, boxH, 0x226A5236);
		p.canvas().outline(RIGHT - 2, boxTop, WIDE + 2, boxH, 0x666A5236);
		p.write(hint, RIGHT + 1, boxTop + 3, WIDE - 6, FADED);
		int y = boxTop + boxH + 5;
		if (view.getBoolean("Shift")) {
			air(RIGHT + 2, y);
		}
	}

	// ---------- места ----------

	private boolean isTarget(CompoundTag place) {
		int px = place.getInt("X"), pz = place.getInt("Z");
		if (view.contains("Lead", Tag.TAG_COMPOUND)) {
			CompoundTag lead = view.getCompound("Lead");
			if (lead.contains("X") && Math.hypot(px - lead.getInt("X"), pz - lead.getInt("Z")) < 48) {
				return true;
			}
		}
		if (view.contains("Board", Tag.TAG_COMPOUND)) {
			CompoundTag board = view.getCompound("Board");
			for (String slot : new String[]{"Far", "Near"}) {
				if (board.contains(slot, Tag.TAG_COMPOUND)) {
					CompoundTag o = board.getCompound(slot);
					if (o.contains("X") && !o.getBoolean("HalfBoth") && Math.hypot(px - o.getInt("X"), pz - o.getInt("Z")) < 48) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private void places() {
		ListTag raw = view.getList("Places", Tag.TAG_COMPOUND);
		List<CompoundTag> places = new ArrayList<>();
		for (int i = 0; i < raw.size(); i++) {
			places.add(raw.getCompound(i));
		}
		// цели текущего Lead и вылазок всегда сверху; последняя смерть / невыпотрошенное тело - самым первым
		places.sort(Comparator.comparing((CompoundTag tag) -> !isTarget(tag)));
		if (view.contains("LastDeath", Tag.TAG_COMPOUND)) {
			CompoundTag ld = view.getCompound("LastDeath").copy();
			ld.putString("Kind", "corpse");
			ld.putBoolean("Seen", true);
			places.addFirst(ld);
		}
		p.head(tr("been"), LEFT + 14, HEAD, WIDE - 14, RED);
		map(LEFT - 5, 44, 138, 138, "map");
		p.icon(Icon.YOU, LEFT, 186, 9, RED);
		p.write(tr("map.you_xz", view.getInt("HereX"), view.getInt("HereZ")), LEFT + 13, 187, WIDE - 13, INK);
		p.write(tr("map.heard"), LEFT, 198, WIDE, FADED);
		if (places.isEmpty()) {
			p.write(tr("map.empty"), RIGHT, HEAD, WIDE, FADED);
			return;
		}
		int rows = 7;
		pages = (places.size() + rows - 1) / rows;
		for (int i = 0; i < rows && page * rows + i < places.size(); i++) {
			CompoundTag place = places.get(page * rows + i);
			boolean seen = place.getBoolean("Seen");
			boolean isDeath = "corpse".equals(place.getString("Kind"));
			boolean target = isDeath || isTarget(place);
			int y = HEAD + i * 26;
			if (target && !isDeath) {
				p.icon(Icon.AIM, RIGHT - 4, y - 2, 21, RED);
			}
			p.icon(isDeath ? Icon.WARN : KINDS.getOrDefault(place.getString("Kind"), Icon.WHAT), RIGHT - 2, y, 17, isDeath ? RED : seen ? INK : 0xA06A5236);
			String title = isDeath ? tr(place.getBoolean("Dragged") ? "map.corpse_dragged" : "map.corpse")
					: c.tr("place.slaviki_story." + place.getString("Kind")) + (seen ? "" : " ?");
			p.write(title, RIGHT + 19, y, WIDE - 19, isDeath || target ? RED : seen ? INK : FADED);
			p.icon(Icon.way(place.getInt("Way")), RIGHT + 18, y + 9, 10, RED);
			String farText = tr("far", place.getInt("Far"));
			String at = xz(place.getInt("X"), place.getInt("Z"));
			if (c.textWidth(farText) + c.textWidth(at) > WIDE - 34) {
				farText = tr("far_short", place.getInt("Far"));
				at = xzCompact(place.getInt("X"), place.getInt("Z"));
			}
			c.text(farText, RIGHT + 30, y + 10, FADED);
			c.text(at, RIGHT + WIDE - c.textWidth(at), y + 10, isDeath ? RED : BLUE);
		}
	}

	// ---------- бумаги ----------

	private record Hover(String title, int x, int y) {
	}

	private void papers() {
		Hover whole = null;
		int y = p.head(tr("notes", notes.length, Notes.COUNT), LEFT + 14, HEAD, WIDE - 14, RED);
		if (notes.length == 0) {
			p.write(tr("notes.none"), LEFT, y + 4, WIDE, FADED);
		}
		int two = ROWS * 2 - 2;
		pages = Math.max(1, (notes.length + two - 1) / two);
		for (int i = 0; i < two && page * two + i < notes.length; i++) {
			int note = notes[page * two + i];
			boolean first = i < ROWS - 1;
			int x = first ? LEFT : RIGHT, at = first ? 46 + i * 11 : HEAD + (i - ROWS + 1) * 11;
			boolean hover = p.spot(x - 2, at - 2, WIDE + 2, 11, "note", note);
			p.icon(note < Notes.COUNT ? KINDS.getOrDefault(Notes.place(note), Icon.PAPERS) : Icon.PAPERS, x - 2, at - 2, 11, hover ? RED : FADED);
			String title = c.tr("note.slaviki_story." + note + ".title");
			if (hover) {
				whole = new Hover(title, x + 12, at);
			}
			if (c.textWidth(title) > WIDE - 12) {
				while (c.textWidth(title + "...") > WIDE - 12) {
					title = title.substring(0, title.length() - 1);
				}
				title = title.stripTrailing() + "...";
			}
			c.text(title, x + 12, at, hover ? RED : INK);
		}
		if (whole != null && c.textWidth(whole.title) > WIDE - 12) {
			int wide = c.textWidth(whole.title), x = Math.min(whole.x, RIGHT + WIDE + 4 - wide);
			c.rect(x - 3, whole.y - 3, wide + 6, 13, 0xFF8A6E48);
			c.rect(x - 2, whole.y - 2, wide + 4, 11, 0xFFE6D8AE);
			c.text(whole.title, x, whole.y, RED);
		}
	}
}
