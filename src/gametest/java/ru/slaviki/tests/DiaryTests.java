package ru.slaviki.tests;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.consent.Consent;
import ru.slaviki.horror.diary.Diary;

/** Дневник вечера: по нему разбираем, что пошло не так, поэтому сам он врать и молчать не должен */
public class DiaryTests implements FabricGameTest {
	private static String read() {
		try (var all = Files.list(FabricLoader.getInstance().getGameDir().resolve(Diary.FOLDER))) {
			Path last = all.max(Comparator.comparing(p -> p.getFileName().toString())).orElseThrow();
			return Files.readString(last);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE)
	public void markTellsEverything(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		var server = test.getLevel().getServer();
		server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "bug дверь открылась сама");
		server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(0), "баг");
		server.getPlayerList().remove(player);
		test.succeedWhen(() -> {
			String text = read();
			for (String part : new String[]{"[начало] сборка мода", "[моды]", "slavikihorror", "дверь открылась сама", "что-то не так", "[МЕТКА] режиссёр", "[игрок] ", "[сервер] тик"}) {
				test.assertTrue(text.contains(part), "в дневнике нет: " + part);
			}
		});
	}

	/** Сводки включены по умолчанию, но /diary off отключает, а /diary on возвращает */
	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE)
	public void reportConsentDefaultsOnAndOptOutWorks(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		UUID id = player.getUUID();
		var server = test.getLevel().getServer();
		test.assertTrue(Consent.given(UUID.randomUUID(), Consent.Kind.REPORT), "дневник выключен по умолчанию");
		test.assertTrue(Consent.given(id, Consent.Kind.REPORT), "новый игрок не шлёт отчёты по умолчанию");
		server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(0), "diary off");
		test.assertTrue(!Consent.given(id, Consent.Kind.REPORT), "/diary off не отключил отчёты");
		server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(0), "diary on");
		test.assertTrue(Consent.given(id, Consent.Kind.REPORT), "/diary on не включил отчёты");
		server.getPlayerList().remove(player);
		test.succeed();
	}

	/** Сломанный мод сыплет одной ошибкой каждый тик: в файле она есть, но файл не распухает */
	@GameTest(template = EMPTY_STRUCTURE)
	public void sameErrorDoesNotFlood(GameTestHelper test) {
		var log = LogUtils.getLogger();
		for (int i = 0; i < 150; i++) {
			log.error("ПРОВЕРКА повтора", new IllegalStateException("так и надо", new RuntimeException("корень")));
		}
		test.runAfterDelay(10, () -> {
			String text = read();
			int count = text.split("ПРОВЕРКА повтора", -1).length - 1;
			test.assertTrue(count == 5, "записано раз: " + count);
			test.assertTrue(text.contains("причина: java.lang.RuntimeException: корень") && text.contains("DiaryTests"), "нет следа ошибки");
			test.assertTrue(!text.contains(System.getProperty("user.home")), "в дневнике имя пользователя компьютера");
			test.succeed();
		});
	}
}
