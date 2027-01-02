package ru.slaviki.horror.voice;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Voices;

/** Говорит голосами друзей. Выбор на сервере, звук в потоке live. */
final class VoiceBank implements Voices {
	/** Друг ближе этого стоит рядом, обман сразу раскроется */
	static final double NEAR = 24, SEEN = 64;
	private static final long SKIP_LOG_MS = 10_000;

	private final class Clip {
		final Phrase phrase;
		final ServerPlayer listener;
		final Vec3 at;
		final double gain;
		final Chat.Codec codec;
		final Chat.Line line;
		final Dsp.Biquad a = new Dsp.Biquad(), b = new Dsp.Biquad();
		/** Голос идёт из динамика станции, а не изо рта */
		final RadioFilter radio;
		int frame;

		Clip(Chat chat, Phrase phrase, ServerPlayer listener, Vec3 at, ServerLevel level, float range, float volume, boolean radio) {
			this.phrase = phrase;
			this.listener = listener;
			this.at = at;
			gain = Math.min(1, Math.sqrt(volume));
			this.radio = radio ? new RadioFilter(Dsp.RATE, phrase.id.hashCode()) : null;
			codec = chat.codec();
			line = chat.at(level, at, range, listener.getUUID());
		}

		boolean step() {
			if (frame >= phrase.frames.length || phrase.forgotten) {
				return false;
			}
			short[] pcm = codec.decode(phrase.frames[frame++]);
			if (radio != null) {
				pcm = radio.run(pcm, .22f, 0);
			}
			// воздух и листва съедают верха: у уха 14 кГц, за 24 блока около 6, за 48 около 3
			double cut = Math.max(900, 14000 * Math.exp(-listener.getEyePosition().distanceTo(at) / 30));
			a.setLow(Dsp.RATE, cut, Dsp.Biquad.Q1);
			b.setLow(Dsp.RATE, cut, Dsp.Biquad.Q2);
			for (int i = 0; i < pcm.length; i++) {
				pcm[i] = Dsp.clip(b.run(a.run(pcm[i])) * gain);
			}
			line.send(codec.encode(pcm));
			return true;
		}

		void close() {
			line.close();
			codec.close();
		}
	}

	/** Тот же голос для раций и камер: они слышат его в точке, где он звучит, один раз, сколько бы ни было слушателей */
	private final class Leak {
		final Phrase phrase;
		final ServerLevel level;
		final Vec3 at;
		final float range;
		final double gain;
		final Chat.Codec codec;
		int frame;

		Leak(Chat chat, Phrase phrase, ServerLevel level, Vec3 at, float range, float volume) {
			this.phrase = phrase;
			this.level = level;
			this.at = at;
			this.range = range;
			gain = Math.min(1, Math.sqrt(volume));
			codec = chat.codec();
		}

		boolean step() {
			if (frame >= phrase.frames.length || phrase.forgotten) {
				return false;
			}
			short[] pcm = codec.decode(phrase.frames[frame++]);
			for (int i = 0; i < pcm.length; i++) {
				pcm[i] = Dsp.clip(pcm[i] * gain);
			}
			voice.air.around(phrase.id, phrase.speaker, level, at, range, pcm);
			voice.mics.hear(phrase.id, phrase.speaker, level, at, range, pcm);
			ru.slaviki.horror.gear.TapeMic.voiceWorld(null, level, at, range, pcm);
			return true;
		}
	}

	private final Voice voice;
	private final Map<String, Long> skipLogs = new ConcurrentHashMap<>();
	/** Только поток live */
	private final List<Clip> playing = new ArrayList<>();
	private final List<Leak> leaking = new ArrayList<>();

	VoiceBank(Voice voice) {
		this.voice = voice;
	}

	@Override
	public boolean has(UUID speaker, Set<Mood> moods, UUID listener) {
		ServerPlayer player = voice.server.getPlayerList().getPlayer(listener);
		return player != null && this.lives(speaker) && !near(speaker, player) && !voice.recorder.talking(speaker) && !fitting(speaker, moods, List.of(listener)).isEmpty();
	}

	/** Хозяин голоса в игре, жив и сам слышит чат: ни мёртвый, ни вышедший, ни отключившийся не заговорит */
	private boolean lives(UUID speaker) {
		ServerPlayer body = voice.server.getPlayerList().getPlayer(speaker);
		Chat chat = voice.chat();
		return body != null && body.isAlive() && chat != null && chat.hears(body) && ru.slaviki.horror.two.Chapter.copies(voice.server, speaker);
	}

	private List<Phrase> fitting(UUID speaker, Set<Mood> moods, List<UUID> listeners) {
		return voice.store.of(speaker).stream().filter(p -> (moods.isEmpty() || moods.contains(p.mood)) && p.fresh(listeners)).toList();
	}

	boolean near(UUID speaker, ServerPlayer listener) {
		ServerPlayer body = voice.server.getPlayerList().getPlayer(speaker);
		return speaker.equals(listener.getUUID()) || body != null && body.level() == listener.level() && (body.distanceTo(listener) < NEAR || seen(body, listener));
	}

	/** Друг на виду, пусть и далеко: его голос из другого места выдал бы подделку сразу */
	private static boolean seen(ServerPlayer body, ServerPlayer listener) {
		return body.distanceTo(listener) < SEEN && !body.isInvisible() && ru.slaviki.horror.intruder.Sight.clear(listener.serverLevel(), listener.getEyePosition(), body.getEyePosition());
	}

	private boolean deaf(UUID speaker, ServerPlayer listener, boolean beside) {
		return beside ? speaker.equals(listener.getUUID()) : near(speaker, listener);
	}

	/** volume 1 - громкий голос на 48 блоков, 0.3 - около 25 */
	@Override
	public int play(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume) {
		return say(level, speaker, moods, at, listener, volume, Integer.MAX_VALUE);
	}

	@Override
	public int playBeside(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume) {
		return say(level, speaker, moods, at, listener, volume, Integer.MAX_VALUE, true);
	}

	@Override
	public int playRadio(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 station, ServerPlayer listener, float volume) {
		return say(level, speaker, moods, station, listener, volume, 20 * 6, false, true);
	}

	@Override
	public int playHandheldRadio(ServerLevel level, UUID speaker, Set<Mood> moods, ServerPlayer listener, float volume) {
		boolean distorts = ru.slaviki.horror.intruder.Memory.of(level).phase(level) >= 2;
		return playHandheldRadio(level, speaker, moods, p -> true, listener, volume, 20 * 6, distorts);
	}

	/** То же с произвольным отбором фразы (например, по смыслу Talk.Say) */
	public int playHandheldRadio(ServerLevel level, UUID speaker, Predicate<Phrase> fit, ServerPlayer listener, float volume) {
		boolean distorts = ru.slaviki.horror.intruder.Memory.of(level).phase(level) >= 2;
		return playHandheldRadio(level, speaker, Set.of(), fit, listener, volume, 20 * 6, distorts);
	}

	int playHandheldRadio(ServerLevel level, UUID speaker, Set<Mood> moods, Predicate<Phrase> fit, ServerPlayer listener, float volume, int longest, boolean distorts) {
		Chat chat = voice.chat();
		String mode = "handheld";
		if (chat == null) {
			skip(speaker, listener, mode, "нет голосового чата", null);
			return 0;
		}
		if (volume <= 0) {
			skip(speaker, listener, mode, "громкость 0", null);
			return 0;
		}
		if (!lives(speaker)) {
			skip(speaker, listener, mode, "оригинал вне игры/мёртв/без чата", null);
			return 0;
		}
		if (near(speaker, listener)) {
			skip(speaker, listener, mode, speaker.equals(listener.getUUID()) ? "слушатель — оригинал" : "рядом/виден оригинал", null);
			return 0;
		}
		if (voice.recorder.talking(speaker)) {
			skip(speaker, listener, mode, "оригинал говорит", null);
			return 0;
		}
		if (!chat.hears(listener)) {
			skip(speaker, listener, mode, "слушатель без чата", null);
			return 0;
		}
		if (listener.level() != level || !listener.isAlive() || listener.isSpectator()) {
			skip(speaker, listener, mode, "слушатель недоступен", null);
			return 0;
		}
		List<BlockPos> stations = voice.air.stationsNear(level, listener);
		if (!Radios.listens(listener) && stations.isEmpty()) {
			skip(speaker, listener, mode, "нет рации рядом", null);
			return 0;
		}
		List<ServerPlayer> ears = new ArrayList<>();
		ears.add(listener);
		for (ServerPlayer p : level.players()) {
			if (p != listener && p.isAlive() && !p.isSpectator() && !near(speaker, p) && chat.hears(p)
					&& stations.stream().anyMatch(pos -> p.position().distanceTo(pos.getCenter()) <= Air.ROOM)) {
				ears.add(p);
			}
		}
		List<UUID> earIds = ears.stream().map(ServerPlayer::getUUID).toList();
		Phrase phrase = selectPhrase(speaker, moods, fit, longest, earIds, listener, mode);
		if (phrase == null) {
			return 0;
		}
		ears.forEach(p -> phrase.heard.merge(p.getUUID(), 1, Integer::sum));
		voice.later(() -> voice.store.save(phrase));
		voice.air.mimic(level, speaker, phrase.frames, listener, volume, distorts);
		PhraseStore.LOG.info("Подмена голоса [{}]: {} -> {}, настроение {}, длина {} тик., текст: {}",
				mode, speakerLabel(speaker), listener.getScoreboardName(), phrase.mood, phrase.ticks(), snippet(phrase.text));
		return phrase.ticks();
	}

	@Override
	public int playIntent(ServerLevel level, UUID speaker, ServerPlayer listener, Vec3 at, float volume, boolean radio, String intent) {
		Talk.Say want = Talk.byName(intent);
		int now = Where.of(listener);
		boolean distorts = ru.slaviki.horror.intruder.Memory.of(level).phase(level) >= 2;
		if (want != null) {
			boolean checkPlace = !(radio && (want == Talk.Say.TOWER || want == Talk.Say.MINE));
			Predicate<Phrase> fit = p -> want.in(p.text) && (!checkPlace || Talk.placeFits(p, now));
			int length = radio
					? playHandheldRadio(level, speaker, Set.of(), fit, listener, volume, 20 * 6, distorts)
					: say(level, speaker, Set.of(), at, listener, volume, 20 * 6, false, false, fit);
			if (length > 0) {
				return length;
			}
		}
		Set<Mood> fallback = EnumSet.of(Mood.CALL, Mood.COME, Mood.HELP);
		Predicate<Phrase> place = p -> Talk.placeFits(p, now);
		return radio
				? playHandheldRadio(level, speaker, fallback, place, listener, volume, 20 * 6, distorts)
				: say(level, speaker, fallback, at, listener, volume, 20 * 6, false, false, place);
	}

	/** То же, но фраза не длиннее longest тиков */
	int say(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume, int longest) {
		return say(level, speaker, moods, at, listener, volume, longest, false);
	}

	/** То же, но годится только фраза, подходящая по словам: ответ на то, что спросили */
	int answer(ServerLevel level, UUID speaker, Predicate<Phrase> fit, Vec3 at, ServerPlayer listener, float volume, int longest) {
		return say(level, speaker, Set.of(), at, listener, volume, longest, false, false, fit);
	}

	/** beside - хозяин голоса на виду, и это не мешает: не слышит только он сам */
	private int say(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume, int longest, boolean beside) {
		return say(level, speaker, moods, at, listener, volume, longest, beside, false);
	}

	private int say(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume, int longest, boolean beside, boolean radio) {
		return say(level, speaker, moods, at, listener, volume, longest, beside, radio, p -> true);
	}

	private int say(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume, int longest, boolean beside, boolean radio, Predicate<Phrase> fit) {
		Chat chat = voice.chat();
		String mode = radio ? "radio" : beside ? "beside" : "world";
		float range = Math.min(96, 16 + 32 * volume);
		if (chat == null) {
			skip(speaker, listener, mode, "нет голосового чата", null);
			return 0;
		}
		if (volume <= 0) {
			skip(speaker, listener, mode, "громкость 0", null);
			return 0;
		}
		if (!lives(speaker)) {
			skip(speaker, listener, mode, "оригинал вне игры/мёртв/без чата", null);
			return 0;
		}
		if (deaf(speaker, listener, beside)) {
			skip(speaker, listener, mode, speaker.equals(listener.getUUID()) ? "слушатель — оригинал" : "рядом/виден оригинал", null);
			return 0;
		}
		if (voice.recorder.talking(speaker)) {
			skip(speaker, listener, mode, "оригинал говорит", null);
			return 0;
		}
		if (!chat.hears(listener)) {
			skip(speaker, listener, mode, "слушатель без чата", null);
			return 0;
		}
		if (listener.level() != level || listener.getEyePosition().distanceTo(at) > range) {
			skip(speaker, listener, mode, "далеко", null);
			return 0;
		}
		// тот, чей это голос, не услышит ничего, а те, кто стоит рядом с ним, - только в споре
		List<ServerPlayer> ears = level.players().stream()
				.filter(p -> p.getEyePosition().distanceTo(at) <= range + 8 && !deaf(speaker, p, beside) && chat.hears(p)).toList();
		List<UUID> earIds = ears.stream().map(ServerPlayer::getUUID).toList();
		Phrase phrase = selectPhrase(speaker, moods, fit, longest, earIds, listener, mode);
		if (phrase == null) {
			return 0;
		}
		ears.forEach(p -> phrase.heard.merge(p.getUUID(), 1, Integer::sum));
		voice.later(() -> voice.store.save(phrase));
		voice.soon(() -> {
			ears.stream().filter(p -> !voice.mics.instead(p.getUUID(), level, at, range)).forEach(p -> playing.add(new Clip(chat, phrase, p, at, level, range, volume, radio)));
			leaking.add(new Leak(chat, phrase, level, at, range, volume));
		});
		var director = ru.slaviki.horror.intruder.Director.of(level.getServer());
		var body = director == null ? null : director.body();
		if (!radio && body != null && body.level() == level && speaker.equals(body.mimic()) && body.eyes().distanceTo(at) < 3) {
			body.talks(phrase.ticks());
		}
		PhraseStore.LOG.info("Подмена голоса [{}]: {} -> {}, настроение {}, длина {} тик., текст: {}",
				mode, speakerLabel(speaker), listener.getScoreboardName(), phrase.mood, phrase.ticks(), snippet(phrase.text));
		return phrase.ticks();
	}

	private Phrase selectPhrase(UUID speaker, Set<Mood> moods, Predicate<Phrase> fit, int longest, List<UUID> earIds, ServerPlayer listener, String mode) {
		List<Phrase> stored = voice.store.of(speaker);
		if (stored.isEmpty()) {
			skip(speaker, listener, mode, "нет фраз", null);
			return null;
		}
		List<Phrase> byMood = stored.stream().filter(p -> !p.forgotten && (moods.isEmpty() || moods.contains(p.mood))).toList();
		if (byMood.isEmpty()) {
			skip(speaker, listener, mode, "нет фраз", "настроения " + moods);
			return null;
		}
		List<Phrase> fresh = byMood.stream().filter(p -> p.fresh(earIds)).toList();
		if (fresh.isEmpty()) {
			skip(speaker, listener, mode, "лимит повторов", null);
			return null;
		}
		List<Phrase> all = fresh.stream().filter(p -> p.ticks() <= longest && fit.test(p)).toList();
		if (all.isEmpty()) {
			skip(speaker, listener, mode, "нет фраз", "не подошло по длине/словам");
			return null;
		}
		return pick(all, Where.of(listener));
	}

	void skip(UUID speaker, ServerPlayer listener, String mode, String reason, String detail) {
		long now = System.nanoTime() / 1_000_000;
		String key = speaker + ":" + listener.getUUID() + ":" + mode + ":" + reason;
		Long prev = skipLogs.get(key);
		if (prev != null && now - prev < SKIP_LOG_MS) {
			return;
		}
		if (skipLogs.size() > 256) {
			skipLogs.entrySet().removeIf(e -> now - e.getValue() >= SKIP_LOG_MS);
		}
		skipLogs.put(key, now);
		if (detail == null || detail.isEmpty()) {
			PhraseStore.LOG.info("Подмена голоса пропущена [{}]: {} -> {} ({})", mode, speakerLabel(speaker), listener.getScoreboardName(), reason);
		} else {
			PhraseStore.LOG.info("Подмена голоса пропущена [{}]: {} -> {} ({}: {})", mode, speakerLabel(speaker), listener.getScoreboardName(), reason, detail);
		}
	}

	private String speakerLabel(UUID speaker) {
		ServerPlayer body = voice.server.getPlayerList().getPlayer(speaker);
		return body != null ? body.getScoreboardName() + "(" + speaker + ")" : speaker.toString();
	}

	private static String snippet(String text) {
		if (text == null || text.isBlank()) {
			return "(без текста)";
		}
		String clean = text.replace('\n', ' ').replace('\r', ' ').trim();
		return clean.length() > 40 ? clean.substring(0, 40) + "…" : clean;
	}

	/** Хорошие, ещё не звучавшие и сказанные в похожей обстановке чаще */
	static Phrase pick(List<Phrase> all, int now) {
		double[] weight = all.stream().mapToDouble(p -> (.2 + Math.max(0, p.score)) / (1 + 2 * p.heard.values().stream().mapToInt(n -> n).sum()) * Where.fits(p.where, now)).toArray();
		double at = ThreadLocalRandom.current().nextDouble() * java.util.Arrays.stream(weight).sum();
		for (int i = 0; i < weight.length; i++) {
			at -= weight[i];
			if (at <= 0) {
				return all.get(i);
			}
		}
		return all.getLast();
	}

	void step() {
		leaking.removeIf(leak -> {
			boolean more = false;
			try {
				more = leak.step();
			} finally {
				if (!more) {
					leak.codec.close();
				}
			}
			return !more;
		});
		playing.removeIf(clip -> {
			boolean more = false;
			try {
				more = clip.step();
			} finally {
				if (!more) {
					clip.close();
				}
			}
			return !more;
		});
	}

	void shut() {
		skipLogs.clear();
		playing.forEach(Clip::close);
		playing.clear();
		leaking.forEach(leak -> leak.codec.close());
		leaking.clear();
	}
}
