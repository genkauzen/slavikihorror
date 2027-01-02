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
 * 1) «Сейчас» (главная цель) и «Заодно» (одно побочное дело), см. Goals;
 * 2) справка: три вещи с третьего акта, сеть, пока не сделана, зацепки, мини-карта.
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

	private static String xz(int x, int z) {
		return "X " + x + ", Z " + z;
	}

	private static String xzCompact(int x, int z) {
		return "X" + x + " Z" + z;
	}

	// ---------- вкладка «Дело», разворот 1: «Сейчас» / «Заодно» ----------

	private void first() {
		boolean won = view.getBoolean("Won");
		long day = view.getLong("Day");
		long wonDay = view.contains("WonDay") ? view.getLong("WonDay") : -1;
		int jan = wonDay > 0 ? (int) Math.max(1, day - wonDay + 1) : (int) Math.max(1, day - 31);
		int y = p.write(won ? tr("january", jan) : day > 31 ? tr("again") : tr("december", day), LEFT + 14, HEAD, WIDE - 14, FADED);
		y = p.head(tr("now"), LEFT + 14, y + 1, WIDE - 14, RED) + 2;
		if (view.contains("Lead", Tag.TAG_COMPOUND)) {
			y = card(view.getCompound("Lead"), LEFT, y);
		}
		p.over = Math.max(p.over, y - FOOT);

		int ry = p.head(tr("also"), RIGHT + 14, HEAD, WIDE - 14, RED) + 2;
		if (view.contains("Side", Tag.TAG_COMPOUND)) {
			ry = card(view.getCompound("Side"), RIGHT, ry);
		} else {
			ry = p.write(tr("nothing"), RIGHT, ry, WIDE, FADED);
		}
		boolean waiting = view.getBoolean("ShiftNew");
		if (waiting) {
			air(RIGHT + 2, FOOT - 22);
		}
		p.over = Math.max(p.over, ry - (waiting ? FOOT - 26 : FOOT));
	}

	/** Что, как и где. Возвращает, где кончилась карточка */
	private int card(CompoundTag goal, int x, int top) {
		String key = goal.getString("Kind") + ".slaviki_story." + goal.getString("Id");
		Object[] args = goal.contains("Arg") ? new Object[]{goal.getInt("Arg")} : new Object[0];
		int have = goal.getInt("Have"), want = goal.getInt("Goal");
		String name = c.tr(key, args), step = c.tr(key + ".step", args);
		String progress = goal.getBoolean("Timer") ? have > 0 || "watch".equals(goal.getString("Kind")) ? tr("left", want - have) : "" : want > 1 ? tr("progress", have, want) : "";
		String sub = goal.getBoolean("HalfBoth") ? xz(goal.getInt("X"), goal.getInt("Z"))
				: goal.contains("Half") ? tr("half." + goal.getString("Half"), goal.getInt("Val"))
				: goal.getBoolean("NearEar") ? tr("near.ear") : "";
		boolean way = goal.contains("Way") && !goal.getBoolean("NearEar");
		String dir = !way ? "" : goal.contains("Far") ? tr("far", goal.getInt("Far")) : c.tr("way.slaviki_story." + goal.getInt("Way"));
		String at = way && goal.contains("X") ? xz(goal.getInt("X"), goal.getInt("Z")) : "";
		int rows = p.lines(name, WIDE - 6) + p.lines(step, WIDE - 6) + (progress.isEmpty() ? 0 : 1) + (sub.isEmpty() ? 0 : p.lines(sub, WIDE - 6));
		int h = rows * 9 + (way ? 10 + (at.isEmpty() ? 0 : 9) : 0) + 7;
		p.canvas().rect(x - 2, top, WIDE + 2, h, 0x246A5236);
		p.canvas().outline(x - 2, top, WIDE + 2, h, 0x778A6E48);
		int y = p.write(name, x + 1, top + 3, WIDE - 6, RED);
		y = p.write(step, x + 1, y + 1, WIDE - 6, INK);
		if (!progress.isEmpty()) {
			y = p.write(progress, x + 1, y, WIDE - 6, GREEN);
		}
		if (!sub.isEmpty()) {
			y = p.write(sub, x + 1, y, WIDE - 6, BLUE);
		}
		if (way) {
			p.icon(Icon.way(goal.getInt("Way")), x, y - 1, 10, RED);
			y = p.write(dir, x + 12, y + 1, WIDE - 15, RED);
			if (!at.isEmpty()) {
				p.write(at, x + 12, y, WIDE - 15, BLUE);
			}
		}
		return top + h + 4;
	}

	// ---------- вкладка «Дело», разворот 2: «Сводка» ----------

	private void summary() {
		boolean things = view.getInt("Act") >= 3, net = !view.getBoolean("NetDone");
		int y = HEAD;
		if (things) {
			y = things(y) + 2;
		}
		if (net) {
			y = net(y);
		}
		p.over = Math.max(p.over, y - FOOT);

		// правая страница: «Зацепки» + мини-карта. Если слева пусто, зацепки переезжают туда
		boolean left = !things && !net;
		int x = left ? LEFT : RIGHT;
		int ry = p.head(tr("clues"), x + 14, HEAD, WIDE - 14, RED) + 2;
		boolean castleKnown = view.getBoolean("CastleKnown");
		ry = p.write(castleKnown ? tr("clues.done") : tr("clues.need", view.getInt("NotesCount")), x, ry, WIDE, castleKnown ? GREEN : INK) + 3;
		if (view.contains("Cache", Tag.TAG_COMPOUND)) {
			CompoundTag cache = view.getCompound("Cache");
			ry = p.write(tr("cache", cache.getInt("X"), cache.getInt("Z"), cache.getInt("DaysLeft")), x, ry, WIDE, BLUE) + 3;
		} else {
			ry = p.write(tr("cache.none"), x, ry, WIDE, FADED) + 3;
		}
		int helpers = view.getInt("Helpers");
		ry = p.write(helpers > 0 ? tr("helpers", helpers) : tr("helpers.none"), x, ry, WIDE, helpers > 0 ? GREEN : FADED) + 3;
		if (view.getBoolean("Shift")) {
			ry = air(x + 2, ry + 2);
		}
		p.over = Math.max(p.over, ry - (left ? FOOT : 150));
		map(RIGHT - 3, 152, 134, 56, "mini");
	}

	private int things(int top) {
		int y = p.head(tr("things"), LEFT + 14, top, WIDE - 14, RED) + 2;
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
		return y;
	}

	private int net(int top) {
		int y = p.head(tr("net"), LEFT + 14, top, WIDE - 14, RED) + 1;
		y = p.write(tr("net.live", view.getInt("LiveTowers")), LEFT, y, WIDE, view.getInt("LiveTowers") >= 3 ? GREEN : INK) + 2;
		if (view.contains("NetWay") && view.contains("NetFar")) {
			String label = tr(view.getBoolean("NetDark") ? "net.dark" : "net.next");
			p.icon(Icon.way(view.getInt("NetWay")), LEFT - 1, y - 2, 11, RED);
			y = p.write(label + " - " + tr("far", view.getInt("NetFar")), LEFT + 12, y, WIDE - 12, RED);
			if (view.contains("NetX") && view.contains("NetZ")) {
				y = p.write(xz(view.getInt("NetX"), view.getInt("NetZ")), LEFT + 12, y, WIDE - 12, BLUE);
			}
		}
		return y;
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
			if (view.getBoolean("Returned" + who)) {
				row = p.write(tr("crew.back." + who), x, row, WIDE - 40, GREEN);
				p.write(tr("crew.gift." + who), x, row, WIDE - 40, FADED);
				continue;
			}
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
		if (view.contains("Side", Tag.TAG_COMPOUND)) {
			CompoundTag side = view.getCompound("Side");
			if (side.contains("X") && !side.getBoolean("HalfBoth") && Math.hypot(px - side.getInt("X"), pz - side.getInt("Z")) < 48) {
				return true;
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
		// цели главного и побочного дела всегда сверху; последняя смерть / невыпотрошенное тело - самым первым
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
