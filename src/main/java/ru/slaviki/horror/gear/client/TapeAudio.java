package ru.slaviki.horror.gear.client;

import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.slf4j.Logger;
import ru.slaviki.horror.gear.Tape;
import ru.slaviki.horror.gear.TapeMic;

/**
 * Воспроизводит голос (через OpenAL с тёплым шипением плёнки) и записанные игровые звуки синхронно с видеокадрами.
 */
final class TapeAudio {
	private static final Logger LOG = LogUtils.getLogger();

	private final int expectedVoiceBytes;
	private final int voiceRate;
	private byte[] compressedVoice;
	private int receivedVoiceBytes;
	private boolean voiceDecoded;

	private List<Tape.SoundCue> cues = List.of();
	private int lastCueMs = -1;
	private int lastPlaybackMs;

	private int alBuffer = -1;
	private int alSource = -1;
	private float voiceDurationSec;
	private boolean alFailed;
	private boolean wasPlaying;
	/** Откуда звучит: null - в ушах зрителя, иначе из монитора на стене */
	private Vec3 place;

	/** Дальше стольких блоков монитор не слышно */
	private static final float FAR = 18;

	void from(Vec3 place) {
		this.place = place;
		locate();
	}

	private void locate() {
		if (alSource < 0 || alFailed) {
			return;
		}
		AL10.alSourcei(alSource, AL10.AL_SOURCE_RELATIVE, place == null ? AL10.AL_TRUE : AL10.AL_FALSE);
		AL10.alSource3f(alSource, AL10.AL_POSITION, place == null ? 0 : (float) place.x, place == null ? 0 : (float) place.y, place == null ? 0 : (float) place.z);
		if (place != null) {      // так же затихают с расстоянием звуки самой игры
			AL10.alSourcei(alSource, AL10.AL_DISTANCE_MODEL, AL11.AL_LINEAR_DISTANCE);
			AL10.alSourcef(alSource, AL10.AL_MAX_DISTANCE, FAR);
			AL10.alSourcef(alSource, AL10.AL_ROLLOFF_FACTOR, 1);
			AL10.alSourcef(alSource, AL10.AL_REFERENCE_DISTANCE, 0);
		}
	}

	TapeAudio(int expectedVoiceBytes, int voiceRate) {
		this.expectedVoiceBytes = Math.max(0, expectedVoiceBytes);
		this.voiceRate = voiceRate;
		if (this.expectedVoiceBytes > 0 && this.expectedVoiceBytes <= Tape.MAX_VOICE_COMPRESSED) {
			this.compressedVoice = new byte[this.expectedVoiceBytes];
		}
	}

	void setSounds(List<Tape.SoundCue> sounds) {
		this.cues = sounds == null ? List.of() : new ArrayList<>(sounds);
	}

	void appendVoice(int offset, byte[] chunk, int currentMs, boolean playing, boolean muted) {
		if (compressedVoice == null || voiceDecoded || chunk == null || chunk.length == 0) {
			return;
		}
		if (offset < 0 || offset + chunk.length > compressedVoice.length) {
			return;
		}
		System.arraycopy(chunk, 0, compressedVoice, offset, chunk.length);
		receivedVoiceBytes = Math.max(receivedVoiceBytes, offset + chunk.length);
		if (receivedVoiceBytes >= compressedVoice.length) {
			voiceDecoded = true;
			buildOpenAlBuffer(currentMs, playing, muted);
		}
	}

	private void buildOpenAlBuffer(int currentMs, boolean playing, boolean muted) {
		if (alFailed || compressedVoice == null || voiceRate < 4000) {
			return;
		}
		try {
			if (ALC10.alcGetCurrentContext() == 0L) {
				return;
			}
			int maxSamples = Tape.MAX_FRAMES * 1000 / Tape.FPS * voiceRate / 1000 + voiceRate;
			byte[] ulaw = TapeMic.decompress(compressedVoice, maxSamples);
			if (ulaw.length == 0) {
				return;
			}
			ShortBuffer pcm = BufferUtils.createShortBuffer(ulaw.length);
			Random rng = new Random(0x534C5632L);
			float hissLp = 0f;
			for (int i = 0; i < ulaw.length; i++) {
				int s = TapeMic.decodeUlaw(ulaw[i]);
				float white = (rng.nextFloat() * 2f - 1f) * 260f;
				hissLp += 0.35f * (white - hissLp);
				pcm.put((short) Math.clamp(Math.round(s + hissLp), -32767, 32767));
			}
			pcm.flip();
			voiceDurationSec = ulaw.length / (float) voiceRate;

			alBuffer = AL10.alGenBuffers();
			AL10.alBufferData(alBuffer, AL10.AL_FORMAT_MONO16, pcm, voiceRate);
			alSource = AL10.alGenSources();
			AL10.alSourcei(alSource, AL10.AL_BUFFER, alBuffer);
			locate();
			AL10.alSourcef(alSource, AL10.AL_GAIN, gain(Minecraft.getInstance(), muted));
			if (currentMs > 0) {
				AL10.alSourcef(alSource, AL11.AL_SEC_OFFSET, Math.min(Math.max(0f, voiceDurationSec - 0.05f), currentMs / 1000f));
			}
			if (playing) {
				AL10.alSourcePlay(alSource);
				wasPlaying = true;
			}
		} catch (Throwable t) {
			alFailed = true;
			LOG.warn("Не удалось запустить OpenAL-звук кассеты", t);
			close();
		}
	}

	private static float gain(Minecraft mc, boolean muted) {
		if (muted) {
			return 0f;
		}
		float master = mc.options.getSoundSourceVolume(SoundSource.MASTER);
		float voice = mc.options.getSoundSourceVolume(SoundSource.VOICE);
		return Math.clamp(master * Math.max(0.15f, voice) * 0.92f, 0f, 1f);
	}

	void update(Minecraft mc, boolean playing, int currentMs, boolean muted) {
		if (currentMs < lastPlaybackMs) {
			seek(currentMs, playing, muted);
		}
		lastPlaybackMs = currentMs;

		// синхронизация звуковых событий Minecraft
		if (playing && !muted && !cues.isEmpty()) {
			int from = lastCueMs < 0 ? Math.max(0, currentMs - 150) : lastCueMs;
			for (Tape.SoundCue cue : cues) {
				if (cue.ms() > from && cue.ms() <= currentMs) {
					ResourceLocation id = ResourceLocation.tryParse(cue.soundId());
					if (id != null) {
						BuiltInRegistries.SOUND_EVENT.getOptional(id).ifPresent(event -> {
							float vol = Math.clamp(cue.volume() * 0.72f, 0.02f, 0.85f);
							float pitch = Math.clamp(cue.pitch() * 0.96f, 0.5f, 2.0f);
							mc.getSoundManager().play(place == null ? SimpleSoundInstance.forUI(event, pitch, vol)
									: new SimpleSoundInstance(event, SoundSource.BLOCKS, vol, pitch, RandomSource.create(), place.x, place.y, place.z));
						});
					}
				}
			}
			lastCueMs = currentMs;
		} else if (lastCueMs < 0) {
			lastCueMs = currentMs;
		}

		// синхронизация OpenAL-дорожки голоса
		if (alSource >= 0 && !alFailed) {
			try {
				if (ALC10.alcGetCurrentContext() == 0L) {
					return;
				}
				AL10.alSourcef(alSource, AL10.AL_GAIN, gain(mc, muted));
				float targetSec = Math.max(0f, currentMs / 1000f);
				if (playing && targetSec < voiceDurationSec) {
					int state = AL10.alGetSourcei(alSource, AL10.AL_SOURCE_STATE);
					if (state != AL10.AL_PLAYING) {
						AL10.alSourcef(alSource, AL11.AL_SEC_OFFSET, Math.min(targetSec, Math.max(0f, voiceDurationSec - 0.05f)));
						AL10.alSourcePlay(alSource);
					} else if (!wasPlaying) {
						AL10.alSourcePlay(alSource);
					} else {
						float offset = AL10.alGetSourcef(alSource, AL11.AL_SEC_OFFSET);
						if (Math.abs(offset - targetSec) > 0.45f) {
							AL10.alSourcef(alSource, AL11.AL_SEC_OFFSET, Math.min(targetSec, Math.max(0f, voiceDurationSec - 0.05f)));
						}
					}
					wasPlaying = true;
				} else if (wasPlaying) {
					AL10.alSourcePause(alSource);
					wasPlaying = false;
				}
			} catch (Throwable t) {
				alFailed = true;
				LOG.warn("Ошибка OpenAL при показе кассеты", t);
				close();
			}
		}
	}

	void seek(int targetMs, boolean playing, boolean muted) {
		lastCueMs = Math.max(-1, targetMs - 1);
		lastPlaybackMs = targetMs;
		if (alSource >= 0 && !alFailed) {
			try {
				if (ALC10.alcGetCurrentContext() == 0L) {
					return;
				}
				AL10.alSourcef(alSource, AL10.AL_GAIN, gain(Minecraft.getInstance(), muted));
				float sec = Math.clamp(targetMs / 1000f, 0f, Math.max(0f, voiceDurationSec - 0.05f));
				AL10.alSourcef(alSource, AL11.AL_SEC_OFFSET, sec);
				if (playing && sec < voiceDurationSec) {
					AL10.alSourcePlay(alSource);
					wasPlaying = true;
				} else {
					AL10.alSourcePause(alSource);
					wasPlaying = false;
				}
			} catch (Throwable t) {
				alFailed = true;
				close();
			}
		}
	}

	void restart(boolean muted) {
		seek(0, true, muted);
	}

	void close() {
		int src = alSource;
		int buf = alBuffer;
		alSource = -1;
		alBuffer = -1;
		wasPlaying = false;
		if (src < 0 && buf < 0) {
			return;
		}
		try {
			if (ALC10.alcGetCurrentContext() == 0L) {
				return;
			}
			if (src >= 0) {
				AL10.alSourceStop(src);
				AL10.alDeleteSources(src);
			}
			if (buf >= 0) {
				AL10.alDeleteBuffers(buf);
			}
		} catch (Throwable ignored) {
		}
	}
}
