package ru.slaviki.horror.two;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonParser;
import net.minecraft.server.level.ServerPlayer;

/** Перевод на сервере: нужен, когда строку надо разрезать на слова до отправки. Обычным текстам хватает Component */
public final class Words {
	private static final Map<String, Map<String, String>> LANGS = new ConcurrentHashMap<>();

	private Words() {
	}

	/** Язык игры этого человека, а если такого перевода нет - английский */
	public static String lang(ServerPlayer player) {
		String lang = player == null ? "ru_ru" : player.clientInformation().language().toLowerCase(java.util.Locale.ROOT);
		return read(lang).isEmpty() ? "en_us" : lang;
	}

	public static String of(String lang, String key, Object... args) {
		String text = read(lang).getOrDefault(key, key);
		return args.length == 0 ? text : String.format(text, args);
	}

	private static Map<String, String> read(String lang) {
		return LANGS.computeIfAbsent(lang, one -> {
			Map<String, String> all = new HashMap<>();
			if (!one.matches("[a-z_]+")) {
				return all;
			}
			try (var in = Words.class.getResourceAsStream("/assets/slaviki_two/lang/" + one + ".json")) {
				if (in != null) {
					JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet().forEach(e -> all.put(e.getKey(), e.getValue().getAsString()));
				}
			} catch (IOException e) {
				return Map.of();
			}
			return all;
		});
	}
}
