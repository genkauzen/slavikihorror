package ru.slaviki.horror.voice;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Voices;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderSounds;
import ru.slaviki.horror.signal.Flares;

/**
 * Голос и рации одного запущенного сервера. Потоки: сервер решает, кто кого слышит; live раз в 20 мс шлёт звук; back режет и пишет на диск.
 * Без голосового чата работает только рация как предмет и звуки вокруг.
 */
public final class Voice {
	private static volatile Voice current;
	/** Чат включается сам по себе, раньше или позже нашего сервера */
	private static volatile Chat chat;

	final MinecraftServer server;
	final PhraseStore store;
	final Recorder recorder;
	final VoiceBank bank;
	public final Air air;

	public final CameraMics mics;
	final Replies replies = new Replies(this);
	/** Где сейчас каждый: пишет сервер, читает фоновый поток */
	final java.util.Map<java.util.UUID, Integer> where = new java.util.concurrent.ConcurrentHashMap<>();
	private final ScheduledExecutorService live = Executors.newSingleThreadScheduledExecutor(thread("slaviki-voice-live"));
	private final ExecutorService back = Executors.newSingleThreadExecutor(thread("slaviki-voice-back"));

	private Voice(MinecraftServer server) {
		this.server = server;
		this.store = new PhraseStore(server.getWorldPath(LevelResource.ROOT).resolve("slaviki_voices"));
		this.recorder = new Recorder(this, this::soon, this::later);
		this.bank = new VoiceBank(this);
		this.air = new Air(this);
		this.mics = new CameraMics(this);
		this.later(this.store::load);
		this.live.scheduleAtFixedRate(guard(() -> {
			this.air.step();
			this.bank.step();
			this.mics.step();
		}), 20L, 20L, TimeUnit.MILLISECONDS);
	}

	private static ThreadFactory thread(String name) {
		return task -> {
			Thread thread = new Thread(task, name);
			thread.setDaemon(true);
			return thread;
		};
	}

	/** Ошибка в одном кадре не должна навсегда остановить звук */
	private static Runnable guard(Runnable task) {
		return () -> {
			try {
				task.run();
			} catch (RuntimeException | LinkageError e) {
				PhraseStore.LOG.error("Сбой в звуке", e);
			}
		};
	}

	void soon(Runnable task) {
		if (!live.isShutdown()) {
			live.execute(guard(task));
		}
	}

	void later(Runnable task) {
		if (!back.isShutdown()) {
			back.execute(guard(task));
		}
	}

	public static Voice current() {
		return current;
	}

	public static boolean ready() {
		return chat != null;
	}

	Chat chat() {
		return chat;
	}

	static void start(MinecraftServer server) {
		current = new Voice(server);
		current.later(Voice::words);
		if (chat != null) {
			Voices.Bank.set(current.bank);
		}
	}

	/** Слова понимает только хост и только если модель положена рядом с настройками. Грузится один раз, в фоновом потоке */
	private static void words() {
		if (SpeechToText.Engine.get() != SpeechToText.NONE) {
			return;
		}
		java.nio.file.Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("slaviki_asr").toAbsolutePath().normalize();
		try {
			String missing = TinyAsr.missing(dir);
			if (missing != null) {
				PhraseStore.LOG.info("Распознавание слов выключено ({})", missing);
				return;
			}
			TinyAsr asr = TinyAsr.load(dir);
			if (asr != null) {
				SpeechToText.Engine.set(asr);
				PhraseStore.LOG.info("Распознавание слов включено (TinyAsr: {}, ОС {})", asr.libraryName(), System.getProperty("os.name", "unknown"));
			}
		} catch (Throwable e) {      // чужая система или битый файл: играем по интонации
			PhraseStore.LOG.warn("Распознавание слов не запустилось из {}", dir, e);
		}
	}

	static void stop() {
		Voice voice = current;
		if (voice == null) {
			return;
		}
		Voices.Bank.set(Voices.NONE);
		current = null;
		voice.soon(voice::silence);
		finish(voice.live);
		finish(voice.back);
	}

	private static void finish(ExecutorService threads) {
		threads.shutdown();
		try {
			if (!threads.awaitTermination(3, TimeUnit.SECONDS)) {
				PhraseStore.LOG.warn("Звук не успел закончить работу");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private void silence() {
		this.air.shut();
		this.bank.shut();
		this.mics.shut();
		this.recorder.disconnect();
	}

	private boolean backfilled;

	/** Чат запустился, теперь Intruder может говорить */
	public static void connect(Chat ready) {
		chat = ready;
		PhraseStore.LOG.info("Голосовой чат запущен");
		if (current != null) {
			Voices.Bank.set(current.bank);
			current.later(current::backfillTranscripts);
		}
	}

	/** Бережная фоновая доразметка до 20 старых нерасшифрованных фраз при включённом tinyASR */
	private void backfillTranscripts() {
		SpeechToText words = SpeechToText.Engine.get();
		Chat active = chat;
		if (backfilled || active == null || words == SpeechToText.NONE) {
			return;
		}
		backfilled = true;
		int left = 20, done = 0;
		Chat.Codec codec = active.codec();
		try {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (left <= 0) {
					break;
				}
				UUID id = player.getUUID();
				for (Phrase p : List.copyOf(store.of(id))) {
					if (left <= 0) {
						break;
					}
					if (!p.text.isEmpty() || p.forgotten || p.frames.length == 0) {
						continue;
					}
					left--;
					try {
						short[] pcm = new short[p.frames.length * Dsp.FRAME];
						for (int i = 0; i < p.frames.length; i++) {
							short[] part = codec.decode(p.frames[i]);
							if (part != null && part.length == Dsp.FRAME) {
								System.arraycopy(part, 0, pcm, i * Dsp.FRAME, Dsp.FRAME);
							}
						}
						String text = words.recognize(pcm);
						if (text != null && !text.isBlank()) {
							Phrase updated = new Phrase(p.id, p.speaker, p.mood, text, p.score, p.time, p.frames, p.where);
							updated.heard.putAll(p.heard);
							store.replace(p, updated);
							done++;
						}
					} catch (RuntimeException e) {
						PhraseStore.LOG.warn("Не удалось доразметить фразу {}", p.id, e);
					}
				}
			}
		} finally {
			codec.close();
		}
		if (done > 0) {
			PhraseStore.LOG.info("Доразмечено старых голосовых фраз: {}", done);
		}
	}

	public static void disconnect() {
		Voices.Bank.set(Voices.NONE);
		Voice voice = current;
		if (voice != null) {
			voice.soon(voice::silence);
		}
		chat = null;
	}

	/** Пакет с микрофона, из любого потока */
	public static void microphone(java.util.UUID speaker, byte[] opus, boolean whisper) {
		Voice voice = current;
		if (voice != null) {
			voice.recorder.packet(speaker, opus, whisper);
		}
	}

	/** Этот голос он уже слышит из планшета или рации: живой, тише и с другой задержкой, был бы эхом */
	public static boolean already(UUID speaker, UUID listener, double range) {
		Voice voice = current;
		return voice != null && (voice.air.carries(speaker, listener) || voice.mics.instead(speaker, listener, range));
	}

	/** reached - дальше скольких блоков звук к зрителю камеры сам не придёт и его надо послать отдельно */
	public void sound(
		ServerLevel level,
		Entity source,
		double x,
		double y,
		double z,
		Holder<SoundEvent> sound,
		SoundSource kind,
		float volume,
		float pitch,
		long seed,
		double reached
	) {
		this.air.overheard(level, source, x, y, z, sound, kind, volume, pitch, seed, sound.value().getRange(volume));
		this.mics.sound(level, source, x, y, z, sound, kind, volume, pitch, seed, reached);
		ru.slaviki.horror.gear.TapeMic.sound(level, x, y, z, sound.value().getLocation().toString(), kind, volume, pitch, sound.value().getRange(volume));
		if (kind == SoundSource.PLAYERS && sound.value() == SoundEvents.FIREWORK_ROCKET_LAUNCH) {
			Vec3 burst = Flares.at(new Vec3(x, y, z), Flares.RISE);
			this.bursts.add(new Burst(level.getGameTime() + Flares.RISE, level, burst));
		}
	}

	/** Сигнальную ракету в небе рвёт клиент, и ни рация, ни микрофон камеры об этом не знали бы */
	private record Burst(long time, ServerLevel level, Vec3 at) {
	}

	/** Дальше этого пакет о ракете не приходит (Flares), и хлопок зрителю камеры посылаем сами */
	private static final double FLARE = 220;
	private final List<Burst> bursts = new ArrayList<>();

	private void bursts() {
		this.bursts.removeIf(burst -> {
			if (burst.level.getGameTime() < burst.time) {
				return false;
			}
			this.silent(burst.level, null, burst.at, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, SoundSource.PLAYERS, 6, .8f, FLARE);
			return true;
		});
	}

	/** Звук, который клиенты играют сами, без пакета: для рации и динамика планшета его называет сервер */
	public void silent(ServerLevel level, Entity source, Vec3 at, SoundEvent sound, SoundSource kind, float volume, float pitch, double reached) {
		this.sound(level, source, at.x, at.y, at.z, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), kind, volume, pitch, level.random.nextLong(), reached);
	}

	/** Его шаги тоже считает клиент, по ноге на модели. Микрофоны слышат их через каждые STRIDE блоков пути */
	private static final double STRIDE = 1.1;
	private final Map<UUID, Vec3> walked = new HashMap<>();

	private void steps(ServerLevel level) {
		List<Vec3> ears = new ArrayList<>();
		this.air.microphones(level, ears::add);
		this.mics.microphones(level, ears::add);
		Set<Intruder> near = new HashSet<>();
		ears.forEach(ear -> near.addAll(level.getEntitiesOfClass(Intruder.class, new AABB(ear, ear).inflate(IntruderSounds.STEP_RANGE))));
		for (Intruder him : near) {
			Vec3 was = this.walked.get(him.getUUID()), now = him.position();
			if (was != null && was.distanceToSqr(now) < STRIDE * STRIDE) {
				continue;
			}
			this.walked.put(him.getUUID(), now);
			BlockState ground = level.getBlockState(him.getOnPos());
			if (was == null || !him.onGround() || him.steps() == Intruder.Steps.SILENT || ground.isAir()) {
				continue;
			}
			if (him.steps() == Intruder.Steps.HEAVY) {
				boolean soft = ground.is(BlockTags.MINEABLE_WITH_SHOVEL) || ground.is(BlockTags.LEAVES);
				this.silent(level, him, now, soft ? IntruderSounds.STEP_GROUND : IntruderSounds.STEP_FLOOR, SoundSource.HOSTILE, 1, 1, Double.MAX_VALUE);
			} else {
				SoundType type = ground.getSoundType();
				this.silent(level, him, now, type.getStepSound(), SoundSource.PLAYERS, type.getVolume() * .15f, type.getPitch(), Double.MAX_VALUE);
			}
		}
	}

	/** Для дневника: слышен ли человек и как копятся его фразы. Самих слов здесь нет. */
	public String status(ServerPlayer player) {
		String asr = SpeechToText.Engine.get() != SpeechToText.NONE ? "ASR вкл" : "ASR выкл";
		if (chat == null) {
			return "голосового чата нет, " + asr;
		}
		UUID id = player.getUUID();
		int total = store.of(id).size();
		Map<Voices.Mood, Long> moods = store.count(id);
		String byMood = moods.isEmpty() ? "" : " " + moods;
		return (chat.hears(player) ? "голос подключён" : "голос НЕ подключён") + ", " + asr + ", " + recorder.status(id) + ", фраз " + total + byMood;
	}

	void tick() {
		this.air.tick();
		this.mics.tick();
		this.bursts();
		this.server.getAllLevels().forEach(this::steps);
		if (this.server.getTickCount() % 2 == 0) {
			this.recorder.idle();
		}

		if (this.server.getTickCount() % 20 == 0) {
			this.server.getPlayerList().getPlayers().forEach(p -> this.where.put(p.getUUID(), Where.of(p)));
		}

		this.replies.tick(this.server.overworld());
		if (this.server.getTickCount() % 5 == 0) {
			for (ServerPlayer player : this.server.getPlayerList().getPlayers()) {
				double blocks = this.recorder.loudness(player.getUUID());
				if (blocks > 0.0 && player.isAlive() && !player.isSpectator()) {
					Noise.make(player.serverLevel(), player.getEyePosition(), player, blocks, Noise.Kind.VOICE);
				}
			}
		}
	}

	/** Стереть голос. Возвращает, сколько фраз было. */
	public int forget(UUID speaker) {
		int count = this.store.hide(speaker);
		this.recorder.forget(speaker);
		this.replies.forget(speaker);
		return count;
	}
}
