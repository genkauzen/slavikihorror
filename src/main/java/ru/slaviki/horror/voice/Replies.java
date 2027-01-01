package ru.slaviki.horror.voice;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Voices.Mood;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.Memory;
import ru.slaviki.horror.night.Night;

/**
 * Отвечает вовремя. Спросили и замолчали - из темноты или от двойника звучит короткая фраза друга, по смыслу, если слова разобраны (Talk).
 * Своего голоса человек не слышит никогда: ответ всегда звучит голосом друга.
 */
final class Replies {
	/** Не чаще раза в 40 секунд отвечает; пауза перед ответом 1.5..3.5 с */
	static final int PAUSE = 20 * 40, SHORT = 60, LATE = 30, DELAY_MIN = 30, DELAY_MAX = 70;
	private static final double RISES = 3;
	private static final long SKIP_LOG_MS = 10_000;

	private final Voice voice;
	/** Что спросили и когда отвечать. ask null - слова не разобраны, есть только вопросительная интонация */
	private record Heard(Talk.Ask ask, long delay) {
	}

	/** Кладёт фоновый поток, забирает сервер */
	private final Map<UUID, Heard> asked = new ConcurrentHashMap<>();
	private final Map<UUID, Long> answered = new HashMap<>(), waiting = new HashMap<>();
	private final Map<String, Long> skipLogs = new HashMap<>();

	Replies(Voice voice) {
		this.voice = voice;
	}

	/** Фраза только что разобрана. Фоновый поток. */
	void said(Phrase phrase, Tone tone) {
		Talk.Ask ask = Talk.ask(phrase.text);
		// разобрали слова и не нашли, на что отвечать - молчим, даже если спрошено вопросом
		if (ask != null ? !Talk.replies(ask).isEmpty() : phrase.text.isEmpty() && tone.rise() >= RISES) {
			asked.put(phrase.speaker, new Heard(ask, ThreadLocalRandom.current().nextInt(DELAY_MIN, DELAY_MAX + 1)));
		} else {
			asked.remove(phrase.speaker);
		}
	}

	void forget(UUID speaker) {
		Speech.forget(speaker);
		asked.remove(speaker);
		waiting.remove(speaker);
		skipLogs.keySet().removeIf(k -> k.startsWith(speaker + ":"));
	}

	void tick(ServerLevel level) {
		long now = level.getGameTime();
		for (UUID id : List.copyOf(asked.keySet())) {
			// talking держится 1.2 секунды после последнего звука: раньше не отвечает
			if (voice.recorder.talking(id)) {
				continue;
			}
			Heard heard = asked.get(id);
			long due = waiting.computeIfAbsent(id, k -> now + heard.delay);
			if (now < due) {
				continue;
			}
			asked.remove(id);
			waiting.remove(id);
			ServerPlayer player = voice.server.getPlayerList().getPlayer(id);
			if (player != null && player.level() == level) {
				answer(level, player, heard.ask, now);
			}
		}
	}

	/** Ответить на вопрос без слов. Возвращает длину ответа в тиках, 0 - промолчал. */
	int answer(ServerLevel level, ServerPlayer player, long now) {
		return answer(level, player, null, now);
	}

	int answer(ServerLevel level, ServerPlayer player, Talk.Ask ask, long now) {
		if (!player.isAlive() || player.isSpectator()) {
			skip(player, "игрок мёртв или наблюдатель");
			return 0;
		}
		if (now - answered.getOrDefault(player.getUUID(), -(long) PAUSE) < PAUSE) {
			skip(player, "пауза между ответами");
			return 0;
		}
		Director director = Director.of(level.getServer());
		Intruder body = director == null ? null : director.body();
		int length = 0;
		UUID answeredFrom = null;
		String source = null;
		if (body != null && body.level() == level && body.distanceTo(player) < 40) {
			// стоит в чужом облике - отвечает голосом того, кем притворяется
			UUID as = body.mimic();
			List<UUID> candidates = as != null ? List.of(as) : friends(level, player);
			if (candidates.isEmpty()) {
				skip(player, "двойник рядом, но нет друзей");
			} else {
				for (UUID friend : candidates) {
					length = reply(level, friend, ask, body.getEyePosition(), player, false, false);
					if (length > 0) {
						answeredFrom = friend;
						source = "двойник";
						break;
					}
				}
				if (length == 0) {
					skip(player, "двойник рядом, подходящей фразы нет");
				}
			}
		} else {
			int phase = Memory.of(level).phase(level);
			boolean isDark = dark(level, player);
			boolean atHome = (Where.of(player) & Where.HOME) != 0;
			if (phase < 1) {
				skip(player, "рано для ответа (фаза " + phase + ")");
			} else if (!isDark) {
				skip(player, "слишком светло для ответа");
			} else if (atHome) {
				skip(player, "игрок дома");
			} else if (level.random.nextInt(4) != 0) {
				skip(player, "не выпал шанс (1/4)");
			} else {
				List<UUID> candidates = friends(level, player);
				if (candidates.isEmpty()) {
					skip(player, "в темноте нет друзей для ответа");
				} else {
					boolean viaRadio = Radios.listens(player) && level.random.nextFloat() < .35f;
					boolean distorts = phase >= 2;
					Vec3 at = viaRadio ? player.getEyePosition() : behind(player, 20);
					for (UUID friend : candidates) {
						length = reply(level, friend, ask, at, player, viaRadio, distorts);
						if (length > 0) {
							answeredFrom = friend;
							source = viaRadio ? "рация" : "темнота";
							break;
						}
					}
					if (length == 0) {
						skip(player, viaRadio ? "по рации подходящей фразы нет" : "в темноте подходящей фразы нет");
					}
				}
			}
		}
		if (length > 0) {
			answered.put(player.getUUID(), now);
			PhraseStore.LOG.info("Ответ сработал [{}]: {} -> {}, вопрос {}, длина {} тик.",
					source, friendLabel(level, answeredFrom), player.getScoreboardName(), askLabel(ask), length);
		}
		return length;
	}

	private void skip(ServerPlayer player, String reason) {
		long nowMs = System.nanoTime() / 1_000_000;
		String key = player.getUUID() + ":" + reason;
		Long prev = skipLogs.get(key);
		if (prev != null && nowMs - prev < SKIP_LOG_MS) {
			return;
		}
		if (skipLogs.size() > 256) {
			skipLogs.entrySet().removeIf(e -> nowMs - e.getValue() >= SKIP_LOG_MS);
		}
		skipLogs.put(key, nowMs);
		PhraseStore.LOG.info("Ответ пропущен: {} ({})", player.getScoreboardName(), reason);
	}

	private static String friendLabel(ServerLevel level, UUID id) {
		ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
		return p != null ? p.getScoreboardName() : id.toString();
	}

	private static String askLabel(Talk.Ask ask) {
		return ask == null ? "интонация" : ask.name();
	}

	/** Без слов - короткое «эй» друга. Со словами - первая по пользе подходящая его фраза, а нет такой - тишина */
	private int reply(ServerLevel level, UUID friend, Talk.Ask ask, Vec3 at, ServerPlayer player, boolean viaRadio, boolean distorts) {
		if (ask == null) {
			EnumSet<Mood> moods = EnumSet.of(Mood.CALM, Mood.CALL);
			return viaRadio
					? voice.bank.playHandheldRadio(level, friend, moods, p -> true, player, .55f, SHORT, distorts)
					: voice.bank.say(level, friend, moods, at, player, .5f, SHORT);
		}
		int now = Where.of(player);
		for (Talk.Say say : Talk.replies(ask)) {
			int length = viaRadio
					? voice.bank.playHandheldRadio(level, friend, java.util.Set.of(), p -> say.in(p.text) && Talk.placeFits(p, now), player, .55f, SHORT, distorts)
					: voice.bank.answer(level, friend, p -> say.in(p.text) && Talk.placeFits(p, now), at, player, .5f, SHORT);
			if (length > 0) {
				return length;
			}
		}
		// Мягкий фоллбек для безопасных вопросов, если у друга почти нет расшифрованных фраз (старый мир) или мимик стоит рядом
		boolean safe = ask == Talk.Ask.WHERE || ask == Talk.Ask.HELLO || ask == Talk.Ask.GREET || ask == Talk.Ask.WHO;
		long transcribed = voice.store.of(friend).stream().filter(p -> !p.text.isEmpty()).count();
		if (safe && (transcribed < 3 || !viaRadio)) {
			EnumSet<Mood> moods = EnumSet.of(Mood.CALL, Mood.CALM);
			return viaRadio
					? voice.bank.playHandheldRadio(level, friend, moods, p -> true, player, .55f, SHORT, distorts)
					: voice.bank.say(level, friend, moods, at, player, .5f, SHORT);
		}
		return 0;
	}

	private static boolean dark(ServerLevel level, ServerPlayer player) {
		return Night.daylight(level.getDayTime()) < .25f || (Where.of(player) & Where.MINE) != 0;
	}

	private static List<UUID> friends(ServerLevel level, ServerPlayer player) {
		return level.players().stream().filter(p -> p != player).map(ServerPlayer::getUUID).toList();
	}

	private static Vec3 behind(ServerPlayer player, double far) {
		float yaw = player.getYHeadRot() + 180 + (player.getRandom().nextFloat() - .5f) * 100;
		return player.getEyePosition().add(Vec3.directionFromRotation(0, yaw).scale(far));
	}
}
