package ru.slaviki.horror.update;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Обновление сборки с GitHub. Проверяет, качает во временную папку и готовит замену; сами файлы меняет {@link Swap}, когда игра закроется.
 * Классов игры здесь нет: весь путь гоняют тесты на временной папке.
 */
public final class Updates {
	public static final URI LATEST = URI.create("https://github.com/genkauzen/slavikihorror/releases/latest/download/pack.json");
	/** Рядом с модами, а не в них: лаунчеры сюда не заглядывают */
	private static final String FOLDER = ".slaviki-update";
	private static final int THREADS = 4, LIST = 4 << 20;

	public enum State { IDLE, CHECKING, LATEST, FOUND, LOADING, READY, FAILED }

	private final Path game, work;
	private final String version, minecraft, loader;
	private final Manifest shipped;
	private final URI latest;
	private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(8)).build();
	private final AtomicLong loaded = new AtomicLong();
	private volatile State state = State.IDLE;
	private volatile Manifest next;
	private volatile String raw = "";
	private volatile Plan plan;
	private volatile String trouble = "";
	private volatile boolean cancelled;

	/** shipped - состав, с которым вышла эта версия мода; null, если его нет */
	public Updates(Path game, String version, String minecraft, String loader, Manifest shipped, URI latest) {
		this.game = game.toAbsolutePath().normalize();
		work = this.game.resolve(FOLDER);
		this.version = version;
		this.minecraft = minecraft;
		this.loader = loader;
		this.shipped = shipped;
		this.latest = latest;
	}

	public State state() {
		return state;
	}

	public Manifest next() {
		return next;
	}

	public Plan plan() {
		return plan;
	}

	public String trouble() {
		return trouble;
	}

	/** 0..1 */
	public float progress() {
		long all = plan == null ? 0 : plan.bytes();
		return all == 0 ? 0 : Math.min(1, loaded.get() / (float) all);
	}

	public long loaded() {
		return loaded.get();
	}

	/** Узнать, что нового. Работает в вызвавшем потоке */
	public void check() {
		if (state == State.CHECKING || state == State.LOADING || state == State.READY) {
			return;
		}
		state = State.CHECKING;
		try {
			raw = text(latest);
			next = Manifest.parse(raw, latest);
			int newer = Manifest.compare(next.version(), version);
			if (newer <= 0) {
				plan = null;
				state = State.LATEST;      // та же версия, даже если файлы чуть отличаются, или сборка разработчика новее релиза
				return;
			}
			if (!next.minecraft().equals(minecraft)) {
				throw new Manifest.Bad("новая версия вышла для Minecraft " + next.minecraft() + ", нужна новая сборка целиком");
			}
			if (Manifest.compare(next.loader(), loader) > 0) {
				throw new Manifest.Bad("сначала поставьте в лаунчере Fabric Loader " + next.loader());
			}
			plan = Plan.of(game, base(), next);
			state = plan.empty() ? State.LATEST : State.FOUND;
		} catch (Manifest.Bad bad) {
			fail(bad.getMessage());
		} catch (IOException | RuntimeException broken) {
			fail("нет связи с GitHub: " + reason(broken));
		} catch (InterruptedException stop) {
			fail("прервано");
		}
	}

	private Manifest base() {
		try {
			Manifest installed = Manifest.parse(Files.readString(work.resolve("installed.json")), latest);
			// сборку обновили без нас, архивом: прежняя запись уже не про неё
			return shipped == null || Manifest.compare(installed.version(), version) >= 0 ? installed : shipped;
		} catch (IOException | RuntimeException none) {
			return shipped;
		}
	}

	/** Скачать всё из плана и проверить каждый файл. Уже скачанное в прошлый раз второй раз не качает */
	public void load() {
		if (state != State.FOUND) {
			return;
		}
		cancelled = false;
		loaded.set(0);
		state = State.LOADING;
		Path stage = work.resolve("stage");
		ExecutorService pool = Executors.newFixedThreadPool(THREADS, run -> {
			Thread thread = new Thread(run, "slaviki-update");
			thread.setDaemon(true);
			return thread;
		});
		try {
			Files.createDirectories(stage);
			if (Files.getFileStore(stage).getUsableSpace() < plan.bytes() * 2 + (200L << 20)) {
				throw new Manifest.Bad("мало места на диске: нужно " + (plan.bytes() * 2 >> 20) + " МБ и немного про запас");
			}
			List<Future<?>> all = new ArrayList<>();
			for (Manifest.Entry one : plan.get()) {
				all.add(pool.submit(() -> {
					fetch(one, stage.resolve("files").resolve(one.path()));
					return null;
				}));
			}
			for (Future<?> one : all) {
				one.get();
			}
			List<String> steps = new ArrayList<>();
			plan.drop().forEach(path -> steps.add("DEL\t" + path));
			plan.get().forEach(one -> steps.add("PUT\t" + one.path()));
			Files.writeString(stage.resolve("pack.json"), raw);
			Files.write(stage.resolve("plan.tsv"), steps, StandardCharsets.UTF_8);
			state = State.READY;
		} catch (Manifest.Bad bad) {
			fail(bad.getMessage());
		} catch (java.util.concurrent.ExecutionException broken) {
			cancelled = true;
			fail(broken.getCause() instanceof Manifest.Bad bad ? bad.getMessage() : "не скачалось: " + reason(broken.getCause()));
		} catch (IOException | RuntimeException broken) {
			fail("не скачалось: " + reason(broken));
		} catch (InterruptedException stop) {
			fail("прервано");
		} finally {
			pool.shutdownNow();
		}
	}

	/** Бросить загрузку. Скачанные целиком файлы останутся и пригодятся в следующий раз */
	public void cancel() {
		cancelled = true;
	}

	/** После ошибки или отказа можно начать сначала */
	public void reset() {
		if (state == State.FAILED || state == State.READY) {
			state = State.IDLE;
		}
	}

	private void fetch(Manifest.Entry one, Path to) throws IOException, InterruptedException {
		if (Files.isRegularFile(to) && Plan.same(to, one)) {
			loaded.addAndGet(one.size());
			return;
		}
		Files.createDirectories(to.getParent());
		Path part = to.resolveSibling(to.getFileName() + ".part");
		for (int attempt = 0; ; attempt++) {
			long got = 0;
			try (InputStream in = open(URI.create(one.url())); OutputStream out = Files.newOutputStream(part)) {
				byte[] buffer = new byte[1 << 16];
				for (int n; (n = in.read(buffer)) > 0; ) {
					if (cancelled) {
						throw new Manifest.Bad("загрузка остановлена");
					}
					got += n;
					if (got > one.size()) {
						throw new IOException("файл длиннее обещанного");
					}
					out.write(buffer, 0, n);
					loaded.addAndGet(n);
				}
			} catch (IOException broken) {
				loaded.addAndGet(-got);
				if (attempt >= 2 || cancelled) {
					Files.deleteIfExists(part);
					throw broken;
				}
				Thread.sleep(800L << attempt);
				continue;
			}
			if (Plan.same(part, one)) {
				Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
				return;
			}
			loaded.addAndGet(-got);
			if (attempt >= 1) {
				Files.deleteIfExists(part);
				throw new Manifest.Bad("файл пришёл не тот, ничего не меняю: " + one.path());
			}
		}
	}

	private String text(URI uri) throws IOException, InterruptedException {
		try (InputStream in = open(uri)) {
			byte[] all = in.readNBytes(LIST + 1);
			if (all.length > LIST) {
				throw new Manifest.Bad("список файлов слишком большой");
			}
			return new String(all, StandardCharsets.UTF_8);
		}
	}

	/** Переходы проверяет сам: и каждый следующий адрес должен быть из известных */
	private InputStream open(URI uri) throws IOException, InterruptedException {
		for (int hop = 0; hop < 6; hop++) {
			if (!Manifest.trusted(uri, latest)) {
				throw new Manifest.Bad("адрес ведёт на чужой сайт: " + uri.getHost());
			}
			HttpResponse<InputStream> answer = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(25)).header("User-Agent", "slavik-horror-updater").build(), HttpResponse.BodyHandlers.ofInputStream());
			if (answer.statusCode() == 200) {
				return answer.body();
			}
			answer.body().close();
			String to = answer.headers().firstValue("location").orElse(null);
			if (answer.statusCode() < 300 || answer.statusCode() > 399 || to == null) {
				throw new IOException("ответ " + answer.statusCode());
			}
			uri = uri.resolve(to);
		}
		throw new IOException("слишком много переходов");
	}

	private void fail(String why) {
		trouble = why;
		state = State.FAILED;
	}

	private static String reason(Throwable broken) {
		return broken instanceof java.net.http.HttpTimeoutException ? "не отвечает" : broken instanceof java.net.ConnectException || broken instanceof java.nio.channels.UnresolvedAddressException
				? "нет интернета" : broken.getMessage() == null ? broken.getClass().getSimpleName() : broken.getMessage();
	}

	/** Прошлую версию вернула защита, а не человек */
	public boolean guarded() {
		return Files.exists(work.resolve("guard.txt"));
	}

	// ---------- замена ----------

	/** Запускает замену: она подождёт, пока закроется эта игра. После этого игру надо сразу закрыть */
	public void swap() throws IOException {
		Files.deleteIfExists(work.resolve("guard.txt"));
		launch(work);
	}

	private void launch(Path from) throws IOException {
		Path helper = work.resolve("helper");
		String name = Swap.class.getName().replace('.', '/') + ".class";
		Path to = helper.resolve(name);
		Files.createDirectories(to.getParent());
		try (InputStream in = Swap.class.getClassLoader().getResourceAsStream(name)) {
			if (in == null) {
				throw new IOException("нет помощника");
			}
			Files.copy(in, to, StandardCopyOption.REPLACE_EXISTING);
		}
		Files.deleteIfExists(work.resolve("result.txt"));
		Files.deleteIfExists(work.resolve("starts.txt"));
		Path bin = Path.of(System.getProperty("java.home"), "bin");
		Path java = Files.isRegularFile(bin.resolve("javaw.exe")) ? bin.resolve("javaw.exe") : Files.isRegularFile(bin.resolve("java.exe")) ? bin.resolve("java.exe") : bin.resolve("java");
		// рабочая папка не папка игры: иначе Windows не даст её переименовать
		new ProcessBuilder(java.toString(), "-Xmx64m", "-cp", helper.toString(), Swap.class.getName(), game.toString(), from.toString(), Long.toString(ProcessHandle.current().pid()))
				.directory(Path.of(System.getProperty("java.io.tmpdir")).toFile()).redirectErrorStream(true).redirectOutput(work.resolve("swap.log").toFile()).start();
	}

	/** Есть ли что вернуть */
	public boolean canUndo() {
		return Files.isRegularFile(work.resolve("backup/plan.tsv"));
	}

	/** Поставить на место прошлую версию: та же замена, только из backup */
	public void undo() throws IOException {
		Path stage = work.resolve("stage");
		Swap.clear(stage);
		Files.createDirectories(stage.getParent());
		Files.move(work.resolve("backup"), stage);
		launch(work);
	}

	/** Чем кончилась прошлая замена: «ok», «fail ...» или null, если её не было. Второй раз не расскажет */
	public String result() {
		Path file = work.resolve("result.txt");
		try {
			String text = Files.readString(file);
			Files.delete(file);
			return text.strip();
		} catch (IOException none) {
			return null;
		}
	}

	/**
	 * Игра началась. После обновления три раза подряд не дошла до меню - возвращает прошлую версию, один раз. true - надо закрыться.
	 * До меню дошла - результат прочитан и стёрт, считать больше нечего.
	 */
	public boolean starting() {
		Path file = work.resolve("starts.txt");
		try {
			if (!canUndo() || guarded() || !Files.readString(work.resolve("result.txt")).startsWith("ok")) {
				return false;
			}
			int starts = Files.exists(file) ? Integer.parseInt(Files.readString(file).strip()) : 0;
			if (starts >= 3) {
				undo();
				Files.writeString(work.resolve("guard.txt"), version);
				return true;
			}
			Files.writeString(file, Integer.toString(starts + 1));
		} catch (IOException | NumberFormatException broken) {
			return false;
		}
		return false;
	}
}
