package ru.slaviki.horror.diary;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import ru.slaviki.horror.SlavikiHorror;

/**
 * Дневник одного вечера: slaviki_logs/<дата>.txt у того, кто держит мир. Сюда идут строки нашего мода, ошибки всех модов и
 * сводки с компьютеров остальных. Пишет отдельный поток и сразу на диск, поэтому после вылета последние строки остаются.
 */
public final class Diary {
	public static final String FOLDER = "slaviki_logs";
	private static final int KEEP = 30, WAITING = 60;
	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"), CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

	/** Ошибки, которым пока некуда лечь: мир ещё не открыт или он на чужом компьютере */
	private static final Deque<String> LATER = new ArrayDeque<>();
	/** Сколько раз уже была такая же ошибка: сломанный мод не должен забить файл */
	private static final Map<String, Integer> SEEN = new HashMap<>();
	private static Writer file;
	private static ExecutorService hand;
	private static boolean listening;

	private Diary() {
	}

	/** Начать слушать общий журнал игры. Зовётся как можно раньше, чтобы поймать и ошибки запуска. */
	public static synchronized void listen() {
		if (listening || !(LogManager.getRootLogger() instanceof Logger root)) {
			return;
		}
		listening = true;
		AbstractAppender ear = new AbstractAppender("SlavikiDiary", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				hear(event);
			}
		};
		ear.start();
		root.addAppender(ear);
	}

	private static void hear(LogEvent event) {
		String from = event.getLoggerName() == null ? "" : event.getLoggerName();
		boolean ours = from.startsWith("ru.slaviki") || from.startsWith("slaviki");
		Level level = event.getLevel();
		boolean bad = level.isMoreSpecificThan(ours ? Level.WARN : Level.ERROR);
		if (!bad && !(ours && level.isMoreSpecificThan(Level.INFO))) {
			return;
		}
		String text = event.getMessage().getFormattedMessage();
		if (!bad) {
			synchronized (Diary.class) {
				if (file != null) {
					line(from.substring(from.lastIndexOf('.') + 1), text);
				} else if (LATER.size() < WAITING) {
					LATER.add(CLOCK.format(LocalTime.now()) + " [" + from.substring(from.lastIndexOf('.') + 1) + "] " + clean(text));
				}
			}
			return;
		}
		if (text.startsWith("No data fixer registered")) {
			return;     // так игра говорит о каждом существе из модов, это не ошибка
		}
		int times;
		synchronized (SEEN) {
			if (SEEN.size() > 2000) {
				SEEN.clear();
			}
			times = SEEN.merge(from + text.substring(0, Math.min(60, text.length())), 1, Integer::sum);
		}
		if (!worth(times)) {
			return;
		}
		String full = (times > 3 ? "(уже " + times + " раз) " : "") + from + ": " + text + trace(event.getThrown());
		synchronized (Diary.class) {
			if (file != null) {
				line("ОШИБКА", full);
			} else if (LATER.size() < WAITING) {
				LATER.add(CLOCK.format(LocalTime.now()) + " " + clean(full));
			}
		}
	}

	/** Первые три раза, потом 10, 100, 1000 */
	static boolean worth(int times) {
		if (times <= 3) {
			return times > 0;
		}
		while (times % 10 == 0) {
			times /= 10;
		}
		return times == 1;
	}

	static String trace(Throwable error) {
		StringBuilder text = new StringBuilder();
		int depth = 0;
		for (Throwable e = error; e != null && depth < 4; e = e.getCause(), depth++) {
			text.append('\n').append(depth == 0 ? "" : "причина: ").append(e);
			StackTraceElement[] steps = e.getStackTrace();
			for (int i = 0; i < Math.min(steps.length, depth == 0 ? 16 : 10); i++) {
				text.append("\n  at ").append(steps[i]);
			}
		}
		return text.toString();
	}

	/** Имя пользователя компьютера в пути файла никому не нужно */
	private static String clean(String text) {
		String home = System.getProperty("user.home", "");
		return home.length() > 3 ? text.replace(home, "~") : text;
	}

	/** Открыть новый файл. Не вышло - играем без него. */
	static synchronized void open() {
		close();
		synchronized (SEEN) {
			SEEN.clear();
		}
		Path folder = FabricLoader.getInstance().getGameDir().resolve(FOLDER);
		try {
			Files.createDirectories(folder);
			tidy(folder);
			file = Files.newBufferedWriter(folder.resolve(NAME.format(LocalDateTime.now()) + ".txt"), StandardCharsets.UTF_8);
			hand = Executors.newSingleThreadExecutor(task -> {
				Thread thread = new Thread(task, "slaviki-diary");
				thread.setDaemon(true);
				return thread;
			});
		} catch (IOException e) {
			System.err.println("Дневник не открылся: " + e);
			file = null;
			return;
		}
		line("начало", machine());
		line("моды", mods());
		for (String old; (old = LATER.poll()) != null; ) {
			line("до входа в мир", old);
		}
	}

	private static void tidy(Path folder) throws IOException {
		try (Stream<Path> all = Files.list(folder)) {
			for (Path old : all.filter(p -> p.getFileName().toString().matches("\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d\\.txt"))
					.sorted(Comparator.reverseOrder()).skip(KEEP - 1).toList()) {
				Files.deleteIfExists(old);
			}
		}
	}

	static void close() {
		ExecutorService last;
		synchronized (Diary.class) {
			if (file == null) {
				return;
			}
			line("конец", "мир закрыт как положено");
			Writer done = file;
			last = hand;
			file = null;
			hand = null;
			last.execute(() -> {
				try {
					done.close();
				} catch (IOException e) {
					System.err.println("Дневник не закрылся: " + e);
				}
			});
			last.shutdown();
		}
		try {
			last.awaitTermination(3, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** Строка в дневник, из любого потока. Без открытого мира молчит. */
	public static synchronized void line(String about, String text) {
		if (file == null) {
			return;
		}
		Writer to = file;
		String row = CLOCK.format(LocalTime.now()) + " [" + about + "] " + clean(text).replace("\r", "").replace("\n", "\n    ") + "\n";
		hand.execute(() -> {
			try {
				to.write(row);
				to.flush();
			} catch (IOException e) {
				// диск полон или файл закрыт: игре это мешать не должно
			}
		});
	}

	/** Накопленные ошибки этого компьютера, не длиннее max. Для отправки хозяину мира. */
	public static synchronized String pending(int max) {
		StringBuilder text = new StringBuilder();
		while (!LATER.isEmpty() && (text.isEmpty() || text.length() + LATER.peek().length() < max)) {
			text.append(LATER.poll()).append('\n');
		}
		return text.length() > max ? text.substring(0, max) : text.toString();
	}

	public static String machine() {
		Runtime java = Runtime.getRuntime();
		return "сборка мода " + build() + ", " + System.getProperty("os.name") + " " + System.getProperty("os.arch") + ", Java " + System.getProperty("java.version")
				+ ", памяти игре " + (java.maxMemory() >> 20) + " МБ, ядер " + java.availableProcessors();
	}

	/** Номер версии у нас не меняется, поэтому сборки различаем по размеру файла */
	public static String build() {
		ModContainer mod = FabricLoader.getInstance().getModContainer(SlavikiHorror.MOD_ID).orElseThrow();
		String version = mod.getMetadata().getVersion().getFriendlyString();
		if (mod.getOrigin().getKind() == ModOrigin.Kind.PATH) {
			for (Path path : mod.getOrigin().getPaths()) {
				try {
					if (Files.isRegularFile(path)) {
						return version + "/" + Files.size(path);
					}
				} catch (IOException e) {
					return version + "/?";
				}
			}
		}
		return version + "/dev";
	}

	public static String mods() {
		return FabricLoader.getInstance().getAllMods().stream().filter(mod -> mod.getContainingMod().isEmpty() && !mod.getMetadata().getId().matches("fabric-.+-(api|v\\d+|base).*|java"))
				.map(mod -> mod.getMetadata().getId() + " " + mod.getMetadata().getVersion().getFriendlyString()).sorted().collect(Collectors.joining(", "));
	}
}
