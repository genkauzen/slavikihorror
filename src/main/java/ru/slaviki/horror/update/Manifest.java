package ru.slaviki.horror.update;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Состав сборки одной версии: какие файлы, откуда и с каким отпечатком. Лежит в релизе на GitHub, пишет его tools/release.py.
 * Чужому списку не верит: пути только внутрь папок сборки, адреса только с известных сайтов и только по https.
 */
public record Manifest(String version, String minecraft, String loader, List<String> notes, List<Entry> files) {
	private static final Set<String> FOLDERS = Set.of("mods", "config", "resourcepacks", "shaderpacks");
	private static final Pattern PATH = Pattern.compile("[^\\\\:*?\"<>|\\p{Cntrl}]{1,200}"), SHA = Pattern.compile("[0-9a-f]{64}"), VERSION = Pattern.compile("\\d{1,4}(\\.\\d{1,4}){1,3}");
	private static final Set<String> RESERVED = Set.of("con", "prn", "aux", "nul");
	private static final long BIGGEST = 400L << 20;

	/** ALWAYS - ставит новое всегда; KEEP - настройку, которую человек менял, не трогает; HOST - только если она уже стоит (распознавание речи) */
	public enum Rule { ALWAYS, KEEP, HOST }

	/** mod - имя мода внутри jar, пусто у остальных; ours - наш файл, чужой копии рядом быть не должно */
	public record Entry(String path, String sha256, long size, String url, String mod, boolean ours, Rule rule) {
	}

	public static final class Bad extends RuntimeException {
		Bad(String why) {
			super(why);
		}
	}

	public static Manifest parse(String json) {
		return parse(json, null);
	}

	/** bench - сервер теста на этом же компьютере, откуда взят сам список; в игре null */
	static Manifest parse(String json, URI bench) {
		JsonObject root;
		try {
			root = JsonParser.parseString(json).getAsJsonObject();
			if (root.get("format").getAsInt() != 1) {
				throw new Bad("список новее, чем понимает эта версия");
			}
			List<String> notes = new ArrayList<>();
			JsonArray lines = root.has("notes") ? root.getAsJsonArray("notes") : new JsonArray();
			lines.forEach(line -> notes.add(line.getAsString()));
			List<Entry> files = new ArrayList<>();
			Set<String> seen = new HashSet<>();
			for (JsonElement each : root.getAsJsonArray("files")) {
				JsonObject one = each.getAsJsonObject();
				Entry entry = new Entry(path(one.get("path").getAsString()), one.get("sha256").getAsString(), one.get("size").getAsLong(), one.has("url") ? one.get("url").getAsString() : "",
						one.has("mod") ? one.get("mod").getAsString() : "", one.has("ours") && one.get("ours").getAsBoolean(),
						one.has("rule") ? Rule.valueOf(one.get("rule").getAsString().toUpperCase(Locale.ROOT)) : Rule.ALWAYS);
				if (!SHA.matcher(entry.sha256).matches() || entry.size < 0 || entry.size > BIGGEST) {
					throw new Bad("неверный отпечаток или размер: " + entry.path);
				}
				if (!entry.url.isEmpty() && !trusted(URI.create(entry.url), bench)) {
					throw new Bad("чужой адрес у " + entry.path);
				}
				if (!seen.add(entry.path.toLowerCase(Locale.ROOT))) {
					throw new Bad("дважды: " + entry.path);
				}
				files.add(entry);
			}
			String version = root.get("version").getAsString();
			if (!VERSION.matcher(version).matches()) {
				throw new Bad("странный номер версии");
			}
			return new Manifest(version, root.get("minecraft").getAsString(), root.get("loader").getAsString(), List.copyOf(notes), List.copyOf(files));
		} catch (Bad bad) {
			throw bad;
		} catch (RuntimeException broken) {
			throw new Bad("список файлов повреждён");
		}
	}

	/** Путь от папки сборки. Ни выйти из неё, ни попасть в миры нельзя */
	private static String path(String path) {
		String[] parts = path.split("/", -1);
		if (parts.length < 2 || !FOLDERS.contains(parts[0]) || !PATH.matcher(path).matches()) {
			throw new Bad("недопустимый путь: " + path);
		}
		for (String part : parts) {
			String stem = part.toLowerCase(Locale.ROOT).split("\\.", 2)[0];
			if (part.isBlank() || part.startsWith(".") || part.endsWith(".") || part.endsWith(" ") || RESERVED.contains(stem)) {
				throw new Bad("недопустимый путь: " + path);
			}
		}
		return path;
	}

	/** Откуда можно качать. GitHub отдаёт файлы релиза со своего хранилища, туда он и переводит */
	static boolean trusted(URI uri) {
		if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null || uri.getPort() != -1) {
			return false;
		}
		return switch (uri.getHost().toLowerCase(Locale.ROOT)) {
			case "github.com" -> uri.normalize().getPath().startsWith("/genkauzen/slavikihorror/releases/");
			case "objects.githubusercontent.com", "release-assets.githubusercontent.com", "cdn.modrinth.com", "edge.forgecdn.net", "mediafilez.forgecdn.net" -> true;
			default -> false;
		};
	}

	static boolean trusted(URI uri, URI bench) {
		return trusted(uri) || bench != null && "127.0.0.1".equals(bench.getHost()) && bench.getHost().equals(uri.getHost()) && bench.getPort() == uri.getPort();
	}

	/** Меньше нуля - первая старше */
	public static int compare(String a, String b) {
		String[] left = a.split("[^0-9]+"), right = b.split("[^0-9]+");
		for (int i = 0; i < Math.max(left.length, right.length); i++) {
			int one = i < left.length && !left[i].isEmpty() ? Integer.parseInt(left[i]) : 0, two = i < right.length && !right[i].isEmpty() ? Integer.parseInt(right[i]) : 0;
			if (one != two) {
				return Integer.compare(one, two);
			}
		}
		return 0;
	}
}
