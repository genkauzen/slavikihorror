package ru.slaviki.horror.voice;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import ru.slaviki.horror.api.Voices.Mood;

/** Готовая фраза: сжатые кадры лежат в памяти, отправить можно сразу */
final class Phrase {
	static final int LIMIT = 2;
	/** Вторая версия помнит обстановку, первая читается без неё */
	private static final int FIRST = 0x534C5631, MAGIC = 0x534C5632;

	final UUID id, speaker;
	final Mood mood;
	final String text;
	final float score;
	final long time;
	final byte[][] frames;
	/** {@link Where} */
	final int where;
	/** Кто сколько раз слышал */
	final Map<UUID, Integer> heard = new ConcurrentHashMap<>();
	volatile boolean forgotten;

	Phrase(UUID id, UUID speaker, Mood mood, String text, float score, long time, byte[][] frames) {
		this(id, speaker, mood, text, score, time, frames, 0);
	}

	Phrase(UUID id, UUID speaker, Mood mood, String text, float score, long time, byte[][] frames, int where) {
		this.where = where;
		this.id = id;
		this.speaker = speaker;
		this.mood = mood;
		this.text = text == null ? "" : text;
		this.score = score;
		this.time = time;
		this.frames = frames;
	}

	boolean fresh(Collection<UUID> listeners) {
		return !forgotten && listeners.stream().allMatch(id -> heard.getOrDefault(id, 0) < LIMIT);
	}

	/** Насколько жалко выбросить: хорошие, расшифрованные и полезные для ответа дороже, надоевшие не нужны */
	double worth() {
		boolean spent = !heard.isEmpty() && heard.values().stream().allMatch(n -> n >= LIMIT);
		double textBonus = text.isEmpty() ? 0 : 0.8 + (Talk.isUsefulReply(text) ? 0.6 : 0);
		return score + textBonus - Math.min(1, (System.currentTimeMillis() - time) / (48 * 3600_000.0)) - (spent ? 10 : 0);
	}

	int ticks() {
		return (frames.length * 2 + 4) / 5;     // кадр 20 мс, тик 50 мс
	}

	void write(DataOutputStream out) throws IOException {
		out.writeInt(MAGIC);
		out.writeByte(where);
		out.writeUTF(mood.name());
		out.writeUTF(text);
		out.writeFloat(score);
		out.writeLong(time);
		Map<UUID, Integer> known = Map.copyOf(heard);
		out.writeInt(known.size());
		for (Map.Entry<UUID, Integer> e : known.entrySet()) {
			out.writeLong(e.getKey().getMostSignificantBits());
			out.writeLong(e.getKey().getLeastSignificantBits());
			out.writeByte(e.getValue());
		}
		out.writeInt(frames.length);
		for (byte[] frame : frames) {
			out.writeShort(frame.length);
			out.write(frame);
		}
	}

	static Phrase read(UUID id, UUID speaker, DataInputStream in) throws IOException {
		int magic = in.readInt();
		if (magic != MAGIC && magic != FIRST) {
			throw new IOException("не наш файл");
		}
		int where = magic == FIRST ? 0 : in.readByte();
		Mood mood;
		try {
			mood = Mood.valueOf(in.readUTF());
		} catch (IllegalArgumentException e) {
			throw new IOException("неизвестная метка", e);
		}
		String text = in.readUTF();
		float score = in.readFloat();
		long time = in.readLong();
		Map<UUID, Integer> heard = new ConcurrentHashMap<>();
		for (int i = in.readInt(); i > 0; i--) {
			heard.put(new UUID(in.readLong(), in.readLong()), (int) in.readByte());
		}
		int count = in.readInt();
		if (count < 1 || count > 500) {
			throw new IOException("длина " + count);
		}
		byte[][] frames = new byte[count][];
		for (int i = 0; i < count; i++) {
			frames[i] = in.readNBytes(in.readUnsignedShort());
		}
		Phrase phrase = new Phrase(id, speaker, mood, text, score, time, frames, where);
		phrase.heard.putAll(heard);
		return phrase;
	}
}
