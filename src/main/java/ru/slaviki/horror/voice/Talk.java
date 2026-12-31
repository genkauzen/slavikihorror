package ru.slaviki.horror.voice;

import java.util.List;
import java.util.Locale;

/**
 * Что спросили и чем на это можно ответить. Отвечает он только тем, что друг правда говорил, поэтому ответ - это отбор фраз по словам.
 * Нет подходящей - молчит: невпопад выдаёт его сразу. Таблица с примерами: tz/мимик-слова.md
 */
final class Talk {
	/** Что говорит живой человек. Порядок важен: что выше, то и решает */
	enum Ask {
		/** Опасность: отвечать нечем, любой ответ выдаст */
		DANGER("беги", "бежим", "он здесь", "он тут", "он идет", "он рядом", "он сзади", "сзади", "валим", "прячь", "прячемся", "спасайся"),
		/** Проверка, которую заготовкой не пройти: молчит */
		CHECK("пароль", "кодовое слово", "что мы", "что я", "сколько нас", "как меня зовут", "что у меня", "какого цвета", "что ты нашел", "что ты видел", "докажи"),
		IS_IT_YOU("это ты", "ты это", "это точно ты", "это кто", "ты настоящий"),
		DOOR("кто там", "кто стучит", "кто за дверью", "это ты стучишь", "кто пришел"),
		WHERE("где ты", "ты где", "где вы", "вы где", "ты куда", "куда ты", "куда пропал", "ты далеко", "не вижу тебя", "тебя не вижу", "потерял тебя", "потеряла тебя", "отзовись"),
		WHO("кто здесь", "кто тут", "есть кто", "кто это", "кто ходит"),
		HELP("помоги", "на помощь", "вытащи", "выручай", "не бросай", "я застрял", "я застряла", "подсоби", "подержи", "посвети"),
		HOME("пошли домой", "идем домой", "пора домой", "пойдем назад", "пошли назад", "уходим", "валим домой", "пошли наверх", "идем наверх", "возвращаемся", "на базу"),
		TOWER("на вышке", "поднимайся", "я наверху", "вышка", "спускайся", "в шахту", "вниз", "вернись"),
		COME("иди сюда", "идите сюда", "иди ко мне", "подойди", "пошли", "пойдем", "за мной", "давай сюда", "догоняй", "не отставай"),
		LOOK("смотри", "глянь", "посмотри", "зацени", "я нашел", "я нашла", "тут что то", "что это"),
		GREET("привет", "здарова", "ку", "ты пришел", "кто идет", "ты поднимаешься", "это ты идешь"),
		HELLO("алло", "эй", "ау", "слышишь", "слышно меня", "меня слышно", "ты тут", "ты здесь", "прием");

		private final String[] words;

		Ask(String... words) {
			this.words = words;
		}
	}

	/** Что из записанного годится в ответ */
	enum Say {
		ME("это я", "да я это", "я это", "свои", "открывай", "открой"),
		HERE("я тут", "я здесь", "тут я", "здесь я", "я внизу", "я наверху", "я дома", "я у ", "я в ", "я на ", "сюда"),
		YES("да", "ага", "угу", "слышу", "на связи", "ладно", "окей"),
		WHAT("что", "чего", "а", "ну", "че"),
		WAIT("подожди", "погоди", "стой", "сейчас", "щас", "ща", "секунду", "минуту", "иду"),
		COME("иди сюда", "пошли", "пойдем", "за мной", "давай сюда", "погнали", "го", "выходи"),
		LOOK("смотри", "глянь", "гляди", "я нашел", "я нашла"),
		HELLO("привет", "здарова", "эй", "я тут", "это я"),
		TOWER("на вышку", "наверх", "возвращайся", "домой", "на базу", "вышка"),
		MINE("в шахту", "вниз", "сюда", "иди сюда", "смотри что нашел", "я внизу");

		private final String[] words;

		Say(String... words) {
			this.words = words;
		}

		/** Ответ коротким словом годится, только если в нём ничего больше почти нет: «да не ходи ты туда» - не «да» */
		boolean in(String text) {
			if (text == null || text.isEmpty()) {
				return false;
			}
			String plain = Keywords.plain(text);
			return ((this != YES && this != WHAT) || plain.trim().split(" ").length <= 2) && Keywords.has(plain, words);
		}
	}

	/** Где человек был, когда это сказал: такую фразу можно вернуть только в том же месте */
	private static final String[] PLACE = {"внизу", "наверху", "дома", "в шахте", "на вышке", "на улице", "в доме", "в лесу"};

	private Talk() {
	}

	/** null - ничего такого, на что есть чем ответить */
	static Ask ask(String text) {
		if (text == null) {
			return null;
		}
		String plain = Keywords.plain(text);
		for (Ask ask : Ask.values()) {
			if (Keywords.has(plain, ask.words)) {
				return ask;
			}
		}
		return null;
	}

	/** Чем отвечать, лучшее первым. Пусто - молчать */
	static List<Say> replies(Ask ask) {
		return switch (ask) {
			case DANGER, CHECK -> List.of();
			case IS_IT_YOU -> List.of(Say.ME, Say.YES, Say.WHAT);
			case DOOR -> List.of(Say.ME);
			case WHERE -> List.of(Say.HERE, Say.COME);
			case WHO -> List.of(Say.ME, Say.HERE);
			case HELP -> List.of(Say.WAIT, Say.HERE);
			case HOME -> List.of(Say.WAIT, Say.LOOK);
			case TOWER -> List.of(Say.WAIT, Say.HERE, Say.TOWER, Say.MINE, Say.COME);
			case COME -> List.of(Say.WAIT, Say.LOOK);
			case LOOK -> List.of(Say.WHAT, Say.WAIT);
			case GREET -> List.of(Say.HELLO, Say.ME, Say.HERE);
			case HELLO -> List.of(Say.YES, Say.WHAT, Say.HERE);
		};
	}

	/** Смысл ответа по строковому имени из API Voices.playIntent. null - неизвестное имя. */
	static Say byName(String intent) {
		if (intent == null || intent.isBlank()) {
			return null;
		}
		return switch (intent.trim().toLowerCase(Locale.ROOT)) {
			case "me" -> Say.ME;
			case "here" -> Say.HERE;
			case "yes" -> Say.YES;
			case "what" -> Say.WHAT;
			case "wait" -> Say.WAIT;
			case "come" -> Say.COME;
			case "look" -> Say.LOOK;
			case "hello" -> Say.HELLO;
			case "tower" -> Say.TOWER;
			case "mine" -> Say.MINE;
			default -> null;
		};
	}

	/** Годится ли фраза хоть под один ответ мимика */
	static boolean isUsefulReply(String text) {
		if (text == null || text.isEmpty()) {
			return false;
		}
		for (Say say : Say.values()) {
			if (say.in(text)) {
				return true;
			}
		}
		return false;
	}

	/** Не соврёт ли фраза о месте: сказанное «я внизу» годится там же, где сказано */
	static boolean placeFits(Phrase phrase, int now) {
		return !Keywords.has(Keywords.plain(phrase.text), PLACE) || (phrase.where & now & (Where.HOME | Where.OUTSIDE | Where.MINE)) != 0;
	}
}
