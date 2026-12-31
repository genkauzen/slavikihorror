package ru.slaviki.horror.voice;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import ru.slaviki.horror.api.Voices.Mood;

/** Смысл фразы по ключевым словам. Важнее интонации, но работает, только когда подключено распознавание. */
public final class Keywords {
	/** Порядок важен: «помоги, иди сюда» - это помощь. Слова ищутся по началу, «помоги» найдёт и «помогите». */
	private static final Map<Mood, String[]> WORDS = new LinkedHashMap<>();

	static {
		WORDS.put(Mood.HELP, new String[]{"помоги", "на помощь", "спаси", "вытащи", "не бросай", "я застрял", "я умираю", "он меня"});
		WORDS.put(Mood.SCARED, new String[]{"беги", "бежим", "он здесь", "он тут", "он идет", "он рядом", "сзади", "мамочки", "страшно", "валим", "прячь", "закрой дверь"});
		WORDS.put(Mood.CALL, new String[]{"кто здесь", "кто тут", "кто там", "ты где", "вы где", "где ты", "где вы", "ты тут", "ты здесь", "эй", "ау", "алло", "слышишь", "слышно",
				"есть кто", "что это", "это ты"});
		WORDS.put(Mood.COME, new String[]{"иди сюда", "идите сюда", "иди ко мне", "подойди", "сюда", "пошли", "пойдем", "за мной", "смотри", "глянь", "я нашел", "я нашла", "давай сюда"});
		WORDS.put(Mood.LAUGH, new String[]{"ахах", "хаха", "хехе", "хихи", "ха ха"});
	}

	private Keywords() {
	}

	/** null - ничего знакомого */
	public static Mood mood(String text) {
		if (text == null) {
			return null;
		}
		String plain = plain(text);
		for (Map.Entry<Mood, String[]> entry : WORDS.entrySet()) {
			if (has(plain, entry.getValue())) {
				return entry.getKey();
			}
		}
		return null;
	}

	/** Только слова через пробел: знаки и регистр распознавания ничего не решают */
	static String plain(String text) {
		return " " + text.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^а-яa-z0-9]+", " ").trim() + " ";
	}

	static boolean has(String plain, String[] words) {
		for (String word : words) {
			// короткие слова только целиком: «эй» не должно найтись в «эйфории»; префиксы с пробелом («я в ») ищем без второго пробела
			boolean hit = word.endsWith(" ") ? plain.contains(" " + word) : plain.contains(word.length() <= 4 ? " " + word + " " : " " + word);
			if (hit) {
				return true;
			}
		}
		return false;
	}
}
