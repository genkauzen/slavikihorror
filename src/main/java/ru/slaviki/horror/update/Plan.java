package ru.slaviki.horror.update;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

import com.google.gson.JsonParser;

/**
 * Что поменять в папке сборки. get - скачать и поставить, drop - убрать старое наше, kept - что оставлено как у человека, hand - чего скачать неоткуда.
 * Убирает только то, что сама сборка когда-то и поставила, и только если файл с тех пор не меняли.
 */
public record Plan(List<Manifest.Entry> get, List<String> drop, List<String> kept, List<String> hand) {
	/** Наши jar любой версии: две сразу игра не запустит */
	private static final Pattern OURS = Pattern.compile("(slavikihorror|drist-cam|drist-cam-api)-\\d[^/]*\\.jar");

	public boolean empty() {
		return get.isEmpty() && drop.isEmpty();
	}

	public long bytes() {
		return get.stream().mapToLong(Manifest.Entry::size).sum();
	}

	/** base - что стояло после прошлого обновления или в самой сборке; null - неизвестно, тогда чужого не убирает */
	public static Plan of(Path game, Manifest base, Manifest next) throws IOException {
		Map<String, Manifest.Entry> before = new HashMap<>();
		if (base != null) {
			base.files().forEach(one -> before.put(one.path(), one));
		}
		Set<String> after = new LinkedHashSet<>();
		next.files().forEach(one -> after.add(one.path()));
		Map<String, String> theirs = new HashMap<>();       // мод -> файл, который поставил или выключил сам человек
		List<String> drop = new ArrayList<>();
		Path mods = game.resolve("mods");
		if (Files.isDirectory(mods)) {
			try (var all = Files.list(mods)) {
				for (Path file : all.sorted().toList()) {
					String name = file.getFileName().toString(), path = "mods/" + name;
					if (after.contains(path) || before.containsKey(path) && same(file, before.get(path))) {
						continue;
					}
					if (OURS.matcher(name).matches()) {
						drop.add(path);
					} else if (name.endsWith(".jar") || name.endsWith(".jar.disabled")) {
						String mod = id(file);
						if (!mod.isEmpty()) {
							theirs.put(mod, name);
						}
					}
				}
			}
		}
		List<Manifest.Entry> get = new ArrayList<>();
		List<String> kept = new ArrayList<>(), hand = new ArrayList<>();
		for (Manifest.Entry one : next.files()) {
			Path file = game.resolve(one.path());
			if (Files.isRegularFile(file) && same(file, one)) {
				continue;
			}
			if (!one.path().endsWith(".jar") && renamed(file, one)) {
				continue;
			}
			if (!one.ours() && !one.mod().isEmpty() && theirs.containsKey(one.mod())) {
				kept.add(theirs.get(one.mod()));
				continue;
			}
			if (one.rule() == Manifest.Rule.HOST && !Files.isRegularFile(file)) {
				continue;
			}
			if (one.rule() == Manifest.Rule.KEEP && Files.isRegularFile(file) && !(before.containsKey(one.path()) && same(file, before.get(one.path())))) {
				// в самой сборке этот файл не менялся - говорить не о чем
				if (!before.containsKey(one.path()) || !before.get(one.path()).sha256().equals(one.sha256())) {
					kept.add(one.path());
				}
				continue;
			}
			if (one.url().isEmpty()) {
				hand.add(one.path());
				continue;
			}
			get.add(one);
			if (one.ours() && theirs.containsKey(one.mod())) {
				drop.add("mods/" + theirs.get(one.mod()));
			}
		}
		for (Manifest.Entry old : before.values()) {
			Path file = game.resolve(old.path());
			if (!after.contains(old.path()) && Files.isRegularFile(file) && same(file, old) && !drop.contains(old.path())) {
				drop.add(old.path());
			}
		}
		drop.sort(null);
		return new Plan(List.copyOf(get), List.copyOf(drop), List.copyOf(kept), List.copyOf(hand));
	}

	/** Тот же текстурпак под другим именем: CurseForge зовёт файлы по-своему */
	private static boolean renamed(Path file, Manifest.Entry one) throws IOException {
		if (!one.path().startsWith("resourcepacks/") && !one.path().startsWith("shaderpacks/") || !Files.isDirectory(file.getParent())) {
			return false;
		}
		try (var all = Files.list(file.getParent())) {
			for (Path other : all.toList()) {
				if (Files.isRegularFile(other) && same(other, one)) {
					return true;
				}
			}
		}
		return false;
	}

	static boolean same(Path file, Manifest.Entry one) throws IOException {
		return Files.size(file) == one.size() && hash(file).equals(one.sha256());
	}

	static String hash(Path file) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] buffer = new byte[1 << 16];
			for (int n; (n = in.read(buffer)) > 0; ) {
				digest.update(buffer, 0, n);
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
	}

	/** Имя мода внутри jar. Битый или чужой файл - пусто */
	static String id(Path jar) {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			var entry = zip.getEntry("fabric.mod.json");
			if (entry == null) {
				return "";
			}
			try (InputStream in = zip.getInputStream(entry)) {
				return JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().get("id").getAsString();
			}
		} catch (IOException | RuntimeException broken) {
			return "";
		}
	}
}
