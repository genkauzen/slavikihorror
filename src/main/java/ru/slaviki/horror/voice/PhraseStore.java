package ru.slaviki.horror.voice;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.slaviki.horror.api.Voices.Mood;

/** Фразы в памяти и в папке мира: slaviki_voices/<игрок>/<фраза>.voice. Диск трогает только фоновый поток, память читают все. */
final class PhraseStore {
	static final int MAX = 64;
	static final Logger LOG = LoggerFactory.getLogger("slaviki_radio");

	private final Path root;
	private final Map<UUID, List<Phrase>> phrases = new ConcurrentHashMap<>();
	private final Map<UUID, Tone.Base> bases = new ConcurrentHashMap<>();

	PhraseStore(Path root) {
		this.root = root;
	}

	List<Phrase> of(UUID speaker) {
		return phrases.getOrDefault(speaker, List.of());
	}

	Tone.Base base(UUID speaker) {
		return bases.computeIfAbsent(speaker, id -> new Tone.Base());
	}

	void load() {
		if (!Files.isDirectory(root)) {
			return;
		}
		try (Stream<Path> people = Files.list(root)) {
			for (Path folder : people.filter(Files::isDirectory).toList()) {
				UUID speaker = uuid(folder.getFileName().toString());
				if (speaker == null) {
					continue;
				}
				try (Stream<Path> files = Files.list(folder)) {
					for (Path file : files.toList()) {
						loadFile(speaker, file);
					}
				}
			}
		} catch (IOException e) {
			LOG.warn("Голоса не прочитаны: {}", e.toString());
		}
	}

	private void loadFile(UUID speaker, Path file) {
		String name = file.getFileName().toString();
		if (name.endsWith(".part")) {
			return;     // недописанная
		}
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
			if (name.equals("base")) {
				Tone.Base base = new Tone.Base();
				base.level = in.readDouble();
				base.effort = in.readDouble();
				base.pitch = in.readDouble();
				base.count = in.readInt();
				bases.put(speaker, base);
				return;
			}
			UUID id = name.endsWith(".voice") ? uuid(name.substring(0, name.length() - 6)) : null;
			if (id != null) {
				phrases.computeIfAbsent(speaker, key -> new CopyOnWriteArrayList<>()).add(Phrase.read(id, speaker, in));
			}
		} catch (IOException e) {
			// игру выключили посреди записи: одна фраза не стоит падения
			LOG.warn("Пропущена фраза {}: {}", name, e.toString());
		}
	}

	private static UUID uuid(String text) {
		try {
			return UUID.fromString(text);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** Лишнее убираем из самого частого настроения, поэтому набор остаётся разным */
	void add(Phrase phrase) {
		List<Phrase> all = phrases.computeIfAbsent(phrase.speaker, id -> new CopyOnWriteArrayList<>());
		all.add(phrase);
		save(phrase);
		while (all.size() > MAX) {
			Phrase worst = all.stream().filter(p -> p.worth() < -5).findAny().orElse(null);
			if (worst == null) {
				Map<Mood, Long> count = count(phrase.speaker);
				Mood crowd = count.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
				worst = all.stream().filter(p -> p.mood == crowd).min(Comparator.comparingDouble(Phrase::worth)).orElseThrow();
			}
			all.remove(worst);
			delete(file(worst));
		}
	}

	Map<Mood, Long> count(UUID speaker) {
		Map<Mood, Long> out = new EnumMap<>(Mood.class);
		of(speaker).forEach(p -> out.merge(p.mood, 1L, Long::sum));
		return out;
	}

	void replace(Phrase oldPhrase, Phrase updated) {
		List<Phrase> all = phrases.get(oldPhrase.speaker);
		if (all == null) {
			return;
		}
		int idx = all.indexOf(oldPhrase);
		if (idx >= 0) {
			all.set(idx, updated);
			save(updated);
		}
	}

	void save(Phrase phrase) {
		if (!phrase.forgotten && of(phrase.speaker).contains(phrase)) {
			write(file(phrase), phrase::write);
		}
	}

	void saveBase(UUID speaker) {
		Tone.Base base = base(speaker);
		write(root.resolve(speaker.toString()).resolve("base"), out -> {
			out.writeDouble(base.level);
			out.writeDouble(base.effort);
			out.writeDouble(base.pitch);
			out.writeInt(base.count);
		});
	}

	/** Сразу перестать пользоваться голосом, файлы уберёт erase */
	int hide(UUID speaker) {
		List<Phrase> gone = phrases.remove(speaker);
		if (gone == null) {
			return 0;
		}
		gone.forEach(p -> p.forgotten = true);
		return gone.size();
	}

	void erase(UUID speaker) {
		hide(speaker);
		bases.remove(speaker);
		Path folder = root.resolve(speaker.toString());
		if (!Files.isDirectory(folder)) {
			return;
		}
		try (Stream<Path> files = Files.list(folder)) {
			files.toList().forEach(PhraseStore::delete);
		} catch (IOException e) {
			LOG.error("Голос {} стёрт не полностью: {}", speaker, e.toString());
		}
		delete(folder);
	}

	private Path file(Phrase phrase) {
		return root.resolve(phrase.speaker.toString()).resolve(phrase.id + ".voice");
	}

	private interface Writer {
		void write(DataOutputStream out) throws IOException;
	}

	private static void write(Path file, Writer writer) {
		Path part = file.resolveSibling(file.getFileName() + ".part");
		try {
			Files.createDirectories(file.getParent());
			try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(part)))) {
				writer.write(out);
			}
			Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOG.warn("Не сохранено {}: {}", file.getFileName(), e.toString());
		}
	}

	private static void delete(Path file) {
		try {
			Files.delete(file);
		} catch (NoSuchFileException e) {
			// уже нет
		} catch (IOException e) {
			LOG.error("Не удалён {}: {}", file, e.toString());
		}
	}
}
