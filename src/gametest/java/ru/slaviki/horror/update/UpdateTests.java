package ru.slaviki.horror.update;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.sun.net.httpserver.HttpServer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import org.apache.commons.io.FileUtils;

/** Обновление сборки: настоящая папка, настоящий сервер на этом компьютере и настоящая программа-помощник */
public class UpdateTests implements FabricGameTest {
	/** Папка сборки и раздача релиза */
	private static final class Bench implements AutoCloseable {
		final Path game = Files.createTempDirectory("slaviki сборка-");      // пробел и кириллица, как у людей
		final Map<String, byte[]> web = new ConcurrentHashMap<>();
		final AtomicInteger asked = new AtomicInteger();
		final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		final List<String> files = new ArrayList<>();

		Bench() throws IOException {
			server.createContext("/", call -> {
				asked.incrementAndGet();
				byte[] body = web.get(call.getRequestURI().getPath());
				call.sendResponseHeaders(body == null ? 404 : 200, body == null ? -1 : body.length);
				if (body != null) {
					call.getResponseBody().write(body);
				}
				call.close();
			});
			server.start();
		}

		URI at(String path) {
			return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
		}

		Path put(String path, byte[] body) throws IOException {
			Path file = game.resolve(path);
			Files.createDirectories(file.getParent());
			return Files.write(file, body);
		}

		String read(String path) throws IOException {
			return Files.exists(game.resolve(path)) ? Files.readString(game.resolve(path), StandardCharsets.ISO_8859_1) : null;
		}

		/** Строка списка. Адрес в списке - настоящий GitHub, раздача подменяет его своим */
		String entry(String path, byte[] body, String mod, boolean ours, String rule) throws IOException {
			Path temp = Files.createTempFile("slaviki", null);
			Files.write(temp, body);
			String hash = Plan.hash(temp);
			Files.delete(temp);
			String name = "/f" + files.size();
			web.put(name, body);
			String row = "{\"path\":\"%s\",\"sha256\":\"%s\",\"size\":%d,\"url\":\"%s\",\"mod\":\"%s\",\"ours\":%s,\"rule\":\"%s\"}".formatted(path, hash, body.length, at(name), mod, ours, rule);
			files.add(row);
			return row;
		}

		String list(String version) {
			String text = "{\"format\":1,\"version\":\"" + version + "\",\"minecraft\":\"1.21.1\",\"loader\":\"0.20.1\",\"notes\":[\"новое\"],\"files\":[" + String.join(",", files) + "]}";
			files.clear();
			return text;
		}

		Updates updates(String version, Manifest shipped) {
			return new Updates(game, version, "1.21.1", "0.20.1", shipped, at("/pack.json"));
		}

		@Override
		public void close() throws IOException {
			server.stop(0);
			FileUtils.deleteDirectory(game.toFile());
		}
	}

	private static byte[] text(String text) {
		return text.getBytes(StandardCharsets.ISO_8859_1);
	}

	private static byte[] jar(String id, String version) throws IOException {
		var out = new java.io.ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			ZipEntry entry = new ZipEntry("fabric.mod.json");
			entry.setTime(0);
			zip.putNextEntry(entry);
			zip.write(("{\"id\":\"" + id + "\",\"version\":\"" + version + "\"}").getBytes(StandardCharsets.UTF_8));
		}
		return out.toByteArray();
	}

	/** Весь путь: проверил, скачал, программа-помощник заменила, миры и своё целы, потом вернул как было */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 2400)
	public void wholeRound(GameTestHelper test) throws Exception {
		try (Bench bench = new Bench()) {
			byte[] old = jar("slavikihorror", "1.4.0"), next = jar("slavikihorror", "1.6.0"), sodium = jar("sodium", "1"), sodium2 = jar("sodium", "2"), gone = jar("gone", "1"), own = jar("friends_mod", "1");
			bench.entry("mods/sodium-1.jar", sodium, "sodium", false, "always");
			bench.entry("mods/gone-1.jar", gone, "gone", false, "always");
			bench.entry("config/a.toml", text("old"), "", false, "keep");
			bench.entry("config/b.toml", text("old"), "", false, "keep");
			bench.entry("config/c.toml", text("same"), "", false, "keep");
			Manifest shipped = Manifest.parse(trusted(bench.list("1.5.0")));
			bench.put("mods/slavikihorror-1.5.0.jar", old);
			bench.put("mods/sodium-1.jar", sodium);
			bench.put("mods/gone-1.jar", gone);
			bench.put("mods/friends.jar", own);
			bench.put("mods/iris-9.jar.disabled", jar("iris", "9"));
			bench.put("config/a.toml", text("old"));
			bench.put("config/b.toml", text("mine"));
			bench.put("config/c.toml", text("rewritten"));
			bench.put("saves/мир/level.dat", text("world"));
			bench.put("options.txt", text("fov:1"));

			bench.entry("mods/slavikihorror-1.6.0.jar", next, "slavikihorror", true, "always");
			bench.entry("mods/sodium-2.jar", sodium2, "sodium", false, "always");
			bench.entry("mods/iris-1.jar", jar("iris", "1"), "iris", false, "always");
			bench.entry("config/a.toml", text("new"), "", false, "keep");
			bench.entry("config/b.toml", text("new"), "", false, "keep");
			bench.entry("config/c.toml", text("same"), "", false, "keep");
			bench.entry("config/slaviki_asr/ru.tzf", text("speech"), "", false, "host");
			bench.web.put("/pack.json", bench.list("1.6.0").getBytes(StandardCharsets.UTF_8));
			Updates updates = bench.updates("1.5.0", shipped);
			updates.check();
			test.assertTrue(updates.state() == Updates.State.FOUND, "не нашёл обновление: " + updates.trouble());
			Plan plan = updates.plan();
			test.assertTrue(plan.get().stream().map(Manifest.Entry::path).toList().equals(List.of("mods/slavikihorror-1.6.0.jar", "mods/sodium-2.jar", "config/a.toml")), "лишнее или не всё: " + plan.get());
			test.assertTrue(plan.drop().equals(List.of("mods/gone-1.jar", "mods/slavikihorror-1.5.0.jar", "mods/sodium-1.jar")), "убирает не то: " + plan.drop());
			test.assertTrue(plan.kept().size() == 2 && plan.kept().contains("config/b.toml") && plan.kept().contains("iris-9.jar.disabled"), "не сказал, что оставил: " + plan.kept());
			updates.load();
			test.assertTrue(updates.state() == Updates.State.READY && updates.progress() == 1, "не скачал: " + updates.trouble());
			test.assertTrue(bench.read("mods/slavikihorror-1.5.0.jar") != null && bench.read("mods/slavikihorror-1.6.0.jar") == null, "тронул моды при открытой игре");

			// помощник ждёт конца «игры»: тут это короткая чужая программа
			Process played = new ProcessBuilder("sleep", "1").start();
			helper(bench.game, played.pid()).waitFor();
			test.assertTrue(!played.isAlive(), "не дождался, пока игра закроется");
			test.assertTrue(java.util.Arrays.equals(Files.readAllBytes(bench.game.resolve("mods/slavikihorror-1.6.0.jar")), next), "новый мод не встал");
			test.assertTrue(bench.read("mods/slavikihorror-1.5.0.jar") == null && bench.read("mods/gone-1.jar") == null && bench.read("mods/sodium-1.jar") == null, "старое осталось");
			test.assertTrue(bench.read("mods/friends.jar") != null && bench.read("mods/iris-9.jar.disabled") != null && "mine".equals(bench.read("config/b.toml")), "тронул чужое");
			test.assertTrue("new".equals(bench.read("config/a.toml")) && bench.read("config/slaviki_asr/ru.tzf") == null, "настройки встали не так");
			test.assertTrue("world".equals(bench.read("saves/мир/level.dat")) && "fov:1".equals(bench.read("options.txt")), "тронул мир");

			Updates after = bench.updates("1.6.0", null);
			test.assertTrue("ok".equals(after.result()) && after.result() == null, "результат не рассказан один раз");
			after.check();
			test.assertTrue(after.state() == Updates.State.LATEST, "сразу после обновления снова что-то нашёл: " + after.state() + after.trouble());
			test.assertTrue(after.canUndo(), "вернуть нечем");
			Files.move(bench.game.resolve(".slaviki-update/backup"), bench.game.resolve(".slaviki-update/stage"));
			test.assertTrue(Swap.run(bench.game, bench.game.resolve(".slaviki-update"), 0), "не вернул прошлую версию");
			test.assertTrue(bench.read("mods/slavikihorror-1.5.0.jar") != null && bench.read("mods/slavikihorror-1.6.0.jar") == null && bench.read("mods/gone-1.jar") != null && "old".equals(bench.read("config/a.toml")), "вернул не всё");
		}
		test.succeed();
	}

	/** CurseForge назвал текстурпак по-своему: ту же версию не предлагает, а с новой второй раз его не качает */
	@GameTest(template = EMPTY_STRUCTURE)
	public void renamedPackIsNotNews(GameTestHelper test) throws Exception {
		try (Bench bench = new Bench()) {
			bench.put("resourcepacks/Fresh_1.20.zip", text("pack"));
			for (String version : List.of("1.5.0", "1.6.0")) {
				bench.entry("resourcepacks/Fresh_1.20+.zip", text("pack"), "", false, "always");
				bench.entry("mods/slavikihorror-1.6.0.jar", jar("slavikihorror", "1.6.0"), "slavikihorror", true, "always");
				bench.web.put("/pack.json", bench.list(version).getBytes(StandardCharsets.UTF_8));
				Updates updates = bench.updates("1.5.0", null);
				updates.check();
				if (version.equals("1.5.0")) {
					test.assertTrue(updates.state() == Updates.State.LATEST, "предлагает ту же версию: " + updates.state() + updates.trouble());
				} else {
					test.assertTrue(updates.state() == Updates.State.FOUND && updates.plan().get().stream().map(Manifest.Entry::path).toList().equals(List.of("mods/slavikihorror-1.6.0.jar")), "качает текстурпак второй раз: " + updates.state() + updates.trouble());
				}
			}
		}
		test.succeed();
	}

	/** Так же, как игра: тот же класс отдельной программой */
	private static Process helper(Path game, long pid) throws Exception {
		Path work = game.resolve(".slaviki-update"), folder = Files.createDirectories(work.resolve("helper/ru/slaviki/horror/update"));
		try (var in = Swap.class.getClassLoader().getResourceAsStream("ru/slaviki/horror/update/Swap.class")) {
			Files.copy(in, folder.resolve("Swap.class"));
		}
		return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(), "-cp", work.resolve("helper").toString(), Swap.class.getName(), game.toString(), work.toString(), Long.toString(pid)).inheritIO().start();
	}

	/** Во встроенном списке адреса настоящие: чужие он не примет */
	private static String trusted(String list) {
		return list.replaceAll("http://127\\.0\\.0\\.1:\\d+/", "https://github.com/genkauzen/slavikihorror/releases/download/v1/");
	}

	/** Один файл заняла другая программа: ничего не поменялось, причина записана */
	@GameTest(template = EMPTY_STRUCTURE)
	public void failedSwapChangesNothing(GameTestHelper test) throws Exception {
		try (Bench bench = new Bench()) {
			bench.put("mods/a.jar", text("a1"));
			bench.put("mods/b.jar", text("b1"));
			bench.put(".slaviki-update/stage/files/mods/a.jar", text("a2"));
			// b.jar не докачан: на нём замена и споткнётся, когда a уже заменён
			bench.put(".slaviki-update/stage/plan.tsv", text("PUT\tmods/a.jar\nDEL\tmods/b.jar\nPUT\tmods/c.jar\n"));
			Path work = bench.game.resolve(".slaviki-update");
			test.assertTrue(!Swap.run(bench.game, work, 0), "сказал, что всё хорошо");
			test.assertTrue("a1".equals(bench.read("mods/a.jar")) && "b1".equals(bench.read("mods/b.jar")) && bench.read("mods/c.jar") == null, "не вернул как было");
			test.assertTrue(Files.readString(work.resolve("result.txt")).startsWith("fail\n"), "не сказал почему");
			test.assertTrue(!Files.exists(work.resolve("installed.json")), "записал, что новое стоит");

			// прошлый раз оборвался на середине: старый файл так и лежит в стороне
			Files.delete(bench.game.resolve("mods/b.jar"));
			bench.put(".slaviki-update/backup-new/files/mods/b.jar", text("b1"));
			bench.put(".slaviki-update/stage/files/mods/a.jar", text("a2"));
			bench.put(".slaviki-update/stage/plan.tsv", text("PUT\tmods/a.jar\n"));
			test.assertTrue(Swap.run(bench.game, work, 0) && "b1".equals(bench.read("mods/b.jar")) && "a2".equals(bench.read("mods/a.jar")), "потерял файл после обрыва");
			bench.put(".slaviki-update/stage/plan.tsv", text("PUT\t../../evil.jar\n"));
			test.assertTrue(!Swap.run(bench.game, work, 0), "вышел из папки сборки");
		}
		test.succeed();
	}

	/** Испорченный файл, оборванная связь, отказ сервера: установка не начинается */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 2400)
	public void badDownloadStops(GameTestHelper test) throws Exception {
		try (Bench bench = new Bench()) {
			Updates lost = bench.updates("1.5.0", null);
			lost.check();
			test.assertTrue(lost.state() == Updates.State.FAILED && lost.trouble().contains("404"), "нет списка, а он " + lost.state());
			bench.entry("mods/x-1.jar", text("right"), "x", false, "always");
			bench.web.put("/f0", text("wrong"));
			bench.web.put("/pack.json", bench.list("1.6.0").getBytes(StandardCharsets.UTF_8));
			Updates updates = bench.updates("1.5.0", null);
			updates.check();
			updates.load();
			test.assertTrue(updates.state() == Updates.State.FAILED && updates.trouble().contains("не тот"), "взял испорченный файл: " + updates.state());
			test.assertTrue(!Files.exists(bench.game.resolve(".slaviki-update/stage/plan.tsv")), "подготовил замену");
			bench.web.put("/f0", text("right"));
			updates.reset();
			updates.check();
			updates.load();
			test.assertTrue(updates.state() == Updates.State.READY, "не смог со второго раза: " + updates.trouble());
			int asked = bench.asked.get();
			Updates again = bench.updates("1.5.0", null);
			again.check();
			again.load();
			test.assertTrue(again.state() == Updates.State.READY && bench.asked.get() == asked + 1, "скачал готовое второй раз");
		}
		test.succeed();
	}

	/** Список с чужим адресом, выходом из папки, мирами или скрытыми файлами не принимается */
	@GameTest(template = EMPTY_STRUCTURE)
	public void hostileListRefused(GameTestHelper test) {
		String hash = "0".repeat(64), home = "https://github.com/genkauzen/slavikihorror/releases/download/v1/a";
		for (String path : List.of("../mods/a.jar", "mods/../../a", "saves/w/level.dat", "options.txt", "mods/.hidden", "mods//a", "/mods/a", "mods\\\\a", "config/nul.txt", "mods/a:b", "mods/a.")) {
			test.assertTrue(refused(path, hash, home), "принял путь " + path);
		}
		for (String url : List.of("http://cdn.modrinth.com/a", "https://evil.com/a", "https://github.com/other/repo/releases/a", "https://cdn.modrinth.com.evil.com/a", "https://user@cdn.modrinth.com/a", "file:///etc/hosts", "https://cdn.modrinth.com:8443/a", "https://github.com/genkauzen/slavikihorror/releases/../../../other/repo/a")) {
			test.assertTrue(refused("mods/a.jar", hash, url), "принял адрес " + url);
		}
		test.assertTrue(refused("mods/a.jar", "xyz", home), "принял не отпечаток");
		test.assertTrue(!refused("mods/a.jar", hash, home) && !refused("resourcepacks/Cubic Leaves 2.4 (performance).zip", hash, "https://cdn.modrinth.com/data/a/b.zip"), "не принял хорошее");
		test.assertTrue(Manifest.compare("1.10.0", "1.9.9") > 0 && Manifest.compare("1.5", "1.5.0") == 0 && Manifest.compare("1.4.9", "1.5.0") < 0, "путает версии");
		test.succeed();
	}

	private static boolean refused(String path, String hash, String url) {
		try {
			Manifest.parse("{\"format\":1,\"version\":\"1.6.0\",\"minecraft\":\"1.21.1\",\"loader\":\"0.20.1\",\"files\":[{\"path\":\"" + path + "\",\"sha256\":\"" + hash + "\",\"size\":1,\"url\":\"" + url + "\"}]}");
			return false;
		} catch (Manifest.Bad bad) {
			return true;
		}
	}

	/** После обновления игра трижды не дошла до меню: прошлая версия возвращается сама, но только один раз */
	@GameTest(template = EMPTY_STRUCTURE)
	public void guardReturnsOldVersion(GameTestHelper test) throws Exception {
		try (Bench bench = new Bench()) {
			Updates updates = bench.updates("1.6.0", null);
			test.assertTrue(!updates.starting(), "испугался без обновления");
			bench.put(".slaviki-update/backup/plan.tsv", text("DEL\tmods/new.jar\n"));
			bench.put(".slaviki-update/result.txt", text("ok\n"));
			test.assertTrue(!updates.starting() && !updates.starting(), "сдался рано");
			updates.result();
			for (int i = 0; i < 6; i++) {
				test.assertTrue(!updates.starting(), "до меню дошла, а он вернул старое");
			}
		}
		test.succeed();
	}

	/** Состав, с которым выходит мод, читается и не расходится с номером версии */
	@GameTest(template = EMPTY_STRUCTURE)
	public void shippedListReads(GameTestHelper test) throws Exception {
		try (var in = UpdateTests.class.getClassLoader().getResourceAsStream("slaviki_pack.json")) {
			test.assertTrue(in != null, "в моде нет списка сборки");
			Manifest pack = Manifest.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
			String version = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("slavikihorror").orElseThrow().getMetadata().getVersion().getFriendlyString();
			test.assertTrue(pack.version().equals(version), "список от " + pack.version() + ", мод " + version + ": python3 tools/release.py");
			test.assertTrue(pack.files().size() > 40 && pack.files().stream().noneMatch(one -> one.path().toLowerCase(java.util.Locale.ROOT).contains("essential")), "странный состав");
		}
		test.succeed();
	}

	/** Чужую версию не пускает и говорит, что делать; свою пускает */
	@GameTest(template = EMPTY_STRUCTURE)
	public void versionsMustMatch(GameTestHelper test) {
		test.assertTrue(Handshake.refuse("1.5.3", "1.5.3") == null, "не пустил свою версию");
		test.assertTrue(Handshake.refuse("1.5.3", "1.5.2").contains("1.5.2"), "не сказал, какая версия у гостя");
		test.assertTrue(Handshake.refuse("1.5.3", null).contains("Обновитесь"), "старой сборке не сказал обновиться");
		test.succeed();
	}
}
