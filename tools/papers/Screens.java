package ru.slaviki.horror.story.client;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.gear.client.Canvas;
import ru.slaviki.horror.gear.client.ManualArt;
import ru.slaviki.horror.gear.client.Paper;

/**
 * Журнал, инструкция и все записки картинками, тем же кодом, что в игре, но без неё. Заодно проверяет на трёх языках, что ни одна строка не вылезла за лист.
 * Запуск: tools/papers/screens.sh
 */
public final class Screens {
	private static final Path RES = Path.of("src/main/resources/assets");
	private static final Map<ResourceLocation, BufferedImage> PICTURES = new HashMap<>();
	private static final Map<Integer, Glyph> GLYPHS = new HashMap<>();
	private static ZipFile game;
	private static Path out;
	private static int bad;

	private record Glyph(BufferedImage sheet, int x, int y, int w, int h, int up, int advance) {
	}

	/** Экран монитора: dots - точек на единицу. Без картинки (измерить текст) - quiet. */
	private static final class Sheet implements Canvas {
		final BufferedImage image;
		final JsonObject lang = new JsonObject();
		final double dots;
		final int ox, oy;
		final Graphics2D g;

		Sheet(int w, int h, double dots, String lang) throws IOException {
			this.dots = dots;
			image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			ox = (int) ((w - Paper.W * dots) / 2);
			oy = (int) ((h - Paper.H * dots) / 2);
			g = image.createGraphics();
			g.setColor(new Color(0x1B1E1C));
			g.fillRect(0, 0, w, h);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			for (String ns : List.of("slaviki_gear", "slaviki_story")) {
				JsonParser.parseString(Files.readString(RES.resolve(ns + "/lang/" + lang + ".json"))).getAsJsonObject().entrySet().forEach(e -> this.lang.add(e.getKey(), e.getValue()));
			}
		}

		@Override
		public int width() {
			return Paper.W;
		}

		@Override
		public int height() {
			return Paper.H;
		}

		private int px(double x) {
			return ox + (int) Math.round(x * dots);
		}

		private int py(double y) {
			return oy + (int) Math.round(y * dots);
		}

		@Override
		public void rect(int x, int y, int w, int h, int argb) {
			g.setColor(new Color(argb, true));
			g.fillRect(px(x), py(y), px(x + w) - px(x), py(y + h) - py(y));
		}

		@Override
		public void text(String text, float x, float y, int argb, float scale) {
			double at = px(Math.round(x)), top = py(Math.round(y)), k = scale * dots;
			for (int code : text.codePoints().toArray()) {
				Glyph glyph = GLYPHS.get(code);
				if (glyph == null) {
					if (code != ' ') {
						throw new IllegalStateException("нет буквы " + Character.toString(code) + " в «" + text + "»");
					}
					at += 4 * k;
					continue;
				}
				for (int j = 0; j < glyph.h * k; j++) {
					for (int i = 0; i < glyph.w * k; i++) {
						int px = (int) at + i, py = (int) (top + (7 - glyph.up) * k) + j;
						if (glyph.sheet.getRGB(glyph.x + (int) (i / k), glyph.y + (int) (j / k)) >>> 24 > 100 && px >= 0 && py >= 0 && px < image.getWidth() && py < image.getHeight()) {
							image.setRGB(px, py, argb);
						}
					}
				}
				at += glyph.advance * k;
			}
		}

		@Override
		public int textWidth(String text) {
			return text.codePoints().map(code -> GLYPHS.containsKey(code) ? GLYPHS.get(code).advance : 4).sum();
		}

		@Override
		public List<String> wrap(String text, int width) {
			List<String> lines = new ArrayList<>();
			for (String part : text.split("\n", -1)) {
				String line = "";
				for (String word : part.split(" ")) {
					if (textWidth(word) > width) {
						bad++;
						System.out.println("слово шире строки: " + word + " " + textWidth(word) + ">" + width);
					}
					if (!line.isEmpty() && textWidth(line + " " + word) > width) {
						lines.add(line);
						line = word;
					} else {
						line = line.isEmpty() ? word : line + " " + word;
					}
				}
				lines.add(line);
			}
			return lines;
		}

		@Override
		public void picture(ResourceLocation id, int x, int y, int w, int h, float u, float v, int uw, int vh, int tw, int th, int argb) {
			BufferedImage from = PICTURES.computeIfAbsent(id, key -> load(key.getNamespace() + "/" + key.getPath()));
			double kx = (double) from.getWidth() / tw, ky = (double) from.getHeight() / th;
			int sw = Math.max(1, (int) Math.round(uw * kx)), sh = Math.max(1, (int) Math.round(vh * ky));
			BufferedImage part = from.getSubimage((int) (u * kx), (int) (v * ky), sw, sh);
			if (argb != -1) {
				BufferedImage tinted = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
				for (int j = 0; j < sh; j++) {
					for (int i = 0; i < sw; i++) {
						int c = part.getRGB(i, j), t = 0;
						for (int s = 0; s <= 24; s += 8) {
							t |= (c >>> s & 255) * (argb >>> s & 255) / 255 << s;
						}
						tinted.setRGB(i, j, t);
					}
				}
				part = tinted;
			}
			g.drawImage(part, px(x), py(y), px(x + w) - px(x), py(y + h) - py(y), null);
		}

		@Override
		public String tr(String key, Object... args) {
			if (!lang.has(key)) {
				throw new IllegalStateException("нет перевода " + key);
			}
			return String.format(lang.get(key).getAsString(), args);
		}

		void save(String name) throws IOException {
			ImageIO.write(image, "png", out.resolve(name + ".png").toFile());
		}
	}

	private static BufferedImage load(String path) {
		try {
			return ImageIO.read(RES.resolve(path).toFile());
		} catch (IOException e) {
			throw new IllegalStateException(path, e);
		}
	}

	private static void font() throws IOException {
		var providers = JsonParser.parseReader(new InputStreamReader(game.getInputStream(game.getEntry("assets/minecraft/font/include/default.json")), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers");
		for (var entry : providers) {
			JsonObject p = entry.getAsJsonObject();
			BufferedImage sheet = ImageIO.read(game.getInputStream(game.getEntry("assets/minecraft/textures/" + p.get("file").getAsString().substring(10))));
			var rows = p.getAsJsonArray("chars");
			int cell = sheet.getHeight() / rows.size();
			for (int r = 0; r < rows.size(); r++) {
				int[] codes = rows.get(r).getAsString().codePoints().toArray();
				int cw = sheet.getWidth() / codes.length;
				for (int i = 0; i < codes.length; i++) {
					int wide = 0;
					for (int x = 0; x < cw; x++) {
						for (int y = 0; y < cell; y++) {
							if (sheet.getRGB(i * cw + x, r * cell + y) >>> 24 != 0) {
								wide = x + 1;
							}
						}
					}
					if (codes[i] != 0 && wide > 0) {
						GLYPHS.putIfAbsent(codes[i], new Glyph(sheet, i * cw, r * cell, wide, cell, p.get("ascent").getAsInt(), wide + 1));
					}
				}
			}
		}
	}

	private static CompoundTag task(String id, int have, int goal) {
		CompoundTag tag = new CompoundTag();
		tag.putString("Id", id);
		tag.putInt("Have", have);
		tag.putInt("Goal", goal);
		return tag;
	}

	/** stage: 0 - только проснулись, 1 - середина, 2 - известно всё */
	private static CompoundTag view(int stage, String[] tasks, int[] goals, String errand) {
		CompoundTag view = new CompoundTag();
		view.putInt("Act", stage == 0 ? 1 : stage + 1);
		view.putLong("Day", new int[]{1, 9, 17}[stage]);
		ListTag list = new ListTag();
		for (int i = 0; i < tasks.length; i++) {
			list.add(task(tasks[i], stage > 0 && i == 0 ? goals[i] : goals[i] / 2, goals[i]));
		}
		view.put("Tasks", list);
		ListTag tails = new ListTag();
		if (stage == 2) {
			tails.add(task("three_towers", 2, 3));
		}
		view.put("Tails", tails);
		CompoundTag lead = new CompoundTag();
		lead.putString("Id", stage == 0 ? "start_tower" : stage == 1 ? "net_find" : "stuck_sector");
		lead.putInt("Way", 2);
		lead.putInt("Far", 250);
		lead.putInt("X", 60);
		lead.putInt("Z", -160);
		view.put("Lead", lead);
		CompoundTag board = new CompoundTag();
		board.putInt("Done", 0);
		board.putInt("Cap", 4);
		CompoundTag farOut = new CompoundTag();
		farOut.putString("Id", "well_light");
		farOut.putInt("Have", 0);
		farOut.putInt("Goal", 1);
		farOut.putString("Site", "well");
		farOut.putInt("Way", 4);
		farOut.putInt("Far", 250);
		farOut.putInt("X", -72);
		farOut.putInt("Z", 440);
		board.put("Far", farOut);
		CompoundTag nearOut = new CompoundTag();
		nearOut.putString("Id", "zip_rig");
		nearOut.putInt("Have", 0);
		nearOut.putInt("Goal", 1);
		board.put("Near", nearOut);
		view.put("Board", board);
		ListTag relics = new ListTag();
		String[] relicIds = {"ledger", "soil", "bell"};
		for (int i = 0; i < 3; i++) {
			CompoundTag r = new CompoundTag();
			r.putString("Id", relicIds[i]);
			r.putInt("State", stage == 0 ? 0 : stage == 1 ? i : 4 - i % 3);
			r.putInt("Way", i * 2);
			r.putInt("Far", 300 + i * 100);
			r.putInt("X", 210 + i * 120);
			r.putInt("Z", 30 - i * 80);
			relics.add(r);
		}
		view.put("Relics", relics);
		view.putInt("LiveTowers", stage + 1);
		view.putInt("NetWay", 3);
		view.putInt("NetFar", 450);
		view.putInt("NetX", 652);
		view.putInt("NetZ", 727);
		view.putBoolean("NetDark", stage == 1);
		view.putInt("NotesCount", stage == 0 ? 0 : stage == 1 ? 4 : 7);
		view.putBoolean("CastleKnown", stage == 2);
		view.putInt("Helpers", stage == 2 ? 2 : 0);
		if (stage == 1) {
			CompoundTag cache = new CompoundTag();
			cache.putInt("X", 140);
			cache.putInt("Z", -80);
			cache.putInt("DaysLeft", 3);
			view.put("Cache", cache);
		}
		view.putString("Errand", errand);
		view.putInt("ErrandHave", 0);
		view.putInt("ErrandGoal", 1);
		view.putInt("ErrandWay", 1);
		view.putInt("ErrandFar", 340);
		view.putInt("ErrandX", -205);
		view.putInt("ErrandZ", 274);
		int[] found = stage == 0 ? new int[0] : stage == 1 ? new int[]{0, 1, 2, 27, 3, 4, 31, 5, 33, 8, 29} : java.util.stream.IntStream.range(0, ru.slaviki.horror.story.Notes.COUNT).toArray();
		view.putIntArray("Found", found);
		view.putIntArray("Notes", java.util.Arrays.stream(found).sorted().toArray());
		view.putBoolean("Shift", stage > 0);
		view.putBoolean("ShiftNew", stage == 2);
		view.putBoolean("Roster", stage > 0);
		view.putIntArray("Air", stage == 0 ? new int[]{-1, -1, -1, -1, -1} : new int[]{8, -1, 6, 7, -1});
		view.putIntArray("CrewBlamed", stage == 2 ? new int[]{0, 2, 0, 0} : new int[]{0, 0, 0, 0});
		view.putIntArray("CrewRight", stage > 0 ? new int[]{1, 0, 1, 0} : new int[]{0, 0, 0, 0});
		view.putInt("HereX", 40);
		view.putInt("HereZ", -20);
		ListTag places = new ListTag();
		String[] kinds = {"towers", "hut", "well", "towers", "camp", "village", "pier", "castle", "gate"};
		int[][] at = {{60, -160}, {210, 30}, {-120, 90}, {330, -240}, {-260, -180}, {420, 160}, {-380, 60}, {-640, 420}, {520, -380}};
		for (int i = 0; i < (stage == 0 ? 0 : stage == 1 ? 6 : 9); i++) {
			CompoundTag place = new CompoundTag();
			place.putString("Kind", kinds[i]);
			place.putInt("X", at[i][0]);
			place.putInt("Z", at[i][1]);
			place.putBoolean("Seen", i % 3 != 2);
			place.putInt("Way", i % 8);
			place.putInt("Far", 125 + i * 75);
			places.add(place);
		}
		view.put("Places", places);
		if (stage == 1) {
			CompoundTag ld = new CompoundTag();
			ld.putInt("X", -142);
			ld.putInt("Y", 68);
			ld.putInt("Z", 318);
			ld.putBoolean("Dragged", true);
			ld.putInt("Way", 4);
			ld.putInt("Far", 180);
			view.put("LastDeath", ld);
		}
		return view;
	}

	/** Подсказки, которые сервер шлёт в этом акте: Story.view */
	private static void hint(CompoundTag view, int act) {
		if (act == 0) {
			view.putInt("Way", 5);
		} else if (act == 1) {
			view.putInt("Wait", 15);
		} else if (act == 2) {
			view.putInt("Castle", 5);
			view.putInt("Far", 1200);
			view.putInt("CastleX", -640);
			view.putInt("CastleZ", 420);
		} else {
			view.putBoolean("Finale", true);
		}
	}

	private static void check(int over, String what) {
		if (over > 0) {
			bad++;
			System.out.println("не влезло на " + over + ": " + what);
		}
	}

	public static void main(String[] args) throws Exception {
		game = new ZipFile(args[0]);
		out = Path.of(args[1]);
		Files.createDirectories(out);
		font();
		// монитор 1920x1080 и самое мелкое окно, где игра ещё живёт
		String[][] acts = {
				{"find_tower", "read_note", "start_generator", "read_map"},
				{"three_towers", "leave_line", "search_camp", "answer_shift", "three_places"},
				{"hear_sector", "find_castle", "three_things", "know_rules"},
				{"lay_things", "see_dawn", "trusted"}};
		int[][] goals = {{1, 1, 1, 1}, {3, 1, 1, 1, 3}, {1, 1, 3, 1}, {3, 1, 1}};
		String[] outingsFar = {"well_light", "camp_pit", "zip_ride", "scratched", "camp_fire", "hut_night", "village_plates", "crypt_candles", "village_lamp", "his_tower", "castle_lamps"};
		String[] outingsNear = {"zip_rig", "two_halves", "monitor", "dead_air", "echo_line"};
		String[] leads = {"last_hold", "after_line", "after_echo", "after_post", "after_book", "after_end", "last_wait", "start_tower", "start_power", "start_note", "start_map", "net_line", "net_known", "net_find", "net_camp", "net_answer", "stuck_sector", "thing_ledger", "thing_soil", "thing_bell", "stuck_castle", "thing_rules", "last_lost", "last_voice", "last_lay"};
		for (String lang : new String[]{"ru_ru", "en_us", "de_de"}) {
			JsonObject words = JsonParser.parseString(Files.readString(RES.resolve("slaviki_story/lang/" + lang + ".json"))).getAsJsonObject();
			List<String> errands = words.keySet().stream().filter(key -> key.startsWith("errand.slaviki_story.") && !key.endsWith(".way")).map(key -> key.substring(21)).toList();
			for (int act = 0; act < 4; act++) {
				for (String errand : errands) {
					for (int stage = 0; stage < 3; stage++) {
						CompoundTag view = view(stage, acts[act], goals[act], errand);
						view.putInt("Act", act + 1);
						hint(view, act);
						view.putBoolean("Extra", stage == 1);
						check(JournalArt.draw(new Sheet(316, 236, 1, lang), new JournalArt.State(view, 0, 0, -1, -1)).over, lang + " дело, акт " + (act + 1) + ", " + errand + ", " + stage);
						check(JournalArt.draw(new Sheet(316, 236, 1, lang), new JournalArt.State(view, 0, 1, -1, -1)).over, lang + " сводка, акт " + (act + 1) + ", " + errand + ", " + stage);
					}
				}
			}
			for (String ld : leads) {
				for (int i = 0; i < Math.max(outingsFar.length, outingsNear.length); i++) {
					CompoundTag view = view(1, acts[1], goals[1], "skier");
					CompoundTag l = new CompoundTag();
					l.putString("Id", ld);
					l.putInt("Way", 2);
					l.putInt("Far", 250);
					l.putInt("X", 652);
					l.putInt("Z", 727);
					l.putInt("Arg", 25);
					view.put("Lead", l);
					CompoundTag b = view.getCompound("Board");
					b.getCompound("Far").putString("Id", outingsFar[i % outingsFar.length]);
					b.getCompound("Near").putString("Id", outingsNear[i % outingsNear.length]);
					check(JournalArt.draw(new Sheet(316, 236, 1, lang), new JournalArt.State(view, 0, 0, -1, -1)).over, lang + " лид " + ld + " / " + outingsFar[i % outingsFar.length] + " / " + outingsNear[i % outingsNear.length]);
				}
			}
			for (int tab = 1; tab < JournalArt.TABS; tab++) {
				for (int page = 0; page < 5; page++) {
					for (int stage = 0; stage < 3; stage++) {
						check(JournalArt.draw(new Sheet(316, 236, 1, lang), new JournalArt.State(view(stage, acts[1], goals[1], "line"), tab, page, -1, -1)).over, lang + " вкладка " + tab + "/" + page + ", " + stage);
					}
				}
			}
			{
				Sheet sum = new Sheet(1280, 960, 4, lang);
				JournalArt.draw(sum, new JournalArt.State(view(1, acts[1], goals[1], "skier"), 0, 1, -1, -1));
				sum.save("journal_" + lang.substring(0, 2) + "_summary");
			}
			for (int page = 0; page < ManualArt.PAGES; page++) {
				Sheet sheet = new Sheet(960, 720, 3, lang);
				check(ManualArt.draw(sheet, new ManualArt.State(page, "J", "B", "C", -1, -1)).over, lang + " инструкция " + page);
				check(ManualArt.even(sheet, page) ? 0 : 1, lang + " инструкция " + page + ": значков и правил не поровну");
				sheet.save("manual_" + lang.substring(0, 2) + "_" + page);
			}
			for (int tab = 0; tab < JournalArt.TABS; tab++) {
				for (int stage = 0; stage < 3; stage++) {
					Sheet sheet = new Sheet(1280, 960, 4, lang);
					JournalArt.draw(sheet, new JournalArt.State(view(stage, acts[stage + (stage == 2 ? 1 : 0)], goals[stage + (stage == 2 ? 1 : 0)], new String[]{"check_tower", "skier", "line"}[stage]), tab, 0, -1, -1));
					sheet.save("journal_" + lang.substring(0, 2) + "_" + tab + "_" + stage);
				}
			}
		}
		// как это выглядит на разных окнах: ширина, высота и точек на единицу, как их посчитает Fit
		for (int[] w : new int[][]{{1920, 1080, 4}, {1280, 720, 3}, {854, 480, 2}, {640, 480, 2}}) {
			Sheet sheet = new Sheet(w[0], w[1], w[2], "ru_ru");
			JournalArt.draw(sheet, new JournalArt.State(view(1, acts[1], goals[1], "skier"), 0, 0, 230, 40));
			sheet.save("window_" + w[0]);
		}
		// записки: влезает ли текст на лист. Размеры те же, что в NoteScreen
		for (String lang : new String[]{"ru_ru", "en_us", "de_de"}) {
			for (int id = 0; id < ru.slaviki.horror.story.Notes.COUNT; id++) {
				ResourceLocation back = ResourceLocation.fromNamespaceAndPath("slaviki_story", "textures/gui/draw/" + id + ".png");
				boolean drawn = java.nio.file.Files.exists(java.nio.file.Path.of("src/main/resources/assets/slaviki_story/textures/gui/draw/" + id + ".png"));
				Sheet sheet = new Sheet(186 * 8, 230 * 4, 4, lang);
				sheet.picture(ResourceLocation.fromNamespaceAndPath("slaviki_story", "textures/gui/note.png"), 0, 0, 186, 230, 0, 0, 1, 1, 1, 1, -1);
				int y = 15;
				for (String line : sheet.wrap(sheet.tr("note.slaviki_story." + id + ".title"), 150)) {
					sheet.text(line, 17, y, 0xFF6B5A44);
					y += 10;
				}
				List<String> lines = sheet.wrap(sheet.tr("note.slaviki_story." + id + ".text"), 150);
				int step = Math.clamp((drawn ? 170 : 184) / Math.max(1, lines.size()), 8, 11);
				y += 6;
				for (String line : lines) {
					sheet.text(line, 17, y, 0xFF2A2018);
					y += step;
				}
				check(y - (drawn ? 211 : 224), lang + " записка " + id);
				if (drawn) {
					sheet.picture(ResourceLocation.fromNamespaceAndPath("slaviki_story", "textures/gui/note.png"), 186, 0, 186, 230, 0, 0, 1, 1, 1, 1, -1);
					sheet.picture(back, 204, 16, 150, 190, 0, 0, 450, 570, 450, 570, -1);
				}
				if (id >= 27 && (id <= 38 || id >= 44)) {
					sheet.save("note_" + lang.substring(0, 2) + "_" + id);
				}
			}
		}
		Sheet hover = new Sheet(1280, 960, 4, "ru_ru");
		JournalArt.draw(hover, new JournalArt.State(view(2, acts[3], goals[3], "line"), 4, 0, 60, 50));
		hover.save("hover");
		System.out.println(bad == 0 ? "ЛИСТЫ ГОТОВЫ: " + out : "ПРОБЛЕМ: " + bad);
		System.exit(bad == 0 ? 0 : 1);
	}
}
