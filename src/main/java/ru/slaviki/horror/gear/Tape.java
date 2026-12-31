package ru.slaviki.horror.gear;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Запись VHS-камеры: кадры JPEG 424x240 (столько строк и было у кассеты), 12 в секунду, плюс звук и голос (SLV2). */
public final class Tape {
	public static final int WIDTH = 424, HEIGHT = 240, FPS = 12;
	/** Больше этого кадр в пакет не влезает */
	public static final int MAX_FRAME = 30_000;
	public static final int MAX_FRAMES = 20 * FPS;
	public static final int VOICE_RATE = 8000;
	public static final int MAX_SOUNDS = 320;
	public static final int MAX_VOICE_COMPRESSED = 220_000;
	private static final int MAGIC_V1 = 0x534C5631;
	private static final int MAGIC_V2 = 0x534C5632;

	/** Наклейка на кассете: чья запись, какой день и время суток в тиках */
	public record Label(UUID id, String who, long day, int clock) {
		public static final Codec<Label> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("id").forGetter(Label::id),
				Codec.STRING.fieldOf("who").forGetter(Label::who),
				Codec.LONG.fieldOf("day").forGetter(Label::day),
				Codec.INT.fieldOf("clock").forGetter(Label::clock)).apply(i, Label::new));
		public static final StreamCodec<FriendlyByteBuf, Label> STREAM = StreamCodec.of((buf, label) -> label.write(buf), Label::read);

		void write(FriendlyByteBuf buf) {
			buf.writeUUID(id);
			buf.writeUtf(who, 64);
			buf.writeVarLong(day);
			buf.writeVarInt(clock);
		}

		static Label read(FriendlyByteBuf buf) {
			return new Label(buf.readUUID(), buf.readUtf(64), buf.readVarLong(), buf.readVarInt());
		}
	}

	/** noise - помехи в этот миг, 0..100 */
	public record Frame(int noise, byte[] jpeg) {
		void write(FriendlyByteBuf buf) {
			buf.writeByte(noise);
			buf.writeByteArray(jpeg);
		}

		static Frame read(FriendlyByteBuf buf) {
			return new Frame(Math.clamp(buf.readByte(), 0, 100), buf.readByteArray(MAX_FRAME));
		}

		/** Похоже на JPEG и не больше положенного: содержимое пришло от чужого клиента */
		boolean valid() {
			return jpeg.length > 100 && jpeg.length <= MAX_FRAME && (jpeg[0] & 0xFF) == 0xFF && (jpeg[1] & 0xFF) == 0xD8;
		}
	}

	/** Игровой звук на ленте: смещение в мс от начала записи */
	public record SoundCue(int ms, String soundId, float volume, float pitch) {
		void write(FriendlyByteBuf buf) {
			buf.writeVarInt(Math.max(0, ms));
			buf.writeUtf(soundId, 128);
			buf.writeFloat(volume);
			buf.writeFloat(pitch);
		}

		static SoundCue read(FriendlyByteBuf buf) {
			return new SoundCue(Math.max(0, buf.readVarInt()), buf.readUtf(128), buf.readFloat(), buf.readFloat());
		}
	}

	/** Полная запись: видео + события звуков + сжатый моно-голос (G.711 u-law + deflate) */
	public record Recording(List<Frame> frames, List<SoundCue> sounds, int voiceRate, byte[] voiceCompressed) {
		public boolean hasAudio() {
			return !sounds.isEmpty() || voiceCompressed.length > 0;
		}
	}

	private Tape() {
	}

	public static void write(DataOutputStream out, List<Frame> frames) throws IOException {
		write(out, new Recording(frames, List.of(), 0, new byte[0]));
	}

	public static void write(DataOutputStream out, Recording rec) throws IOException {
		out.writeInt(MAGIC_V2);
		List<Frame> frames = rec.frames();
		out.writeInt(frames.size());
		for (Frame frame : frames) {
			out.writeByte(frame.noise);
			out.writeInt(frame.jpeg.length);
			out.write(frame.jpeg);
		}
		List<SoundCue> sounds = rec.sounds();
		int cueCount = Math.min(sounds.size(), MAX_SOUNDS);
		out.writeInt(cueCount);
		for (int i = 0; i < cueCount; i++) {
			SoundCue cue = sounds.get(i);
			out.writeInt(Math.max(0, cue.ms()));
			out.writeUTF(cue.soundId().length() > 128 ? cue.soundId().substring(0, 128) : cue.soundId());
			out.writeFloat(cue.volume());
			out.writeFloat(cue.pitch());
		}
		byte[] voice = rec.voiceCompressed();
		if (voice.length > MAX_VOICE_COMPRESSED) {
			voice = new byte[0];
		}
		out.writeInt(voice.length == 0 ? 0 : rec.voiceRate());
		out.writeInt(voice.length);
		if (voice.length > 0) {
			out.write(voice);
		}
	}

	public static List<Frame> read(DataInputStream in) throws IOException {
		return readRecording(in).frames();
	}

	public static Recording readRecording(DataInputStream in) throws IOException {
		int magic = in.readInt();
		if (magic != MAGIC_V1 && magic != MAGIC_V2) {
			throw new IOException("это не кассета");
		}
		int count = in.readInt();
		if (count < 0 || count > MAX_FRAMES) {
			throw new IOException("кадров " + count);
		}
		List<Frame> frames = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			int noise = in.readByte();
			int size = in.readInt();
			if (size < 0 || size > MAX_FRAME) {
				throw new IOException("кадр " + size + " байт");
			}
			byte[] jpeg = in.readNBytes(size);
			if (jpeg.length != size) {
				throw new IOException("кассета обрезана");
			}
			frames.add(new Frame(Math.clamp(noise, 0, 100), jpeg));
		}
		if (magic == MAGIC_V1) {
			return new Recording(frames, List.of(), 0, new byte[0]);
		}
		int cueCount = in.readInt();
		if (cueCount < 0 || cueCount > MAX_SOUNDS) {
			throw new IOException("звуков " + cueCount);
		}
		List<SoundCue> sounds = new ArrayList<>(cueCount);
		for (int i = 0; i < cueCount; i++) {
			int ms = in.readInt();
			String soundId = in.readUTF();
			float volume = in.readFloat();
			float pitch = in.readFloat();
			if (ms >= 0 && Float.isFinite(volume) && Float.isFinite(pitch)) {
				sounds.add(new SoundCue(ms, soundId, Math.clamp(volume, 0f, 4f), Math.clamp(pitch, 0.25f, 3f)));
			}
		}
		int voiceRate = in.readInt();
		int voiceLen = in.readInt();
		if (voiceLen < 0 || voiceLen > MAX_VOICE_COMPRESSED) {
			throw new IOException("голос " + voiceLen + " байт");
		}
		byte[] voice = voiceLen == 0 ? new byte[0] : in.readNBytes(voiceLen);
		if (voice.length != voiceLen) {
			throw new IOException("голос обрезан");
		}
		if (voiceLen > 0 && (voiceRate < 4000 || voiceRate > 24000)) {
			throw new IOException("частота голоса " + voiceRate);
		}
		return new Recording(frames, sounds, voiceLen == 0 ? 0 : voiceRate, voice);
	}
}
