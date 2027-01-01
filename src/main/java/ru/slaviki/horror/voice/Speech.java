package ru.slaviki.horror.voice;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.world.entity.player.Player;

/**
 * Что человек только что сказал, по смыслу. Источников два: разобранный голос и обычный чат, поэтому без микрофона играть так же.
 * Слов здесь не хранится: только смысл последней фразы и на несколько секунд. Голос попадает сюда лишь с согласия человека, как и в банк.
 */
public final class Speech {
	/** Чего хочет или что думает говорящий. По этому двойник решает, что делать */
	public enum Sense {
		/** «Беги», «он сзади» */
		DANGER,
		/** «Ты не он», «это мимик» */
		ACCUSES,
		/** «Это ты?», «кто там?», пароль: проверяет */
		DOUBTS,
		/** «Не пойду», «отойди» */
		REFUSES,
		/** «Стой», «подожди» */
		STOP,
		/** «Где ты?», «ау» */
		SEEKS,
		HELP,
		HOME,
		/** «Иди сюда», «за мной», «пошли» */
		COME,
		LOOK,
		/** «Привет», «эй» */
		GREETS,
		/** «Иду», «ладно» */
		AGREES
	}

	/** number растёт с каждой фразой: по нему видно, что эту ещё не слышали */
	public record Said(Sense sense, int number, long at) {
	}

	private static final String[] ACCUSES = {"это не он", "это не она", "ты не он", "ты не она", "ты не настоящий", "ты ненастоящий", "это мимик", "ты мимик", "мимик", "это двойник", "двойник", "это подделка", "не верю тебе", "я тебе не верю", "это интрудер"};
	private static final String[] REFUSES = {"не пойду", "не пойдем", "никуда не", "не хочу", "отойди", "не подходи", "уйди", "уходи", "отстань", "иди сам", "сам иди", "иди один", "не ходи за мной", "я не иду"};
	private static final String[] STOP = {"стой", "стоять", "подожди", "погоди", "постой", "жди", "не спеши", "не беги"};
	private static final String[] AGREES = {"иду", "ладно", "хорошо", "окей", "ок", "веди", "показывай", "давай", "бегу", "я с тобой"};
	private static final long FRESH = 4_000_000_000L;

	private static final Map<UUID, Said> LAST = new ConcurrentHashMap<>();
	private static final AtomicInteger NUMBER = new AtomicInteger();

	private Speech() {
	}

	public static void init() {
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, how) -> hear(sender.getUUID(), message.signedContent()));
	}

	/** Из любого потока */
	public static void hear(UUID speaker, String text) {
		Sense sense = sense(text);
		if (sense != null) {
			LAST.put(speaker, new Said(sense, NUMBER.incrementAndGet(), System.nanoTime()));
		}
	}

	/** Последняя свежая фраза этого человека. null - молчит или сказал то, на что отвечать нечем */
	public static Said of(Player speaker) {
		Said said = LAST.get(speaker.getUUID());
		return said == null || System.nanoTime() - said.at > FRESH ? null : said;
	}

	static void forget(UUID speaker) {
		LAST.remove(speaker);
	}

	/** null - ничего такого, что меняет его поведение */
	public static Sense sense(String text) {
		if (text == null || text.isBlank()) {
			return null;
		}
		String plain = Keywords.plain(text);
		Talk.Ask ask = Talk.ask(text);
		if (ask == Talk.Ask.DANGER && !Keywords.has(plain, STOP)) {
			return Sense.DANGER;
		}
		if (Keywords.has(plain, ACCUSES)) {
			return Sense.ACCUSES;
		}
		// отказ важнее просьбы внутри него: «не пойду за тобой», «отойди, я иду домой»
		if (Keywords.has(plain, REFUSES)) {
			return Sense.REFUSES;
		}
		if (Keywords.has(plain, STOP)) {
			return Sense.STOP;
		}
		if (ask != null) {
			return switch (ask) {
				case DANGER -> Sense.DANGER;
				case CHECK, IS_IT_YOU, DOOR, WHO -> Sense.DOUBTS;
				case WHERE -> Sense.SEEKS;
				case HELP -> Sense.HELP;
				case HOME, TOWER -> Sense.HOME;
				case COME -> Sense.COME;
				case LOOK -> Sense.LOOK;
				case GREET, HELLO -> Sense.GREETS;
			};
		}
		return Keywords.has(plain, AGREES) ? Sense.AGREES : null;
	}
}
