package ru.slaviki.horror.voice.client;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.lwjgl.BufferUtils;
import ru.slaviki.horror.voice.Air;
import ru.slaviki.horror.voice.Jam;
import ru.slaviki.horror.voice.RadioFilter;
import ru.slaviki.horror.voice.RadioNet;

/** Чужие шаги и двери из рации: обычный звук игры, пропущенный через фильтр эфира */
final class AirSound extends AbstractSoundInstance {
	/** У игры всего 8 потоковых каналов, один занят музыкой */
	private static final int MAX = 4;
	private static final List<AirSound> PLAYING = new ArrayList<>();

	private final Jam jam;
	/** Из станции слышно на всю кабину, из чужой рации - рядом */
	private final float reach;

	private AirSound(RadioNet.Sound sound, Entity holder) {
		super(sound.sound().value(), SoundSource.PLAYERS, RandomSource.create(sound.seed()));
		jam = sound.jam();
		reach = sound.at() != null ? Air.ROOM : Air.AROUND;
		volume = sound.volume() * (holder == null ? .45f : .3f);
		pitch = sound.pitch();
		if (sound.at() != null) {
			x = sound.at().getX() + .5;
			y = sound.at().getY() + .5;
			z = sound.at().getZ() + .5;
		} else if (holder == null) {
			relative = true;
			attenuation = Attenuation.NONE;
		} else {
			x = holder.getX();
			y = holder.getEyeY();
			z = holder.getZ();
		}
	}

	static void play(Minecraft mc, RadioNet.Sound sound) {
		if (mc.level == null) {
			return;
		}
		Entity holder = sound.holder() < 0 ? null : mc.level.getEntity(sound.holder());
		if (holder == null && sound.holder() >= 0) {
			return;
		}
		SoundManager sounds = mc.getSoundManager();
		PLAYING.removeIf(s -> !sounds.isActive(s));
		if (PLAYING.size() < MAX) {
			AirSound instance = new AirSound(sound, holder);
			PLAYING.add(instance);
			sounds.play(instance);
		}
	}

	/** Просим игру читать звук потоком: только тогда его можно пропустить через фильтр */
	@Override
	public WeighedSoundEvents resolve(SoundManager manager) {
		WeighedSoundEvents events = super.resolve(manager);
		if (sound != null && sound != SoundManager.EMPTY_SOUND && sound != SoundManager.INTENTIONALLY_EMPTY_SOUND) {
			sound = new Sound(sound.getLocation(), sound.getVolume(), sound.getPitch(), sound.getWeight(), sound.getType(), true, false, (int) reach);
		}
		return events;
	}

	@Override
	public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary loader, ResourceLocation id, boolean repeat) {
		return loader.getStream(id, false).thenApply(stream -> new Filtered(stream, jam));
	}

	/** Читает 16 бит, стерео сводит в моно */
	private static final class Filtered implements AudioStream {
		private final AudioStream from;
		private final AudioFormat format;
		private final RadioFilter filter;
		private final Jam jam;
		private final int channels;

		Filtered(AudioStream from, Jam jam) {
			this.from = from;
			this.jam = jam;
			channels = from.getFormat().getChannels();
			float rate = from.getFormat().getSampleRate();
			format = new AudioFormat(rate, 16, 1, true, false);
			filter = new RadioFilter(rate, System.nanoTime());
		}

		@Override
		public AudioFormat getFormat() {
			return format;
		}

		@Override
		public ByteBuffer read(int size) throws IOException {
			ByteBuffer raw = from.read(size * channels);
			if (raw == null) {
				return null;
			}
			short[] pcm = new short[raw.remaining() / 2 / channels];
			for (int i = 0; i < pcm.length; i++) {
				int sum = 0;
				for (int c = 0; c < channels; c++) {
					sum += raw.getShort(raw.position() + (i * channels + c) * 2);
				}
				pcm[i] = (short) (sum / channels);
			}
			ByteBuffer out = BufferUtils.createByteBuffer(pcm.length * 2);
			for (short x : filter.run(pcm, jam)) {
				out.putShort(x);
			}
			return out.flip();
		}

		@Override
		public void close() throws IOException {
			from.close();
		}
	}
}
