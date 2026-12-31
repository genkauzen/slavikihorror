package ru.slaviki.horror.gear;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Кольцевой буфер последних 22 секунд звука и голоса для каждого игрока с надетой VHS-камерой.
 * Лежит в модуле gear, чтобы модуль voice просто передавал сюда пакеты без обратных зависимостей.
 */
public final class TapeMic {
	private static final int BUFFER_SECONDS = 22;
	private static final int RATE = Tape.VOICE_RATE;
	private static final int RING_SIZE = BUFFER_SECONDS * RATE;
	private static final int DECIMATE = 48000 / RATE;
	private static final long GRACE_MS = 5_000L;
	private static final int MAX_CUES = 512;
	private static final int VOICE_SILENCE_PEAK = 80;

	private record StampedCue(long timeMs, String soundId, float volume, float pitch) {
	}

	private static final class Ear {
		volatile ServerLevel level;
		volatile Vec3 eye = Vec3.ZERO;
		volatile boolean active;
		volatile long inactiveSinceMs;

		final int[] ring = new int[RING_SIZE];
		long headSample;
		long baseEpochMs;
		boolean started;
		final Map<UUID, Long> speakerCursor = new HashMap<>();
		final ArrayDeque<StampedCue> cues = new ArrayDeque<>();
		long lastCueGc;

		void resetClock(long nowMs) {
			Arrays.fill(ring, 0);
			headSample = 0;
			baseEpochMs = nowMs;
			started = true;
			speakerCursor.clear();
		}

		void advanceTo(long nowMs) {
			if (!started) {
				resetClock(nowMs);
				return;
			}
			long wantSample = (nowMs - baseEpochMs) * RATE / 1000L;
			if (wantSample < headSample - RING_SIZE) {
				resetClock(nowMs);
				return;
			}
			if (wantSample > headSample) {
				long gap = wantSample - headSample;
				if (gap >= RING_SIZE) {
					Arrays.fill(ring, 0);
					headSample = wantSample;
				} else {
					for (long s = headSample; s < wantSample; s++) {
						ring[(int) (s % RING_SIZE)] = 0;
					}
					headSample = wantSample;
				}
			}
		}

		void mix(UUID sourceKey, short[] pcm48k, float gain, long nowMs) {
			if (gain <= 0.005f || pcm48k == null || pcm48k.length < DECIMATE) {
				return;
			}
			advanceTo(nowMs);
			int len = pcm48k.length / DECIMATE;
			long targetEnd = headSample;
			long cursor;
			Long prev = speakerCursor.get(sourceKey);
			if (prev == null || prev < targetEnd - RATE / 2 || prev > targetEnd + RATE / 4) {
				cursor = Math.max(0L, targetEnd - len);
			} else {
				cursor = prev;
			}
			if (cursor < headSample - RING_SIZE) {
				cursor = headSample - len;
			}
			long writeEnd = cursor + len;
			if (writeEnd > headSample) {
				for (long s = headSample; s < writeEnd; s++) {
					ring[(int) (s % RING_SIZE)] = 0;
				}
				headSample = writeEnd;
			}
			for (int i = 0; i < len; i++) {
				int base = i * DECIMATE;
				int sum = 0;
				for (int j = 0; j < DECIMATE; j++) {
					sum += pcm48k[base + j];
				}
				int sample = Math.round((sum / (float) DECIMATE) * gain);
				long pos = cursor + i;
				if (pos >= 0 && headSample - pos <= RING_SIZE) {
					int idx = (int) (pos % RING_SIZE);
					int mixed = ring[idx] + sample;
					ring[idx] = Math.clamp(mixed, -32767, 32767);
				}
			}
			speakerCursor.put(sourceKey, cursor + len);
		}

		void addCue(long nowMs, String soundId, float volume, float pitch) {
			if (soundId == null || soundId.isEmpty() || volume < 0.03f) {
				return;
			}
			if (nowMs - lastCueGc > 1000L) {
				lastCueGc = nowMs;
				long cutoff = nowMs - BUFFER_SECONDS * 1000L;
				while (!cues.isEmpty() && cues.peekFirst().timeMs < cutoff) {
					cues.removeFirst();
				}
			}
			StampedCue last = cues.peekLast();
			if (last != null && nowMs - last.timeMs < 40L && last.soundId.equals(soundId)) {
				if (volume > last.volume) {
					cues.removeLast();
					cues.addLast(new StampedCue(nowMs, soundId, volume, pitch));
				}
				return;
			}
			cues.addLast(new StampedCue(nowMs, soundId, volume, pitch));
			while (cues.size() > MAX_CUES) {
				cues.removeFirst();
			}
		}
	}

	/** Снимок звука перед обрезкой под реальную длину видео */
	public record AudioSnapshot(int requestedMs, List<Tape.SoundCue> sounds, int voiceRate, byte[] voicePcmUlaw, boolean hasVoice) {
	}

	private static final UUID DIRECT_KEY = new UUID(0x534C5632L, 0xD1EC7000L);
	private static final UUID WORLD_VOICE_KEY = new UUID(0x534C5632L, 0xA01CE000L);
	private static final Map<UUID, Ear> EARS = new ConcurrentHashMap<>();

	private TapeMic() {
	}

	private static long nowMs() {
		return System.currentTimeMillis();
	}

	private static boolean wearsHeadcam(ServerPlayer player) {
		ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
		return head.is(Things.HEADCAM) && Battery.works(head);
	}

	static void tick(MinecraftServer server) {
		long now = nowMs();
		java.util.Set<UUID> alive = new java.util.HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (player.isAlive() && wearsHeadcam(player)) {
				alive.add(id);
				Ear ear = EARS.computeIfAbsent(id, k -> new Ear());
				ear.level = player.serverLevel();
				ear.eye = player.getEyePosition();
				ear.active = true;
				ear.inactiveSinceMs = 0L;
			}
		}
		EARS.entrySet().removeIf(entry -> {
			if (alive.contains(entry.getKey())) {
				return false;
			}
			Ear ear = entry.getValue();
			if (ear.active) {
				ear.active = false;
				ear.inactiveSinceMs = now;
				return false;
			}
			return now - ear.inactiveSinceMs > GRACE_MS;
		});
	}

	static void clear() {
		EARS.clear();
	}

	/** Голос самого владельца камеры с микрофона (48 кГц моно) */
	public static void voiceOwn(UUID speaker, short[] pcm48k) {
		Ear ear = EARS.get(speaker);
		if (ear == null || (!ear.active && nowMs() - ear.inactiveSinceMs > GRACE_MS)) {
			return;
		}
		long now = nowMs();
		synchronized (ear) {
			ear.mix(speaker, pcm48k, 1.0f, now);
		}
	}

	/** Чужой голос в мире (игрок или мимик). speakerOrNull исключается, чтобы не двоилось. */
	public static void voiceWorld(UUID speakerOrNull, ServerLevel level, Vec3 at, double range, short[] pcm48k) {
		if (EARS.isEmpty() || range <= 0.1) {
			return;
		}
		long now = nowMs();
		UUID key = speakerOrNull != null ? speakerOrNull : WORLD_VOICE_KEY;
		for (var entry : EARS.entrySet()) {
			if (entry.getKey().equals(speakerOrNull)) {
				continue;
			}
			Ear ear = entry.getValue();
			if (!ear.active || ear.level != level) {
				continue;
			}
			double dist = ear.eye.distanceTo(at);
			if (dist >= range) {
				continue;
			}
			float gain = (float) Math.max(0.0, 1.0 - dist / range);
			synchronized (ear) {
				ear.mix(key, pcm48k, gain, now);
			}
		}
	}

	/** Звук из рации прямо в ухо владельцу камеры */
	public static void voiceDirect(UUID listener, short[] pcm48k, float gain) {
		Ear ear = EARS.get(listener);
		if (ear == null || !ear.active) {
			return;
		}
		long now = nowMs();
		synchronized (ear) {
			ear.mix(DIRECT_KEY, pcm48k, gain, now);
		}
	}

	private static boolean skipSound(String soundId, SoundSource kind) {
		if (kind == SoundSource.MUSIC || soundId == null) {
			return true;
		}
		return soundId.equals("slaviki_gear:static")
				|| soundId.equals("slaviki_gear:tape.eject")
				|| soundId.equals("slaviki_gear:tape.insert")
				|| soundId.equals("slaviki_story:pencil")
				|| soundId.equals("slaviki_story:paper");
	}

	/** Обычный игровой звук в мире */
	public static void sound(ServerLevel level, double x, double y, double z, String soundId, SoundSource kind, float volume, float pitch, double range) {
		if (EARS.isEmpty() || volume < 0.03f || skipSound(soundId, kind)) {
			return;
		}
		double maxRange = Math.max(16.0, range);
		long now = nowMs();
		for (Ear ear : EARS.values()) {
			if (!ear.active || ear.level != level) {
				continue;
			}
			double dist = ear.eye.distanceTo(new Vec3(x, y, z));
			if (dist > maxRange) {
				continue;
			}
			float att = (float) Math.max(0.0, 1.0 - dist / maxRange);
			float vol = Math.min(2.0f, volume * (dist < 4.0 ? 1.0f : att));
			if (vol >= 0.03f) {
				synchronized (ear) {
					ear.addCue(now, soundId, vol, pitch);
				}
			}
		}
	}

	/** Личный звук (крик Интрудера, сердцебиение, предупреждение) через playNotifySound */
	public static void soundDirect(ServerPlayer player, String soundId, SoundSource kind, float volume, float pitch) {
		if (volume < 0.03f || skipSound(soundId, kind)) {
			return;
		}
		Ear ear = EARS.get(player.getUUID());
		if (ear == null || (!ear.active && nowMs() - ear.inactiveSinceMs > GRACE_MS)) {
			return;
		}
		long now = nowMs();
		synchronized (ear) {
			ear.addCue(now, soundId, Math.min(2.0f, volume), pitch);
		}
	}

	/** Инжект тестовых сэмплов голоса и звуков для GameTest */
	public static void injectForTest(ServerPlayer player, short[] pcm48k, String soundId, float volume, float pitch) {
		Ear ear = EARS.computeIfAbsent(player.getUUID(), k -> new Ear());
		ear.level = player.serverLevel();
		ear.eye = player.getEyePosition();
		ear.active = true;
		long now = nowMs();
		synchronized (ear) {
			if (pcm48k != null && pcm48k.length >= DECIMATE) {
				ear.mix(player.getUUID(), pcm48k, 1.0f, now);
			}
			if (soundId != null && !soundId.isEmpty()) {
				ear.addCue(now, soundId, volume, pitch);
			}
		}
	}

	/** Снимает последние seconds секунд звука и голоса владельца камеры */
	public static AudioSnapshot snapshot(UUID playerId, int seconds) {
		int reqMs = Math.max(1, seconds) * 1000;
		Ear ear = EARS.get(playerId);
		if (ear == null) {
			return new AudioSnapshot(reqMs, List.of(), 0, new byte[0], false);
		}
		long now = nowMs();
		long fromMs = now - reqMs;
		int count = Math.min(RING_SIZE, Math.max(1, seconds) * RATE);
		short[] pcm = new short[count];
		List<Tape.SoundCue> cues = new ArrayList<>();
		int peak = 0;
		synchronized (ear) {
			if (ear.started) {
				ear.advanceTo(now);
				long startSample = ear.headSample - count;
				for (int i = 0; i < count; i++) {
					long s = startSample + i;
					int v = s >= 0 ? ear.ring[(int) (s % RING_SIZE)] : 0;
					pcm[i] = (short) v;
					int av = Math.abs(v);
					if (av > peak) {
						peak = av;
					}
				}
			}
			for (StampedCue cue : ear.cues) {
				if (cue.timeMs >= fromMs && cue.timeMs <= now) {
					cues.add(new Tape.SoundCue((int) (cue.timeMs - fromMs), cue.soundId, cue.volume, cue.pitch));
				}
			}
		}
		if (cues.size() > Tape.MAX_SOUNDS) {
			cues = new ArrayList<>(cues.subList(cues.size() - Tape.MAX_SOUNDS, cues.size()));
		}
		if (peak < VOICE_SILENCE_PEAK) {
			return new AudioSnapshot(reqMs, cues, 0, new byte[0], false);
		}
		// лёгкий фильтр микрофона VHS-камеры: срез ниже ~220 Гц и выше ~3400 Гц + мягкое ограничение
		float hpAlpha = 0.84f;
		float lpAlpha = 0.65f;
		float prevIn = 0f, prevHp = 0f, prevLp = 0f;
		byte[] ulaw = new byte[count];
		for (int i = 0; i < count; i++) {
			float x = pcm[i] / 32768f;
			float hp = hpAlpha * (prevHp + x - prevIn);
			prevIn = x;
			prevHp = hp;
			float lp = prevLp + lpAlpha * (hp - prevLp);
			prevLp = lp;
			float sat = (float) Math.tanh(lp * 1.25f) * 0.92f;
			short out = (short) Math.clamp(Math.round(sat * 32767f), -32767, 32767);
			ulaw[i] = encodeUlaw(out);
		}
		return new AudioSnapshot(reqMs, cues, RATE, ulaw, true);
	}

	/** Обрезает начало аудио под реальную длительность записанного видео, чтобы звук и рот совпадали */
	public static Tape.Recording trimToDuration(List<Tape.Frame> frames, AudioSnapshot snap) {
		if (snap == null) {
			return new Tape.Recording(frames, List.of(), 0, new byte[0]);
		}
		int actualMs = Math.max(1000, frames.size() * 1000 / Tape.FPS);
		int shift = Math.max(0, snap.requestedMs - actualMs);
		List<Tape.SoundCue> trimmedCues = new ArrayList<>(snap.sounds.size());
		for (Tape.SoundCue cue : snap.sounds) {
			int shifted = cue.ms() - shift;
			if (shifted >= 0 && shifted <= actualMs + 100) {
				trimmedCues.add(new Tape.SoundCue(shifted, cue.soundId(), cue.volume(), cue.pitch()));
			}
		}
		byte[] compressed = new byte[0];
		int rate = 0;
		if (snap.hasVoice && snap.voicePcmUlaw.length > 0) {
			int wantSamples = Math.min(snap.voicePcmUlaw.length, Math.max(1, actualMs * snap.voiceRate / 1000));
			int from = snap.voicePcmUlaw.length - wantSamples;
			byte[] slice = from == 0 ? snap.voicePcmUlaw : Arrays.copyOfRange(snap.voicePcmUlaw, from, snap.voicePcmUlaw.length);
			byte[] packed = compress(slice);
			if (packed.length > 0 && packed.length <= Tape.MAX_VOICE_COMPRESSED) {
				compressed = packed;
				rate = snap.voiceRate;
			}
		}
		return new Tape.Recording(frames, trimmedCues, rate, compressed);
	}

	/** G.711 u-law кодирование 16-бит PCM -> 8-бит */
	public static byte encodeUlaw(short sample) {
		int s = sample;
		int sign = (s >> 8) & 0x80;
		if (sign != 0) {
			s = -s;
		}
		if (s > 32635) {
			s = 32635;
		}
		s += 132;
		int exp = 7;
		for (int mask = 0x4000; (s & mask) == 0 && exp > 0; exp--, mask >>= 1) {
		}
		int mant = (s >> (exp + 3)) & 0x0F;
		return (byte) (~(sign | (exp << 4) | mant));
	}

	/** G.711 u-law декодирование 8-бит -> 16-бит PCM */
	public static short decodeUlaw(byte u) {
		int v = (~u) & 0xFF;
		int sign = v & 0x80;
		int exp = (v >> 4) & 0x07;
		int mant = v & 0x0F;
		int s = ((mant << 3) + 132) << exp;
		s -= 132;
		return (short) (sign != 0 ? -s : s);
	}

	public static byte[] compress(byte[] raw) {
		Deflater deflater = new Deflater(Deflater.BEST_SPEED);
		deflater.setInput(raw);
		deflater.finish();
		ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, raw.length / 2));
		byte[] buf = new byte[4096];
		while (!deflater.finished()) {
			int n = deflater.deflate(buf);
			if (n > 0) {
				out.write(buf, 0, n);
			}
		}
		deflater.end();
		return out.toByteArray();
	}

	public static byte[] decompress(byte[] compressed, int maxOut) {
		Inflater inflater = new Inflater();
		inflater.setInput(compressed);
		ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxOut, Math.max(256, compressed.length * 3)));
		byte[] buf = new byte[4096];
		try {
			while (!inflater.finished() && out.size() < maxOut) {
				int n = inflater.inflate(buf);
				if (n <= 0) {
					if (inflater.needsInput() || inflater.needsDictionary()) {
						break;
					}
				} else {
					out.write(buf, 0, Math.min(n, maxOut - out.size()));
				}
			}
		} catch (DataFormatException e) {
			return new byte[0];
		} finally {
			inflater.end();
		}
		return out.toByteArray();
	}
}
