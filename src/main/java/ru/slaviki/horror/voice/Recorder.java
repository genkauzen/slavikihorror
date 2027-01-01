package ru.slaviki.horror.voice;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

import ru.slaviki.horror.consent.Consent;

/** Слушает микрофоны: громкость для Intruder, звук для рации, фразы в копилку. Поток live быстрый, нарезка идёт в back. */
final class Recorder {
	private static final int JOIN_MS = 350;

	private final class Ear {
		final UUID speaker;
		final Chat.Codec codec;
		final Slicer slicer;
		/** Последние 80 мс: по ним видно, голос это или шёпот */
		final short[] recent = new short[Dsp.FRAME * 4];
		volatile double loudness;
		volatile long heardAt;
		long stoppedAt;
		boolean open;

		Ear(UUID speaker, Chat.Codec codec) {
			this.speaker = speaker;
			this.codec = codec;
			slicer = new Slicer(cut -> keep(speaker, cut));
		}
	}

	private final Voice voice;
	private final Executor live, back;
	private final Map<UUID, Ear> ears = new ConcurrentHashMap<>();
	/** Почему фразы не брали, для дневника */
	private final Map<UUID, Map<String, Integer>> refused = new ConcurrentHashMap<>();
	/** Сжимает готовые фразы, только поток back */
	private Chat.Codec press;

	Recorder(Voice voice, Executor live, Executor back) {
		this.voice = voice;
		this.live = live;
		this.back = back;
	}

	/** Пакет микрофона, 20 мс. Пустой - человек замолчал. Зовёт сетевой поток чата. */
	void packet(UUID speaker, byte[] opus, boolean whisper) {
		byte[] copy = opus.clone();
		live.execute(() -> take(speaker, copy, whisper));
	}

	private void take(UUID speaker, byte[] opus, boolean whisper) {
		Chat chat = voice.chat();
		if (chat == null) {
			return;
		}
		Ear ear = ears.computeIfAbsent(speaker, id -> new Ear(id, chat.codec()));
		long now = ms();
		if (opus.length == 0) {
			boolean quietEnd = ear.open && Dsp.db(ear.recent, ear.recent.length - Dsp.FRAME, ear.recent.length) < -35;
			ear.stoppedAt = now;
			ear.open = false;
			ear.loudness = 0;
			voice.air.hush(speaker);
			if (quietEnd && Consent.given(speaker, Consent.Kind.VOICE)) {
				// Мягкое закрытие VAD/PTT после паузы в конце: не даём Slicer.flush() выбросить короткую 1-2-словную фразу как оборванную
				back.execute(() -> ear.slicer.silence(80));
			}
			return;
		}
		short[] pcm = ear.codec.decode(opus);
		if (pcm == null || pcm.length != Dsp.FRAME) {
			return;
		}
		int pause = ear.open || ear.stoppedAt == 0 ? 0 : (int) (now - ear.stoppedAt);
		ear.open = true;
		System.arraycopy(ear.recent, Dsp.FRAME, ear.recent, 0, ear.recent.length - Dsp.FRAME);
		System.arraycopy(pcm, 0, ear.recent, ear.recent.length - Dsp.FRAME, Dsp.FRAME);
		double loud = loudness(ear.recent, whisper);
		ear.loudness = now - ear.heardAt > 200 ? loud : Math.max(loud, ear.loudness * .93);
		ear.heardAt = now;
		voice.air.voice(speaker, pcm);
		voice.mics.said(speaker, pcm, whisper);
		ru.slaviki.horror.gear.TapeMic.voiceOwn(speaker, pcm);
		if (!Consent.given(speaker, Consent.Kind.VOICE)) {
			return;     // громкость и рация живут одну секунду, а копить фразы можно только с разрешения
		}
		back.execute(() -> {
			if (pause >= JOIN_MS) {
				ear.slicer.flush();
			} else if (pause > 0) {
				ear.slicer.silence(pause);
			}
			ear.slicer.push(pcm);
		});
	}

	/** На сколько блоков слышно: шёпот до 6, разговор около 20, крик 40. Чат сам усиливает тихих, поэтому шёпот узнаём по голосовым связкам. */
	static double loudness(short[] pcm, boolean whisper) {
		double level = Dsp.db(pcm, 0, pcm.length);
		if (level < -55) {
			return 0;
		}
		double blocks = Math.max(3, Math.min(40, 20 + (level + 26) * 1.3));
		float[] thin = Dsp.Pitch.decimate(pcm);
		double voiced = Dsp.Pitch.at(thin, Math.max(0, (thin.length - Dsp.Pitch.SPAN / 6) / 2))[0];
		return whisper || voiced < .4 ? Math.min(6, blocks * .3) : blocks;
	}

	/** Громкость голоса сейчас, в блоках. 0 - молчит. */
	double loudness(UUID speaker) {
		Ear ear = ears.get(speaker);
		return ear == null || ms() - ear.heardAt > 250 ? 0 : ear.loudness;
	}

	String status(UUID speaker) {
		boolean recording = Consent.given(speaker, Consent.Kind.VOICE);
		Map<String, Integer> bad = refused.get(speaker);
		return (ears.containsKey(speaker) ? "микрофон слышен" : "микрофон молчит")
				+ (recording ? ", запись вкл" : ", запись выкл (/voices off)")
				+ (bad == null || bad.isEmpty() ? "" : ", не взято " + bad);
	}

	boolean talking(UUID speaker) {
		Ear ear = ears.get(speaker);
		return ear != null && ear.heardAt != 0 && ms() - ear.heardAt < 1200;
	}

	/** Раз в пару тиков: кто замолчал, у того фраза закончена */
	void idle() {
		long now = ms();
		for (Ear ear : ears.values()) {
			if (ear.heardAt != 0 && now - ear.heardAt > JOIN_MS + 100) {
				live.execute(() -> {
					if (ear.heardAt != 0 && ms() - ear.heardAt > JOIN_MS) {
						ear.heardAt = 0;
						ear.stoppedAt = 0;
						ear.open = false;
						Arrays.fill(ear.recent, (short) 0);
						voice.air.hush(ear.speaker);
						back.execute(ear.slicer::flush);
					}
				});
			}
		}
	}

	private void keep(UUID speaker, Slicer.Cut cut) {
		Chat chat = voice.chat();
		if (chat == null || !Consent.given(speaker, Consent.Kind.VOICE)) {
			return;
		}
		Tone.Base base = voice.store.base(speaker);
		Phrases.Result result = Phrases.make(cut, base, SpeechToText.Engine.get());
		if (result.reject() != null) {
			refused.computeIfAbsent(speaker, id -> new ConcurrentHashMap<>()).merge(result.reject(), 1, Integer::sum);
			return;
		}
		base.learn(result.tone(), result.mood());
		if (press == null) {
			press = chat.codec();
		}
		short[] pcm = result.pcm();
		byte[][] frames = new byte[(pcm.length + Dsp.FRAME - 1) / Dsp.FRAME][];
		for (int i = 0; i < frames.length; i++) {
			frames[i] = press.encode(Arrays.copyOfRange(pcm, i * Dsp.FRAME, (i + 1) * Dsp.FRAME));
		}
		Phrase phrase = new Phrase(UUID.randomUUID(), speaker, result.mood(), result.text(), result.score(), System.currentTimeMillis(), frames, voice.where.getOrDefault(speaker, 0));
		voice.store.add(phrase);
		voice.replies.said(phrase, result.tone());
		Speech.hear(speaker, phrase.text);
		voice.store.saveBase(speaker);
	}

	/** Забыть и то, что ещё режется. Дальше в очереди фонового потока только новые слова. */
	void forget(UUID speaker) {
		Ear ear = ears.get(speaker);
		back.execute(() -> {
			if (ear != null) {
				ear.slicer.reset();
			}
			voice.store.erase(speaker);
		});
	}

	/** Чат выключился: сжатие принадлежало ему. Зовут, когда потоки уже стоят, или из live. */
	void disconnect() {
		ears.values().forEach(ear -> {
			back.execute(ear.slicer::flush);
			ear.codec.close();
		});
		ears.clear();
		back.execute(() -> {
			if (press != null) {
				press.close();
				press = null;
			}
		});
	}

	private static long ms() {
		return System.nanoTime() / 1_000_000 + 1_000_000_000L;
	}
}
